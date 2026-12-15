package io.homeassistant.companion.android.wireguard.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.homeassistant.companion.android.common.data.servers.ServerManager
import io.homeassistant.companion.android.wireguard.data.WireGuardConfigParser
import io.homeassistant.companion.android.wireguard.data.WireGuardConfigStore
import io.homeassistant.companion.android.wireguard.data.WireGuardConfigSummary
import io.homeassistant.companion.android.wireguard.data.WireGuardServerConfig
import io.homeassistant.companion.android.wireguard.tunnel.WireGuardTunnelManager
import io.homeassistant.companion.android.wireguard.tunnel.WireGuardTunnelState
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state for the per-server WireGuard configuration screen.
 */
data class WireGuardSettingsUiState(
    val serverId: Int = -1,
    val serverName: String = "",
    val vpnEnabled: Boolean = false,
    val vpnTargetUrl: String = "",
    val localTargetUrl: String = "",
    val hasConfig: Boolean = false,
    val configSummary: WireGuardConfigSummary? = null,
    val configError: String? = null,
    val tunnelState: WireGuardTunnelState = WireGuardTunnelState.Disconnected,
)

/**
 * ViewModel for [WireGuardSettingsFragment] managing encrypted per-server WireGuard settings
 * and live tunnel control.
 */
@HiltViewModel
class WireGuardSettingsViewModel @Inject constructor(
    private val configStore: WireGuardConfigStore,
    private val tunnelManager: WireGuardTunnelManager,
    private val serverManager: ServerManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WireGuardSettingsUiState())
    val uiState: StateFlow<WireGuardSettingsUiState> = _uiState.asStateFlow()

    private var observeJob: Job? = null
    private var currentConfig = WireGuardServerConfig()

    /**
     * Loads and observes configuration and tunnel state for [serverId].
     */
    fun load(serverId: Int) {
        if (serverId < 0 || (_uiState.value.serverId == serverId && observeJob?.isActive == true)) {
            return
        }

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            val server = serverManager.getServer(serverId)
            val defaultLocalUrl = server?.connection?.internalUrl.orEmpty()
            val stored = configStore.getConfig(serverId)

            // Auto-populate local/VPN URLs from the server's internal URL if not yet configured.
            val initialized = stored.copy(
                localTargetUrl = stored.localTargetUrl.ifBlank { defaultLocalUrl },
                vpnTargetUrl = stored.vpnTargetUrl.ifBlank { defaultLocalUrl },
            )
            if (initialized != stored) {
                configStore.saveConfig(serverId, initialized)
            }

            _uiState.update {
                it.copy(
                    serverId = serverId,
                    serverName = server?.friendlyName.orEmpty(),
                )
            }

            combine(
                configStore.observeConfig(serverId),
                tunnelManager.state,
            ) { config, tunnelState ->
                currentConfig = config
                val summary = if (config.wireguardConfigRaw.isNotBlank()) {
                    WireGuardConfigParser.summarize(config.wireguardConfigRaw).getOrNull()
                } else {
                    null
                }
                _uiState.value.copy(
                    serverId = serverId,
                    vpnEnabled = config.vpnEnabled,
                    vpnTargetUrl = config.vpnTargetUrl,
                    localTargetUrl = config.localTargetUrl,
                    hasConfig = summary != null,
                    configSummary = summary,
                    tunnelState = tunnelState,
                )
            }.collect { newState ->
                _uiState.value = newState
            }
        }
    }

    fun setVpnEnabled(enabled: Boolean) {
        val serverId = _uiState.value.serverId
        if (serverId < 0) return
        viewModelScope.launch {
            configStore.saveConfig(serverId, currentConfig.copy(vpnEnabled = enabled))
            if (!enabled && tunnelManager.isConnectedForServer(serverId)) {
                tunnelManager.disconnect()
            }
        }
    }

    fun updateVpnTargetUrl(url: String) {
        val serverId = _uiState.value.serverId
        if (serverId < 0) return
        viewModelScope.launch {
            configStore.saveConfig(serverId, currentConfig.copy(vpnTargetUrl = url.trim()))
        }
    }

    fun updateLocalTargetUrl(url: String) {
        val serverId = _uiState.value.serverId
        if (serverId < 0) return
        viewModelScope.launch {
            configStore.saveConfig(serverId, currentConfig.copy(localTargetUrl = url.trim()))
        }
    }

    /**
     * Validates and stores raw WireGuard `.conf` text (from QR scan or manual paste).
     */
    fun applyRawConfig(rawConfig: String): Boolean {
        val serverId = _uiState.value.serverId
        if (serverId < 0) return false

        val parseResult = WireGuardConfigParser.parse(rawConfig)
        return parseResult.fold(
            onSuccess = {
                _uiState.update { it.copy(configError = null) }
                viewModelScope.launch {
                    configStore.saveConfig(serverId, currentConfig.copy(wireguardConfigRaw = rawConfig.trim()))
                }
                true
            },
            onFailure = { error ->
                _uiState.update { it.copy(configError = error.message ?: "Invalid configuration") }
                false
            },
        )
    }

    fun clearConfigError() {
        _uiState.update { it.copy(configError = null) }
    }

    fun clearWireGuardConfig() {
        val serverId = _uiState.value.serverId
        if (serverId < 0) return
        viewModelScope.launch {
            if (tunnelManager.isConnectedForServer(serverId)) {
                tunnelManager.disconnect()
            }
            configStore.saveConfig(
                serverId,
                currentConfig.copy(
                    vpnEnabled = false,
                    wireguardConfigRaw = "",
                ),
            )
        }
    }

    fun prepareVpnIntent(): Intent? = tunnelManager.prepareVpnIntent()

    fun connectTunnel() {
        val serverId = _uiState.value.serverId
        if (serverId < 0) return
        viewModelScope.launch {
            tunnelManager.connect(serverId)
        }
    }

    fun disconnectTunnel() {
        viewModelScope.launch {
            tunnelManager.disconnect()
        }
    }
}
