package io.homeassistant.companion.android.wireguard.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

private const val ENCRYPTED_PREFS_NAME = "ha_wireguard_encrypted_prefs"
private const val KEY_PREFIX = "wg_server_"

/**
 * Encrypted at-rest storage for per-server WireGuard configurations using Android Keystore
 * ([MasterKey.KeyScheme.AES256_GCM] + [EncryptedSharedPreferences]).
 *
 * Sensitive fields (`.conf` content, private keys, endpoints) are never logged.
 */
@Singleton
class WireGuardConfigStore @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    private val flows = ConcurrentHashMap<Int, MutableStateFlow<WireGuardServerConfig>>()

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            ENCRYPTED_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    /**
     * Returns the current [WireGuardServerConfig] for [serverId].
     */
    suspend fun getConfig(serverId: Int): WireGuardServerConfig = withContext(Dispatchers.IO) {
        mutex.withLock {
            readConfigLocked(serverId)
        }
    }

    /**
     * Returns the in-memory cached [WireGuardServerConfig] for [serverId] without blocking,
     * falling back to encrypted preferences if not yet observed.
     */
    fun getCachedConfig(serverId: Int): WireGuardServerConfig {
        return flows[serverId]?.value ?: readConfigSafe(serverId)
    }

    /**
     * Observes changes to the [WireGuardServerConfig] for [serverId].
     */
    fun observeConfig(serverId: Int): Flow<WireGuardServerConfig> {
        return flows.getOrPut(serverId) {
            MutableStateFlow(readConfigSafe(serverId))
        }.asStateFlow()
    }

    /**
     * Persists [config] for [serverId] in encrypted storage and notifies observers.
     */
    suspend fun saveConfig(serverId: Int, config: WireGuardServerConfig) = withContext(Dispatchers.IO) {
        mutex.withLock {
            prefs.edit {
                putBoolean(keyEnabled(serverId), config.vpnEnabled)
                putString(keyRawConfig(serverId), config.wireguardConfigRaw)
                putString(keyVpnUrl(serverId), config.vpnTargetUrl)
                putString(keyLocalUrl(serverId), config.localTargetUrl)
            }
            flows.getOrPut(serverId) { MutableStateFlow(config) }.value = config
            Timber.d(
                "Saved encrypted WireGuard configuration for serverId=%d (enabled=%b)",
                serverId,
                config.vpnEnabled,
            )
        }
    }

    /**
     * Removes the stored WireGuard configuration for [serverId].
     */
    suspend fun clearConfig(serverId: Int) = withContext(Dispatchers.IO) {
        mutex.withLock {
            prefs.edit {
                remove(keyEnabled(serverId))
                remove(keyRawConfig(serverId))
                remove(keyVpnUrl(serverId))
                remove(keyLocalUrl(serverId))
            }
            val empty = WireGuardServerConfig()
            flows.getOrPut(serverId) { MutableStateFlow(empty) }.value = empty
            Timber.d("Cleared WireGuard configuration for serverId=%d", serverId)
        }
    }

    private fun readConfigSafe(serverId: Int): WireGuardServerConfig {
        return try {
            readConfigLocked(serverId)
        } catch (e: Exception) {
            Timber.e(e, "Failed to read encrypted WireGuard configuration for serverId=%d", serverId)
            WireGuardServerConfig()
        }
    }

    private fun readConfigLocked(serverId: Int): WireGuardServerConfig {
        return WireGuardServerConfig(
            vpnEnabled = prefs.getBoolean(keyEnabled(serverId), false),
            wireguardConfigRaw = prefs.getString(keyRawConfig(serverId), "").orEmpty(),
            vpnTargetUrl = prefs.getString(keyVpnUrl(serverId), "").orEmpty(),
            localTargetUrl = prefs.getString(keyLocalUrl(serverId), "").orEmpty(),
        )
    }

    private fun keyEnabled(serverId: Int) = "${KEY_PREFIX}${serverId}_enabled"
    private fun keyRawConfig(serverId: Int) = "${KEY_PREFIX}${serverId}_config_raw"
    private fun keyVpnUrl(serverId: Int) = "${KEY_PREFIX}${serverId}_vpn_url"
    private fun keyLocalUrl(serverId: Int) = "${KEY_PREFIX}${serverId}_local_url"
}
