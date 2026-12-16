package io.homeassistant.companion.android.common.data.servers

import java.net.URL

/**
 * Optional hook implemented by app flavors with embedded VPN support to override server URLs
 * while a per-server VPN tunnel is actively connected.
 */
interface ActiveVpnUrlProvider {

    /**
     * Returns the target [URL] to use for [serverId] while its VPN tunnel is active, or `null`
     * when standard URL resolution should apply.
     */
    fun getActiveVpnUrl(serverId: Int): URL?
}
