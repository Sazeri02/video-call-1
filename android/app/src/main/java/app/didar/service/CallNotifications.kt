package app.didar.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import app.didar.R
import app.didar.call.CallState
import app.didar.ui.CallActivity
import app.didar.ui.MainActivity

object CallNotifications {
    const val CH_INCOMING = "incoming_calls_v1"
    const val CH_ONGOING = "ongoing_call"
    const val CH_PRESENCE = "presence"
    const val CH_MISSED = "missed_calls"

    const val ID_INCOMING = 10
    const val ID_ONGOING = 11
    const val ID_PRESENCE = 12
    private const val ID_MISSED_BASE = 1000

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_INCOMING, context.getString(R.string.channel_incoming), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // the app plays the ringtone itself
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, context.getString(R.string.channel_ongoing), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_PRESENCE, context.getString(R.string.channel_presence), NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MISSED, context.getString(R.string.channel_missed), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun callActivityIntent(context: Context, action: String? = null): PendingIntent {
        val i = Intent(context, CallActivity::class.java).apply {
            this.action = action ?: CallActivity.ACTION_SHOW
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(context, (action ?: "show").hashCode(), i, flags())
    }

    private fun broadcast(context: Context, action: String): PendingIntent {
        val i = Intent(context, CallActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(context, action.hashCode(), i, flags())
    }

    fun showIncoming(context: Context, state: CallState) {
        val caller = Person.Builder().setName(state.inviterName).setImportant(true).build()
        val text = context.getString(
            when {
                state.groupInvite && state.video -> R.string.incoming_group_video
                state.groupInvite -> R.string.incoming_group_voice
                state.video -> R.string.incoming_video
                else -> R.string.incoming_voice
            }
        )
        val n = NotificationCompat.Builder(context, CH_INCOMING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(state.inviterName)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(callActivityIntent(context))
            .setFullScreenIntent(callActivityIntent(context), true)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    caller,
                    broadcast(context, CallActionReceiver.ACTION_DECLINE),
                    callActivityIntent(context, CallActivity.ACTION_ACCEPT),
                ).setIsVideo(state.video)
            )
            .build()
        notify(context, ID_INCOMING, n)
    }

    fun cancelIncoming(context: Context) = NotificationManagerCompat.from(context).cancel(ID_INCOMING)

    fun ongoing(context: Context, state: CallState): android.app.Notification {
        val person = Person.Builder().setName(state.title.ifEmpty { context.getString(R.string.app_name) }).build()
        val b = NotificationCompat.Builder(context, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(state.title)
            .setContentText(context.getString(if (state.camOn || state.video) R.string.ongoing_video else R.string.ongoing_voice))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(callActivityIntent(context))
            .setStyle(
                NotificationCompat.CallStyle.forOngoingCall(person, broadcast(context, CallActionReceiver.ACTION_HANGUP))
                    .setIsVideo(state.video)
            )
        if (state.connectedAtMs > 0) b.setWhen(state.connectedAtMs).setUsesChronometer(true).setShowWhen(true)
        return b.build()
    }

    fun presence(context: Context): android.app.Notification {
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags()
        )
        return NotificationCompat.Builder(context, CH_PRESENCE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.presence_notification))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
    }

    fun showMissed(context: Context, name: String, video: Boolean) {
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_TAB, 1), flags()
        )
        val n = NotificationCompat.Builder(context, CH_MISSED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.missed_call_from, name))
            .setContentText(context.getString(if (video) R.string.missed_video else R.string.missed_voice))
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        notify(context, ID_MISSED_BASE + (name.hashCode() and 0xffff), n)
    }

    private fun notify(context: Context, id: Int, n: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted.
        }
    }
}
