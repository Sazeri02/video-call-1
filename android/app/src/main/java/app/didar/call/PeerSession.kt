package app.didar.call

import android.util.Log
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RTCStatsReport
import org.webrtc.RtpParameters
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack

/**
 * One WebRTC connection to one remote participant. A video transceiver is
 * always negotiated (even in voice calls) so turning the camera on later never
 * needs renegotiation — fewer round trips over a slow signaling path.
 * All callbacks may arrive on WebRTC threads; the listener must hop threads.
 */
class PeerSession(
    val remoteId: String,
    val isOfferer: Boolean,
    private val engine: RtcEngine,
    config: PeerConnection.RTCConfiguration,
    private val dataSaver: Boolean,
    private val listener: Listener,
) {
    interface Listener {
        fun onLocalDescription(peer: PeerSession, type: String, sdp: String)
        fun onLocalCandidate(peer: PeerSession, candidate: IceCandidate)
        fun onConnectionState(peer: PeerSession, state: PeerConnection.PeerConnectionState)
        fun onRemoteVideoTrack(peer: PeerSession, track: VideoTrack)
        fun onStats(peer: PeerSession, sample: LinkSample, inbound: InboundSample)
        /** Only the offerer can restart ICE; the answerer asks it to over signaling. */
        fun onRestartRequest(peer: PeerSession)
    }

    data class InboundSample(val lossFraction: Double?, val videoFps: Double?)

    private lateinit var pc: PeerConnection

    /** Wall-clock time media last arrived from this peer (0 = never). */
    @Volatile var lastMediaAtMs = 0L
        private set
    @Volatile private var audioSender: RtpSender? = null
    @Volatile private var videoSender: RtpSender? = null
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var remoteDescriptionSet = false
    @Volatile var closed = false
        private set
    private var lastRestartMs = 0L
    private var restartOfferAtMs = 0L
    private val senderLock = Any()
    private val statsPending = java.util.concurrent.atomic.AtomicBoolean(false)
    private val paramsQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var targetLevel = VideoLevel.HIGH
    @Volatile private var paramsEpoch = 0
    @Volatile private var appliedParamsKey = ""
    private var prevInLost = 0L
    private var prevInReceived = 0L

    val quality = QualityController(if (dataSaver) VideoLevel.LOW else VideoLevel.HIGH)

    @Volatile var cameraOn = false
        private set
    @Volatile var connectionState: PeerConnection.PeerConnectionState = PeerConnection.PeerConnectionState.NEW
        private set

    init {
        engine.exec {
            val created = engine.factory().createPeerConnection(config, Observer())
            if (created == null) Log.e(TAG, "createPeerConnection failed") else pc = created
        }
    }

    /** Runs on the ordered rtc-control thread once the connection exists. */
    private fun rtc(block: () -> Unit) = engine.exec { if (!closed && ::pc.isInitialized) block() }

    private val sdpConstraints = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
    }

    // ---- negotiation -------------------------------------------------------

    fun startAsOfferer(cameraOn: Boolean) = rtc {
        this.cameraOn = cameraOn
        val audio = pc.addTransceiver(
            engine.ensureLocalAudio(),
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV, listOf("s")),
        )
        val video = pc.addTransceiver(
            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV, listOf("s")),
        )
        audioSender = audio.sender
        videoSender = video.sender
        engine.videoTrack?.let { video.sender.setTrack(it, false) }
        applySenderParams()
        createOffer(restart = false)
    }

    private fun createOffer(restart: Boolean) {
        val constraints = MediaConstraints().apply {
            mandatory.addAll(sdpConstraints.mandatory)
            if (restart) mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver("createOffer") {
            // Observer callbacks run on WebRTC's signaling thread: calling back into the
            // PeerConnection from there can deadlock, so continue on our control thread.
            override fun onCreateSuccess(desc: SessionDescription) = rtc {
                Log.i(TAG, "offer created (restart=$restart)")
                setLocal(SessionDescription(desc.type, SdpTuner.tune(desc.description, dataSaver)))
            }
        }, constraints)
    }

    private fun setLocal(desc: SessionDescription) {
        pc.setLocalDescription(object : SimpleSdpObserver("setLocal") {
            override fun onSetSuccess() = rtc {
                Log.i(TAG, "local ${desc.type.canonicalForm()} set")
                paramsEpoch++
                // Encodings exist for every sender now (answerer side too): apply caps & priorities.
                applySenderParams()
                listener.onLocalDescription(this@PeerSession, desc.type.canonicalForm(), desc.description)
            }
        }, desc)
    }

    fun onRemoteDescription(type: String, sdp: String) = rtc {
        val sdpType = SessionDescription.Type.fromCanonicalForm(type)
        pc.setRemoteDescription(object : SimpleSdpObserver("setRemote") {
            override fun onSetSuccess() = rtc {
                remoteDescriptionSet = true
                if (sdpType == SessionDescription.Type.ANSWER) restartOfferAtMs = 0L
                synchronized(pendingRemoteCandidates) {
                    pendingRemoteCandidates.forEach { pc.addIceCandidate(it) }
                    pendingRemoteCandidates.clear()
                }
                if (sdpType == SessionDescription.Type.OFFER) answer()
            }
        }, SessionDescription(sdpType, sdp))
    }

    private fun answer() {
        // Attach local tracks once. Re-offers (ICE restarts) must not call getTransceivers()
        // again: the Java API disposes the wrappers it returned before, which would kill the
        // cached senders and make every later sender call throw.
        if (audioSender == null || videoSender == null) for (t in pc.transceivers) {
            when (t.mediaType) {
                MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO -> if (audioSender == null) {
                    t.sender.setTrack(engine.ensureLocalAudio(), false)
                    t.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                    t.sender.streams = listOf("s")
                    audioSender = t.sender
                }
                MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO -> if (videoSender == null) {
                    engine.videoTrack?.let { t.sender.setTrack(it, false) }
                    t.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                    t.sender.streams = listOf("s")
                    videoSender = t.sender
                }
                else -> {}
            }
        }
        applySenderParams()
        pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
            override fun onCreateSuccess(desc: SessionDescription) = rtc {
                setLocal(SessionDescription(desc.type, SdpTuner.tune(desc.description, dataSaver)))
            }
        }, sdpConstraints)
    }

    fun prepareAnswerer(cameraOn: Boolean) {
        this.cameraOn = cameraOn
    }

    fun addRemoteCandidate(c: IceCandidate) = rtc {
        val queued = synchronized(pendingRemoteCandidates) {
            if (!remoteDescriptionSet) pendingRemoteCandidates.add(c) else false
        }
        if (!queued) pc.addIceCandidate(c)
    }

    /** ICE restart after a network change; only the offerer initiates. */
    fun restartIce(force: Boolean = false) = rtc {
        val now = System.currentTimeMillis()
        if (!force && now - lastRestartMs < 6000) return@rtc
        lastRestartMs = now
        if (isOfferer) {
            // On a slow link the answer to the last restart may still be on its way; a new
            // offer would invalidate it and the restart would never complete.
            if (restartOfferAtMs != 0L && now - restartOfferAtMs < RESTART_OFFER_WAIT_MS) {
                Log.i(TAG, "ICE restart with $remoteId already in flight")
                return@rtc
            }
            restartOfferAtMs = now
            Log.i(TAG, "ICE restart with $remoteId (signaling ${pc.signalingState()})")
            createOffer(restart = true)
        } else {
            Log.i(TAG, "asking $remoteId to restart ICE")
            listener.onRestartRequest(this)
        }
    }

    // ---- media control -----------------------------------------------------

    fun setCamera(on: Boolean) {
        cameraOn = on
        rtc {
            val sender = videoSender
            if (on && sender != null && sender.track() == null) engine.videoTrack?.let { sender.setTrack(it, false) }
            applySenderParams()
        }
    }

    fun applyLevel(level: VideoLevel) = rtc { applySenderParams(level) }

    /**
     * Sender parameters are applied on their own thread: setParameters waits for WebRTC's worker
     * thread, which can be busy for a long time on a slow phone, and that must never hold up
     * answers or ICE restarts. Requests are coalesced; only the latest state is applied.
     */
    private fun applySenderParams(level: VideoLevel = quality.level) {
        targetLevel = level
        if (!paramsQueued.compareAndSet(false, true)) return
        engine.execParams {
            paramsQueued.set(false)
            synchronized(senderLock) { if (!closed) applySenderParamsNow(targetLevel) }
        }
    }

    private fun applySenderParamsNow(level: VideoLevel) {
        val key = "$level/$cameraOn/$paramsEpoch"
        if (key == appliedParamsKey) return
        try {
            audioSender?.let { s ->
                val p = s.parameters
                p.encodings.firstOrNull()?.let { e ->
                    e.maxBitrateBps = if (dataSaver) 16_000 else 32_000
                    e.networkPriority = 3 // high: audio first when the link is congested
                    e.bitratePriority = 4.0
                }
                s.parameters = p
            }
            videoSender?.let { s ->
                val p = s.parameters
                p.degradationPreference = RtpParameters.DegradationPreference.BALANCED
                p.encodings.firstOrNull()?.let { e ->
                    e.active = cameraOn && level != VideoLevel.OFF
                    e.maxBitrateBps = level.maxBitrateBps.coerceAtLeast(30_000)
                    e.minBitrateBps = 20_000
                    e.scaleResolutionDownBy = level.scaleDown
                    e.maxFramerate = level.maxFps
                    e.networkPriority = 1
                    e.bitratePriority = 1.0
                }
                s.parameters = p
            }
            appliedParamsKey = key
        } catch (e: Exception) {
            Log.w(TAG, "applySenderParams: ${e.message}")
        }
    }

    // ---- stats -------------------------------------------------------------

    /** Stats are best-effort: skipped while the previous request is outstanding, off the control thread. */
    fun collectStats() {
        if (closed || !statsPending.compareAndSet(false, true)) return
        engine.execParams {
            synchronized(senderLock) {
                if (closed || !::pc.isInitialized) { statsPending.set(false); return@execParams }
                pc.getStats { report ->
                    statsPending.set(false)
                    if (!closed) listener.onStats(this, parseOutbound(report), parseInbound(report))
                }
            }
        }
    }

    private fun parseOutbound(report: RTCStatsReport): LinkSample {
        var bw: Double? = null
        var rtt: Double? = null
        var loss: Double? = null
        for (s in report.statsMap.values) {
            when (s.type) {
                "candidate-pair" -> {
                    val m = s.members
                    if (m["nominated"] == true && m["state"] == "succeeded") {
                        (m["availableOutgoingBitrate"] as? Number)?.let { bw = it.toDouble() }
                        (m["currentRoundTripTime"] as? Number)?.let { rtt = it.toDouble() }
                    }
                }
                "remote-inbound-rtp" -> {
                    val f = (s.members["fractionLost"] as? Number)?.toDouble()
                    if (f != null) loss = maxOf(loss ?: 0.0, f)
                    if (rtt == null) (s.members["roundTripTime"] as? Number)?.let { rtt = it.toDouble() }
                }
            }
        }
        return LinkSample(bw, loss, rtt)
    }

    private fun parseInbound(report: RTCStatsReport): InboundSample {
        var lost = 0L
        var received = 0L
        var fps: Double? = null
        for (s in report.statsMap.values) {
            if (s.type != "inbound-rtp") continue
            lost += (s.members["packetsLost"] as? Number)?.toLong() ?: 0
            received += (s.members["packetsReceived"] as? Number)?.toLong() ?: 0
            if (s.members["kind"] == "video") fps = (s.members["framesPerSecond"] as? Number)?.toDouble() ?: 0.0
        }
        val dLost = (lost - prevInLost).coerceAtLeast(0)
        val dRecv = (received - prevInReceived).coerceAtLeast(0)
        prevInLost = lost
        prevInReceived = received
        if (dRecv > 0) lastMediaAtMs = System.currentTimeMillis()
        val frac = if (dLost + dRecv > 10) dLost.toDouble() / (dLost + dRecv) else null
        return InboundSample(frac, fps)
    }

    fun close() {
        if (closed) return
        closed = true
        engine.exec {
            synchronized(senderLock) {
                if (::pc.isInitialized) try { pc.dispose() } catch (e: Exception) { Log.w(TAG, "dispose: ${e.message}") }
            }
        }
    }

    private inner class Observer : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) = listener.onLocalCandidate(this@PeerSession, candidate)
        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            connectionState = newState
            listener.onConnectionState(this@PeerSession, newState)
        }
        override fun onTrack(transceiver: RtpTransceiver) {
            val track = transceiver.receiver.track()
            if (track is VideoTrack) listener.onRemoteVideoTrack(this@PeerSession, track)
        }
        override fun onSignalingChange(state: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onSelectedCandidatePairChanged(event: CandidatePairChangeEvent) {}
        override fun onAddStream(stream: MediaStream) {}
        override fun onRemoveStream(stream: MediaStream) {}
        override fun onDataChannel(dc: DataChannel) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {}
    }

    private open class SimpleSdpObserver(private val what: String) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) { Log.e(TAG, "$what failed: $error") }
        override fun onSetFailure(error: String?) { Log.e(TAG, "$what failed: $error") }
    }

    private companion object {
        const val TAG = "PeerSession"
        const val RESTART_OFFER_WAIT_MS = 20_000L
    }
}
