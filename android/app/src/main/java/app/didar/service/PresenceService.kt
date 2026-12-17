package app.didar.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.didar.DidarApp

/**
 * Keeps the process (and therefore the signaling long-poll) alive while the
 * app is in the background, so incoming calls ring without needing Google
 * push services (which are unreliable or unavailable for many users).
 */
class PresenceService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as DidarApp
        if (!app.prefs.isRegistered) {
            stopSelf(); return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, CallNotifications.ID_PRESENCE, CallNotifications.presence(this),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (e: Exception) {
            Log.w("PresenceService", "startForeground failed: ${e.message}")
        }
        app.signaling.start()
        return START_STICKY
    }

    companion object {
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, PresenceService::class.java))
            } catch (e: Exception) {
                Log.w("PresenceService", "cannot start: ${e.message}")
            }
        }
    }
}
