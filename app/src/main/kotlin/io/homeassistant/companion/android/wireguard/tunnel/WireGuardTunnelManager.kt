package io.homeassistant.companion.android.wireguard.tunnel

import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.homeassistant.companion.android.wireguard.data.WireGuardConfigParser
import io.homeassistant.companion.android.wireguard.data.WireGuardConfigStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Represents the live lifecycle state of the embedded WireGuard VPN tunnel.
 */
sealed interface WireGuardTunnelState {
    data object Disconnected : WireGuardTunnelState
    data class Connecting(val serverId: Int) : WireGuardTunnelState
    data class Connected(val serverId: Int, val tunnelAddresses: List<String>) : WireGuardTunnelState
    data class PermissionRequired(val serverId: Int) : WireGuardTunnelState
    data class Error(val serverId: Int, val reason: String) : WireGuardTunnelState
}

/**
 * Thrown when Android VPN consent ([VpnService.prepare]) has not yet been granted by the user.
 */
class VpnPermissionRequiredException : IllegalStateException("Android VPN permission is required")

/**
 * Manages the userspace WireGuard tunnel ([GoBackend]) without requiring root access.
 *
 * All tunnel state transitions are serialized via [mutex] and run on [Dispatchers.IO].
 * Sensitive configuration details (private keys, `.conf` contents, endpoints) are never logged.
 */
@Singleton
class WireGuardTunnelManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val configStore: WireGuardConfigStore,
) {
    private val mutex = Mutex()
    private val backend: GoBackend by lazy { GoBackend(context) }

    private val _state = MutableStateFlow<WireGuardTunnelState>(WireGuardTunnelState.Disconnected)
    val state: StateFlow<WireGuardTunnelState> = _state.asStateFlow()

    private var activeTunnel: HaWireGuardTunnel? = null
    private var activeServerId: Int? = null

    /**
     * Returns an [Intent] from [VpnService.prepare] if user consent is required, or `null` if
     * VPN permission is already granted.
     */
    fun prepareVpnIntent(): Intent? = VpnService.prepare(context)

    /**
     * Returns `true` if the tunnel is currently [WireGuardTunnelState.Connected] for [serverId].
     */
    fun isConnectedForServer(serverId: Int): Boolean {
        val current = _state.value
        return current is WireGuardTunnelState.Connected && current.serverId == serverId
    }

    /**
     * Returns `true` if a WireGuard tunnel is currently active for any server.
     */
    fun isConnectedToAnyServer(): Boolean {
        return _state.value is WireGuardTunnelState.Connected
    }

    /**
     * Brings up the WireGuard tunnel for [serverId] using its encrypted configuration.
     */
    suspend fun connect(serverId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val currentState = _state.value
            if (currentState is WireGuardTunnelState.Connected && currentState.serverId == serverId) {
                return@withContext Result.success(Unit)
            }

            if (VpnService.prepare(context) != null) {
                _state.value = WireGuardTunnelState.PermissionRequired(serverId)
                Timber.w("VPN permission required before connecting tunnel for serverId=%d", serverId)
                return@withContext Result.failure(VpnPermissionRequiredException())
            }

            val storedConfig = configStore.getConfig(serverId)
            val parsedConfig = WireGuardConfigParser.parse(storedConfig.wireguardConfigRaw)
                .getOrElse { error ->
                    val reason = error.message ?: "Invalid WireGuard configuration"
                    _state.value = WireGuardTunnelState.Error(serverId, reason)
                    Timber.e("Failed to parse WireGuard config for serverId=%d", serverId)
                    return@withContext Result.failure(error)
                }

            // Tear down any existing tunnel belonging to a different server first.
            disconnectLocked()

            _state.value = WireGuardTunnelState.Connecting(serverId)
            val tunnel = HaWireGuardTunnel(serverId)

            return@withContext try {
                backend.setState(tunnel, Tunnel.State.UP, parsedConfig)
                activeTunnel = tunnel
                activeServerId = serverId
                val addresses = parsedConfig.`interface`.addresses.map { it.toString() }
                _state.value = WireGuardTunnelState.Connected(serverId, addresses)
                startTaskMonitor()
                Timber.i("WireGuard tunnel UP for serverId=%d", serverId)
                Result.success(Unit)
            } catch (e: Exception) {
                activeTunnel = null
                activeServerId = null
                val reason = e.message ?: "Failed to start WireGuard tunnel"
                _state.value = WireGuardTunnelState.Error(serverId, reason)
                Timber.e(e, "Failed to bring WireGuard tunnel UP for serverId=%d", serverId)
                Result.failure(e)
            }
        }
    }

    /**
     * Tears down the active WireGuard tunnel, if any.
     */
    suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            disconnectLocked()
        }
    }

    /**
     * Tears down the active WireGuard tunnel synchronously (used when the app task is removed).
     */
    fun disconnectSynchronously() {
        runBlocking {
            disconnect()
        }
    }

    private fun disconnectLocked() {
        val tunnel = activeTunnel ?: run {
            stopTaskMonitor()
            return
        }
        val serverId = activeServerId
        try {
            backend.setState(tunnel, Tunnel.State.DOWN, null)
            Timber.i("WireGuard tunnel DOWN for serverId=%s", serverId)
        } catch (e: Exception) {
            Timber.e(e, "Error bringing WireGuard tunnel DOWN for serverId=%s", serverId)
        } finally {
            activeTunnel = null
            activeServerId = null
            _state.value = WireGuardTunnelState.Disconnected
            stopTaskMonitor()
        }
    }

    private fun startTaskMonitor() {
        try {
            context.startService(Intent(context, WireGuardTaskMonitorService::class.java))
        } catch (e: Exception) {
            Timber.w(e, "Unable to start WireGuardTaskMonitorService")
        }
    }

    private fun stopTaskMonitor() {
        try {
            context.stopService(Intent(context, WireGuardTaskMonitorService::class.java))
        } catch (_: Exception) {
            // Ignore if service was not running
        }
    }

    private inner class HaWireGuardTunnel(private val serverId: Int) : Tunnel {
        override fun getName(): String = "ha_wg_$serverId"

        override fun onStateChange(newState: Tunnel.State) {
            if (newState == Tunnel.State.DOWN && activeServerId == serverId && !mutex.isLocked) {
                activeTunnel = null
                activeServerId = null
                _state.value = WireGuardTunnelState.Disconnected
                Timber.i("WireGuard tunnel transitioned to DOWN for serverId=%d", serverId)
            }
        }
    }
}
