package io.homeassistant.companion.android.wireguard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.homeassistant.companion.android.common.R as commonR
import io.homeassistant.companion.android.frontend.barcode.ui.BarcodeScanner
import io.homeassistant.companion.android.wireguard.tunnel.WireGuardTunnelState

/**
 * Jetpack Compose settings screen for configuring per-server WireGuard VPN.
 */
@Composable
fun WireGuardSettingsScreen(
    uiState: WireGuardSettingsUiState,
    onVpnEnabledChanged: (Boolean) -> Unit,
    onVpnTargetUrlChanged: (String) -> Unit,
    onLocalTargetUrlChanged: (String) -> Unit,
    onApplyRawConfig: (String) -> Boolean,
    onClearConfig: () -> Unit,
    onConnectTunnel: () -> Unit,
    onDisconnectTunnel: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showQrScanner by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var vpnUrlDraft by remember(uiState.vpnTargetUrl) { mutableStateOf(uiState.vpnTargetUrl) }
    var localUrlDraft by remember(uiState.localTargetUrl) { mutableStateOf(uiState.localTargetUrl) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (uiState.serverName.isNotBlank()) {
                Text(
                    text = uiState.serverName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // Enable / disable automatic VPN switch
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(commonR.string.wireguard_vpn_enable_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(commonR.string.wireguard_vpn_enable_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiState.vpnEnabled,
                        onCheckedChange = onVpnEnabledChanged,
                        enabled = uiState.hasConfig,
                    )
                }
            }

            // Real-time tunnel status & manual test controls
            TunnelStatusCard(
                serverId = uiState.serverId,
                tunnelState = uiState.tunnelState,
                hasConfig = uiState.hasConfig,
                onConnect = onConnectTunnel,
                onDisconnect = onDisconnectTunnel,
            )

            // WireGuard config summary & QR / paste actions
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val summary = uiState.configSummary
                    if (summary != null) {
                        Text(
                            text = stringResource(commonR.string.wireguard_config_saved),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (summary.peerEndpoints.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    commonR.string.wireguard_config_endpoint,
                                    summary.peerEndpoints.joinToString(),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (summary.interfaceAddresses.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    commonR.string.wireguard_config_address,
                                    summary.interfaceAddresses.joinToString(),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Text(
                            text = stringResource(commonR.string.wireguard_config_private_key_masked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = stringResource(commonR.string.wireguard_config_missing),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Button(
                        onClick = { showQrScanner = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(commonR.string.wireguard_scan_qr))
                    }

                    OutlinedButton(
                        onClick = { showPasteDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(commonR.string.wireguard_paste_config))
                    }

                    if (uiState.hasConfig) {
                        TextButton(
                            onClick = onClearConfig,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text(stringResource(commonR.string.wireguard_clear_config))
                        }
                    }
                }
            }

            // Target URLs
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = vpnUrlDraft,
                        onValueChange = {
                            vpnUrlDraft = it
                            onVpnTargetUrlChanged(it)
                        },
                        label = { Text(stringResource(commonR.string.wireguard_vpn_url_label)) },
                        placeholder = { Text(stringResource(commonR.string.wireguard_vpn_url_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = localUrlDraft,
                        onValueChange = {
                            localUrlDraft = it
                            onLocalTargetUrlChanged(it)
                        },
                        label = { Text(stringResource(commonR.string.wireguard_local_url_label)) },
                        placeholder = { Text(stringResource(commonR.string.wireguard_local_url_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            uiState.configError?.let { error ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(commonR.string.wireguard_config_invalid, error),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissError) {
                            Text(stringResource(android.R.string.ok))
                        }
                    }
                }
            }
        }

        if (showQrScanner) {
            BarcodeScanner(
                title = stringResource(commonR.string.wireguard_scan_qr),
                description = stringResource(commonR.string.wireguard_scan_qr_subtitle),
                alternativeOptionLabel = stringResource(commonR.string.wireguard_paste_config),
                onResult = { rawValue, _ ->
                    showQrScanner = false
                    @Suppress("UNUSED_VARIABLE")
                    val ignored = onApplyRawConfig(rawValue)
                },
                onCancel = { forAction ->
                    showQrScanner = false
                    if (forAction) {
                        showPasteDialog = true
                    }
                },
            )
        }
    }

    if (showPasteDialog) {
        PasteConfigDialog(
            onDismiss = { showPasteDialog = false },
            onSave = { raw ->
                if (onApplyRawConfig(raw)) {
                    showPasteDialog = false
                }
            },
        )
    }
}

@Composable
private fun TunnelStatusCard(
    serverId: Int,
    tunnelState: WireGuardTunnelState,
    hasConfig: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val isConnectedForThisServer = tunnelState is WireGuardTunnelState.Connected && tunnelState.serverId == serverId
    val isConnectingForThisServer = tunnelState is WireGuardTunnelState.Connecting && tunnelState.serverId == serverId

    val statusText = when {
        tunnelState is WireGuardTunnelState.Connected && tunnelState.serverId == serverId -> stringResource(
            commonR.string.wireguard_status_connected,
            tunnelState.tunnelAddresses.joinToString(),
        )
        isConnectingForThisServer -> stringResource(commonR.string.wireguard_status_connecting)
        tunnelState is WireGuardTunnelState.PermissionRequired && tunnelState.serverId == serverId ->
            stringResource(commonR.string.wireguard_status_permission_required)
        tunnelState is WireGuardTunnelState.Error && tunnelState.serverId == serverId ->
            stringResource(commonR.string.wireguard_status_error, tunnelState.reason)
        else -> stringResource(commonR.string.wireguard_status_disconnected)
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(commonR.string.wireguard_status_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (isConnectedForThisServer) {
                    OutlinedButton(onClick = onDisconnect) {
                        Text(stringResource(commonR.string.wireguard_disconnect_now))
                    }
                } else {
                    Button(
                        onClick = onConnect,
                        enabled = hasConfig && !isConnectingForThisServer,
                    ) {
                        Text(stringResource(commonR.string.wireguard_connect_now))
                    }
                }
            }
        }
    }
}

@Composable
private fun PasteConfigDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(commonR.string.wireguard_paste_dialog_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(commonR.string.wireguard_paste_dialog_hint)) },
                minLines = 6,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onSave(text) }) {
                Text(stringResource(commonR.string.wireguard_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(commonR.string.cancel))
            }
        },
    )
}
