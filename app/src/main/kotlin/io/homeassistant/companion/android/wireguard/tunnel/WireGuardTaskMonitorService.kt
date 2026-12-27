package io.homeassistant.companion.android.wireguard.tunnel

import android.app.Service
import android.content.Intent
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import timber.log.Timber

/**
 * Lightweight background-free monitor service whose sole purpose is receiving [onTaskRemoved]
 * when the user swipes the app away from Recents, tearing down the active WireGuard tunnel
 * immediately even if the 30-second background grace period has not elapsed yet.
 */
@AndroidEntryPoint
class WireGuardTaskMonitorService : Service() {

    @Inject
    lateinit var tunnelManager: WireGuardTunnelManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Timber.i("App task removed from Recents; disconnecting WireGuard tunnel immediately")
        tunnelManager.disconnectSynchronously()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }
}
