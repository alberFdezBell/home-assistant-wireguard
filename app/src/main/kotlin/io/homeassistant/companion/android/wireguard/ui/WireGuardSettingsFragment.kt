package io.homeassistant.companion.android.wireguard.ui

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.homeassistant.companion.android.common.R as commonR
import io.homeassistant.companion.android.common.compose.theme.HATheme

/**
 * Fragment hosting [WireGuardSettingsScreen] with [WindowManager.LayoutParams.FLAG_SECURE]
 * enabled while visible to prevent screenshots of WireGuard configuration details.
 */
@AndroidEntryPoint
class WireGuardSettingsFragment : Fragment() {

    companion object {
        const val EXTRA_SERVER = "server"
    }

    private val viewModel: WireGuardSettingsViewModel by viewModels()
    private var serverId: Int = -1
    private var pendingEnableOnPermission = false

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                if (pendingEnableOnPermission) {
                    viewModel.setVpnEnabled(true)
                }
                viewModel.connectTunnel()
            }
            pendingEnableOnPermission = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            serverId = it.getInt(EXTRA_SERVER, serverId)
        }
        viewModel.load(serverId)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return ComposeView(requireContext()).apply {
            setContent {
                HATheme {
                    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                    WireGuardSettingsScreen(
                        uiState = uiState,
                        onVpnEnabledChanged = { enabled ->
                            if (enabled) {
                                val prepareIntent = viewModel.prepareVpnIntent()
                                if (prepareIntent != null) {
                                    pendingEnableOnPermission = true
                                    vpnPermissionLauncher.launch(prepareIntent)
                                } else {
                                    viewModel.setVpnEnabled(true)
                                }
                            } else {
                                viewModel.setVpnEnabled(false)
                            }
                        },
                        onVpnTargetUrlChanged = viewModel::updateVpnTargetUrl,
                        onLocalTargetUrlChanged = viewModel::updateLocalTargetUrl,
                        onApplyRawConfig = viewModel::applyRawConfig,
                        onClearConfig = viewModel::clearWireGuardConfig,
                        onConnectTunnel = {
                            val prepareIntent = viewModel.prepareVpnIntent()
                            if (prepareIntent != null) {
                                pendingEnableOnPermission = false
                                vpnPermissionLauncher.launch(prepareIntent)
                            } else {
                                viewModel.connectTunnel()
                            }
                        },
                        onDisconnectTunnel = viewModel::disconnectTunnel,
                        onDismissError = viewModel::clearConfigError,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        activity?.title = getString(commonR.string.wireguard_vpn_title)
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onPause() {
        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onPause()
    }
}
