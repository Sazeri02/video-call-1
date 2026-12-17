package app.didar.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Incoming ringtone + vibration, outgoing ring-back tone, busy / end beeps. */
class Ringer(private val context: Context) {
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var tone: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ringbackRunning = false

    fun startIncoming() {
        stopAll()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            try {
                val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                    play()
                }
            } catch (_: Exception) {}
        }
        if (am.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator = v
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 1200), 0))
        }
    }

    /** "Ringing…" tone the caller hears. */
    fun startRingback() {
        if (ringbackRunning) return
        stopAll()
        ringbackRunning = true
        tone = try { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70) } catch (_: Exception) { null }
        val loop = object : Runnable {
            override fun run() {
                if (!ringbackRunning) return
                tone?.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1500)
                handler.postDelayed(this, 4000)
            }
        }
        handler.post(loop)
    }

    fun playBusy() = playOnce(ToneGenerator.TONE_SUP_BUSY, 2500)
    fun playEnded() = playOnce(ToneGenerator.TONE_PROP_PROMPT, 400)
    fun playJoined() = playOnce(ToneGenerator.TONE_PROP_BEEP, 200)

    private fun playOnce(type: Int, ms: Int) {
        stopAll()
        val t = try { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 60) } catch (_: Exception) { return }
        t.startTone(type, ms)
        handler.postDelayed({ t.release() }, ms + 200L)
    }

    fun stopAll() {
        ringbackRunning = false
        handler.removeCallbacksAndMessages(null)
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
        vibrator?.cancel(); vibrator = null
        tone?.release(); tone = null
    }
}
