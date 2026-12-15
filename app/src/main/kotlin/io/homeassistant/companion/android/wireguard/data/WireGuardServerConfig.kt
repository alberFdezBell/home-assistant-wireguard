package io.homeassistant.companion.android.wireguard.data

import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Persistent WireGuard VPN configuration associated with a single Home Assistant server.
 *
 * @property vpnEnabled Whether automatic WireGuard VPN switching is enabled for this server.
 * @property wireguardConfigRaw Raw WireGuard `.conf` content (stored encrypted at rest).
 * @property vpnTargetUrl Target server URL to use while the WireGuard tunnel is active.
 * @property localTargetUrl Direct local network URL used to probe home network reachability.
 */
data class WireGuardServerConfig(
    val vpnEnabled: Boolean = false,
    val wireguardConfigRaw: String = "",
    val vpnTargetUrl: String = "",
    val localTargetUrl: String = "",
) {
    val hasValidConfig: Boolean
        get() = wireguardConfigRaw.isNotBlank() && WireGuardConfigParser.parse(wireguardConfigRaw).isSuccess
}

/**
 * Non-sensitive summary of a parsed WireGuard configuration for UI display.
 * Private keys are intentionally excluded.
 */
data class WireGuardConfigSummary(
    val interfaceAddresses: List<String>,
    val peerEndpoints: List<String>,
    val dnsServers: List<String>,
)

/**
 * Parses and validates WireGuard `.conf` text using the official WireGuard tunnel parser.
 */
object WireGuardConfigParser {

    /**
     * Parses [rawConfig] into a [Config] instance, returning a failure if syntax is invalid.
     */
    fun parse(rawConfig: String): Result<Config> {
        val trimmed = rawConfig.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("WireGuard configuration is empty"))
        }
        return try {
            val stream = ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8))
            Result.success(Config.parse(stream))
        } catch (e: BadConfigException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(e)
        }
    }

    /**
     * Extracts a safe [WireGuardConfigSummary] without exposing private keys.
     */
    fun summarize(rawConfig: String): Result<WireGuardConfigSummary> {
        return parse(rawConfig).map { config ->
            val iface = config.`interface`
            val addresses = iface.addresses.map { it.toString() }
            val dns = iface.dnsServers.mapNotNull { it.hostAddress }
            val endpoints = config.peers.mapNotNull { peer ->
                val endpoint = peer.endpoint
                if (endpoint.isPresent) endpoint.get().toString() else null
            }
            WireGuardConfigSummary(
                interfaceAddresses = addresses,
                peerEndpoints = endpoints,
                dnsServers = dns,
            )
        }
    }
}
