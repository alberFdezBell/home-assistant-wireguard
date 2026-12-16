package io.homeassistant.companion.android.wireguard.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import dagger.hilt.android.qualifiers.ApplicationContext
import io.homeassistant.companion.android.common.data.servers.ActiveVpnUrlProvider
import io.homeassistant.companion.android.common.data.servers.ServerManager
import io.homeassistant.companion.android.common.data.servers.UrlState
import io.homeassistant.companion.android.wireguard.data.WireGuardConfigStore
import io.homeassistant.companion.android.wireguard.data.WireGuardServerConfig
import io.homeassistant.companion.android.wireguard.tunnel.WireGuardTunnelManager
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber

private const val LOCAL_PROBE_TIMEOUT_MS = 350
private const val VPN_READY_PROBE_TIMEOUT_MS = 400
private const val VPN_READY_MAX_ATTEMPTS = 12
private const val VPN_READY_RETRY_DELAY_MS = 200L
private const val BACKGROUND_GRACE_PERIOD_MS = 30_000L

/**
 * Represents the visual transition state shown to the user while switching networks.
 */
sealed interface VpnTransitionState {
    data object Idle : VpnTransitionState
    data object SwitchingToVpn : VpnTransitionState
    data object SwitchingToLocal : VpnTransitionState
}

/**
 * Reactive controller that decides whether to route a server directly over the local Wi-Fi
 * or automatically bring up its WireGuard VPN tunnel.
 *
 * Uses [ConnectivityManager.registerDefaultNetworkCallback] combined with a fast TCP reachability
 * probe (<= 350 ms) instead of relying on Wi-Fi SSIDs (which require background location permission).
 */
