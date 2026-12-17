package app.didar.call

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager

enum class AudioRoute { EARPIECE, SPEAKER, BLUETOOTH, WIRED }

/** Speaker / earpiece / Bluetooth / wired headset switching plus the proximity screen-off. */
class AudioRouter(private val context: Context) {
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var proximityLock: PowerManager.WakeLock? = null
    private var savedMode = AudioManager.MODE_NORMAL
    var route: AudioRoute = AudioRoute.EARPIECE
        private set

    fun start(video: Boolean): AudioRoute {
        savedMode = am.mode
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                ).build()
            am.requestAudioFocus(req)
            focusRequest = req
        }
        am.isMicrophoneMute = false
        val default = when {
            hasDevice(AudioDeviceInfo.TYPE_BLUETOOTH_SCO) -> AudioRoute.BLUETOOTH
            hasDevice(AudioDeviceInfo.TYPE_WIRED_HEADSET) || hasDevice(AudioDeviceInfo.TYPE_WIRED_HEADPHONES) ||
                hasDevice(AudioDeviceInfo.TYPE_USB_HEADSET) -> AudioRoute.WIRED
            video -> AudioRoute.SPEAKER
            else -> AudioRoute.EARPIECE
        }
        setRoute(default)
        return route
    }

    fun available(): List<AudioRoute> = buildList {
        if (hasDevice(AudioDeviceInfo.TYPE_WIRED_HEADSET) || hasDevice(AudioDeviceInfo.TYPE_WIRED_HEADPHONES) ||
            hasDevice(AudioDeviceInfo.TYPE_USB_HEADSET)
        ) add(AudioRoute.WIRED) else add(AudioRoute.EARPIECE)
        add(AudioRoute.SPEAKER)
        if (hasDevice(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)) add(AudioRoute.BLUETOOTH)
    }

    /** Cycles to the next available output, like tapping the speaker button. */
    fun toggle(): AudioRoute {
        val routes = available()
        val next = routes[(routes.indexOf(route) + 1).mod(routes.size)]
        setRoute(next)
        return route
    }

    @Suppress("DEPRECATION")
    fun setRoute(r: AudioRoute) {
        route = r
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val type = when (r) {
                AudioRoute.SPEAKER -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                AudioRoute.BLUETOOTH -> AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                AudioRoute.WIRED -> null
                AudioRoute.EARPIECE -> AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            }
            if (type == null) am.clearCommunicationDevice()
            else am.availableCommunicationDevices.firstOrNull { it.type == type }?.let { am.setCommunicationDevice(it) }
        } else {
            if (r == AudioRoute.BLUETOOTH) {
                am.startBluetoothSco(); am.isBluetoothScoOn = true
            } else if (am.isBluetoothScoOn) {
                am.stopBluetoothSco(); am.isBluetoothScoOn = false
            }
            am.isSpeakerphoneOn = r == AudioRoute.SPEAKER
        }
        updateProximity()
    }

    private var proximityWanted = false

    /** Turn the screen off when held to the ear (voice calls on the earpiece). */
    fun setProximityEnabled(enabled: Boolean) {
        proximityWanted = enabled
        updateProximity()
    }

    @SuppressLint("WakelockTimeout")
    private fun updateProximity() {
        val want = proximityWanted && route == AudioRoute.EARPIECE
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (want) {
            if (proximityLock == null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                proximityLock = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "didar:proximity")
            }
            proximityLock?.takeIf { !it.isHeld }?.acquire()
        } else {
            proximityLock?.takeIf { it.isHeld }?.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
        }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        proximityWanted = false
        updateProximity()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.clearCommunicationDevice()
        else {
            if (am.isBluetoothScoOn) { am.stopBluetoothSco(); am.isBluetoothScoOn = false }
            am.isSpeakerphoneOn = false
        }
        am.mode = savedMode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focusRequest?.let { am.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun hasDevice(type: Int): Boolean =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == type }
}
