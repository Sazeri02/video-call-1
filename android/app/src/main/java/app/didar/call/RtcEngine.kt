package app.didar.call

import android.content.Context
import android.util.Log
import app.didar.net.IceServerConfig
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

/** Owns the WebRTC factory and the local microphone / camera. One per process. */
class RtcEngine(private val context: Context) {
    val eglBase: EglBase by lazy { EglBase.create() }
    private var factory: PeerConnectionFactory? = null
    private var adm: JavaAudioDeviceModule? = null

    private var audioSource: AudioSource? = null
    var audioTrack: AudioTrack? = null
        private set
    private var videoSource: VideoSource? = null
    var videoTrack: VideoTrack? = null
        private set
    private var capturer: CameraVideoCapturer? = null
    private var surfaceHelper: SurfaceTextureHelper? = null
    private var capturing = false
    var isFrontCamera = true
        private set

    fun factory(): PeerConnectionFactory {
        factory?.let { return it }
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .setFieldTrials(FIELD_TRIALS)
                .createInitializationOptions()
        )
        val admodule = JavaAudioDeviceModule.builder(context.applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .setUseStereoInput(false)
            .setUseStereoOutput(false)
            .createAudioDeviceModule()
        adm = admodule
        val f = PeerConnectionFactory.builder()
            .setAudioDeviceModule(admodule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, false))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .setOptions(PeerConnectionFactory.Options())
            .createPeerConnectionFactory()
        factory = f
        return f
    }

    fun ensureLocalAudio(): AudioTrack {
        audioTrack?.let { return it }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        val src = factory().createAudioSource(constraints)
        audioSource = src
        return factory().createAudioTrack("a0", src).also { audioTrack = it }
    }

    fun setMicEnabled(enabled: Boolean) {
        audioTrack?.setEnabled(enabled)
    }

    /** Creates the camera track (not yet capturing). Returns null without a camera. */
    fun ensureLocalVideo(): VideoTrack? {
        videoTrack?.let { return it }
        val enumerator = Camera2Enumerator(context)
        val names = enumerator.deviceNames
        val name = names.firstOrNull { enumerator.isFrontFacing(it) } ?: names.firstOrNull() ?: return null
        isFrontCamera = enumerator.isFrontFacing(name)
        val cap = enumerator.createCapturer(name, null) ?: return null
        val src = factory().createVideoSource(false)
        val helper = SurfaceTextureHelper.create("capture", eglBase.eglBaseContext)
        cap.initialize(helper, context, src.capturerObserver)
        capturer = cap
        videoSource = src
        surfaceHelper = helper
        return factory().createVideoTrack("v0", src).also { videoTrack = it }
    }

    fun startCamera(dataSaver: Boolean) {
        val cap = capturer ?: return
        if (capturing) return
        try {
            if (dataSaver) cap.startCapture(320, 240, 15) else cap.startCapture(640, 480, 24)
            capturing = true
        } catch (e: Exception) {
            Log.e(TAG, "startCapture failed", e)
        }
    }

    fun stopCamera() {
        if (!capturing) return
        try { capturer?.stopCapture() } catch (_: InterruptedException) {}
        capturing = false
    }

    /** Lowers the capture resolution itself when the link is very weak (saves CPU too). */
    fun adaptCapture(level: VideoLevel, dataSaver: Boolean) {
        val src = videoSource ?: return
        when (level) {
            VideoLevel.HIGH -> src.adaptOutputFormat(640, 480, if (dataSaver) 15 else 24)
            VideoLevel.MEDIUM -> src.adaptOutputFormat(480, 360, 20)
            VideoLevel.LOW -> src.adaptOutputFormat(320, 240, 15)
            VideoLevel.VERY_LOW, VideoLevel.OFF -> src.adaptOutputFormat(240, 180, 10)
        }
    }

    fun switchCamera(onDone: (Boolean) -> Unit) {
        val cap = capturer ?: return
        cap.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFront: Boolean) {
                isFrontCamera = isFront
                onDone(isFront)
            }
            override fun onCameraSwitchError(error: String?) {
                Log.w(TAG, "switch camera: $error")
            }
        })
    }

    fun rtcConfig(ice: List<IceServerConfig>): PeerConnection.RTCConfiguration {
        val servers = ice.map { s ->
            PeerConnection.IceServer.builder(s.urls).apply {
                s.username?.let { setUsername(it) }
                s.credential?.let { setPassword(it) }
            }.createIceServer()
        }.ifEmpty { listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()) }
        return PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            keyType = PeerConnection.KeyType.ECDSA
            iceCandidatePoolSize = 2
            // Detect a dead path faster so ICE can switch (e.g. Wi-Fi -> mobile data).
            iceConnectionReceivingTimeout = 4000
            iceBackupCandidatePairPingInterval = 5000
        }
    }

    /** Releases camera & mic, keeps the factory for the next call. */
    fun releaseMedia() {
        stopCamera()
        try { capturer?.dispose() } catch (_: Exception) {}
        capturer = null
        surfaceHelper?.dispose(); surfaceHelper = null
        videoTrack?.dispose(); videoTrack = null
        videoSource?.dispose(); videoSource = null
        audioTrack?.dispose(); audioTrack = null
        audioSource?.dispose(); audioSource = null
    }

    companion object {
        private const val TAG = "RtcEngine"
        // Send-side bandwidth estimation for audio lets Opus adapt down to a
        // few kbps on terrible links instead of flooding them.
        private const val FIELD_TRIALS =
            "WebRTC-Audio-SendSideBwe/Enabled/" +
                "WebRTC-Audio-Allocation/min:6kbps,max:32kbps/" +
                "WebRTC-Audio-OpusMinPacketLossRate/Enabled-5/" +
                "WebRTC-SendSideBwe-WithOverhead/Enabled/"
    }
}
