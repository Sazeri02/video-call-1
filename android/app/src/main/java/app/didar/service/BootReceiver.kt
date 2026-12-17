package app.didar.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.didar.DidarApp

/** Be reachable for calls again after a reboot or app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as DidarApp
        if (app.prefs.isRegistered) PresenceService.start(context, fromForeground = false)
    }
}