@Singleton
class SmartVpnController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val configStore: WireGuardConfigStore,
    private val tunnelManager: WireGuardTunnelManager,
    private val serverManager: ServerManager,
) : ActiveVpnUrlProvider {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivityManager: ConnectivityManager? = context.getSystemService()

    private val _transitionState = MutableStateFlow<VpnTransitionState>(VpnTransitionState.Idle)
    val transitionState: StateFlow<VpnTransitionState> = _transitionState.asStateFlow()

    private val recheckCounter = AtomicLong(0L)
    private val recheckFlow = MutableStateFlow(0L)
    private var backgroundDisconnectJob: Job? = null

    override fun getActiveVpnUrl(serverId: Int): java.net.URL? {
        if (!tunnelManager.isConnectedForServer(serverId)) return null
        val config = configStore.getCachedConfig(serverId)
        if (!config.vpnEnabled) return null
        val vpnUrl = config.vpnTargetUrl.ifBlank { config.localTargetUrl }
        return vpnUrl.toHttpUrlOrNull()?.toUrl()
    }

    /**
     * Returns `true` when a network-to-VPN switch is actively in progress so transient WebView
     * socket errors can be suppressed instead of flashing an error screen.
     */
    fun isTransitionInProgress(): Boolean = _transitionState.value != VpnTransitionState.Idle

    /**
     * Notifies the controller that the frontend returned to the foreground; cancels any pending
     * background disconnect and triggers an immediate network re-evaluation.
     */
    fun onAppForegrounded() {
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = null
        recheckFlow.value = recheckCounter.incrementAndGet()
    }

    /**
     * Notifies the controller that the frontend moved to the background; tears down the tunnel
     * after a 30-second grace period to save battery while avoiding churn on quick app switches.
     */
    fun onAppBackgrounded() {
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = scope.launch {
            delay(BACKGROUND_GRACE_PERIOD_MS)
            Timber.d("Background grace period elapsed, disconnecting WireGuard tunnel")
            tunnelManager.disconnect()
        }
    }

    /**
     * Produces a [Flow] of [UrlState] for [serverId]. When WireGuard is disabled or unconfigured
     * for this server, delegates directly to the standard [ServerManager] `urlFlow`.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun smartUrlFlow(serverId: Int): Flow<UrlState> {
        return configStore.observeConfig(serverId).flatMapLatest { wgConfig ->
            if (!wgConfig.vpnEnabled || !wgConfig.hasValidConfig) {
                if (tunnelManager.isConnectedForServer(serverId)) {
                    tunnelManager.disconnect()
                }
                serverManager.connectionStateProvider(serverId).urlFlow()
            } else {
                managedVpnUrlFlow(serverId, wgConfig)
            }
        }
    }

    private fun managedVpnUrlFlow(serverId: Int, wgConfig: WireGuardServerConfig): Flow<UrlState> {
        return combine(networkChangeTicker(), recheckFlow) { tick, manual ->
            tick to manual
        }.let { triggerFlow ->
            kotlinx.coroutines.flow.flow {
                var lastUrl: String? = null
                var lastManual = -1L
                var lastTunnelUp: Boolean? = null

                triggerFlow.collect { (_, manual) ->
                    val wasTunnelUp = tunnelManager.isConnectedForServer(serverId)
                    val resolvedUrl = resolveAndApplyRoute(serverId, wgConfig)
                    val isTunnelUp = tunnelManager.isConnectedForServer(serverId)
                    val urlString = resolvedUrl?.toString()

                    if (resolvedUrl != null) {
                        val shouldEmit = urlString != lastUrl ||
                            wasTunnelUp != isTunnelUp ||
                            lastTunnelUp != isTunnelUp ||
                            manual != lastManual
                        if (shouldEmit) {
                            lastUrl = urlString
                            lastManual = manual
                            lastTunnelUp = isTunnelUp
                            emit(UrlState.HasUrl(resolvedUrl))
                        }
                    } else {
                        // Fallback to standard URL resolution if no VPN/local URL is valid
                        serverManager.connectionStateProvider(serverId).urlFlow().collect { emit(it) }
                    }
                }
            }
        }
    }

    private suspend fun resolveAndApplyRoute(serverId: Int, wgConfig: WireGuardServerConfig): java.net.URL? {
        val localUrl = wgConfig.localTargetUrl.ifBlank {
            serverManager.getServer(serverId)?.connection?.internalUrl.orEmpty()
        }
        val vpnUrl = wgConfig.vpnTargetUrl.ifBlank { localUrl }

        val onHomeWifi = isWifiTransportActive() && isLocalHostReachable(localUrl)

        return if (onHomeWifi) {
            if (tunnelManager.isConnectedForServer(serverId)) {
                _transitionState.value = VpnTransitionState.SwitchingToLocal
                tunnelManager.disconnect()
                _transitionState.value = VpnTransitionState.Idle
            }
            localUrl.toHttpUrlOrNull()?.toUrl()
        } else {
            if (!tunnelManager.isConnectedForServer(serverId)) {
                _transitionState.value = VpnTransitionState.SwitchingToVpn
                val connectResult = tunnelManager.connect(serverId)
                if (connectResult.isSuccess) {
                    waitForHostReachable(vpnUrl)
                }
                _transitionState.value = VpnTransitionState.Idle
            }
            vpnUrl.toHttpUrlOrNull()?.toUrl()
        }
    }

    private fun isWifiTransportActive(): Boolean {
        val cm = connectivityManager ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private suspend fun waitForHostReachable(urlString: String) {
        if (urlString.toHttpUrlOrNull() == null) return
        repeat(VPN_READY_MAX_ATTEMPTS) { attempt ->
            if (isLocalHostReachable(urlString, VPN_READY_PROBE_TIMEOUT_MS)) {
                Timber.d("WireGuard target reachable after %d probe(s)", attempt + 1)
                return
            }
            delay(VPN_READY_RETRY_DELAY_MS)
        }
        Timber.w("WireGuard target did not respond to TCP readiness probes in time; proceeding")
    }

    private suspend fun isLocalHostReachable(urlString: String, timeoutMs: Int = LOCAL_PROBE_TIMEOUT_MS): Boolean =
        withContext(Dispatchers.IO) {
            val httpUrl = urlString.toHttpUrlOrNull() ?: return@withContext false
            val host = httpUrl.host
            val port = httpUrl.port
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }

    private fun networkChangeTicker(): Flow<Long> = callbackFlow {
        val counter = AtomicLong(0L)
        trySend(counter.incrementAndGet())

        val cm = connectivityManager
        if (cm == null) {
            close()
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(counter.incrementAndGet())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(counter.incrementAndGet())
            }

            override fun onLost(network: Network) {
                trySend(counter.incrementAndGet())
            }
        }

        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (e: SecurityException) {
            Timber.w(e, "Failed to register default network callback")
        }

        awaitClose {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
                // Ignore if callback was not registered
            }
        }
    }
}
