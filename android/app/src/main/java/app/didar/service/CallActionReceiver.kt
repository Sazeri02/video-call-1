package app.didar.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.didar.call.CallManager

/** Notification buttons: decline an incoming call / hang up the ongoing call. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DECLINE -> CallManager.decline()
            ACTION_HANGUP -> CallManager.hangup()
        }
    }

    companion object {
        const val ACTION_DECLINE = "app.didar.DECLINE"
        const val ACTION_HANGUP = "app.didar.HANGUP"
    }
}
