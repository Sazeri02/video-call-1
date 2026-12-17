package app.didar.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.didar.call.CallManager

/** Foreground service for the duration of a call: keeps mic/camera alive in the background. */
class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state = CallManager.state.value
        if (!state.inCall) {
            stopSelf(); return START_NOT_STICKY
        }
        var types = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (granted(Manifest.permission.RECORD_AUDIO)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (granted(Manifest.permission.CAMERA)) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        try {
            ServiceCompat.startForeground(this, CallNotifications.ID_ONGOING, CallNotifications.ongoing(this, state), types)
        } catch (e: Exception) {
            Log.e("CallService", "startForeground failed", e)
            try {
                ServiceCompat.startForeground(this, CallNotifications.ID_ONGOING, CallNotifications.ongoing(this, state),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
            } catch (e2: Exception) {
                Log.e("CallService", "startForeground (mic only) failed", e2)
            }
        }
        return START_NOT_STICKY
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away keeps the call going, like a phone call.
    }

    companion object {
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, CallService::class.java))
            } catch (e: Exception) {
                Log.e("CallService", "start failed", e)
            }
        }

        /** Updates the notification (e.g. to start the chronometer). */
        fun refresh(context: Context) = start(context)

        fun stop(context: Context) {
            context.stopService(Intent(context, CallService::class.java))
        }
    }
}
