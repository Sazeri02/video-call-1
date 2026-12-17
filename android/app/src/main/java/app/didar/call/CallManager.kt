package app.didar.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import app.didar.R
import app.didar.data.CallDirection
import app.didar.data.CallLogEntry
import app.didar.data.CallLogStore
import app.didar.data.Peer
import app.didar.data.Prefs
import app.didar.net.Signaling
import app.didar.service.CallNotifications
import app.didar.service.CallService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.VideoTrack
import java.util.UUID

/**
 * The call state machine. Everything runs on the main thread; WebRTC callbacks
 * are posted here. Supports 1:1 and small group (mesh) voice/video calls.
 *
 * Signaling messages (all carry callId):
 *  invite{video,members} · ringing · accept · decline · busy · cancel ·
 *  roster{members} · join · offer{sdp} · answer{sdp} · ice{c} · leave ·
 *  state{mic,cam,vp} · video-req · video-ok · video-no
 */
@SuppressLint("StaticFieldLeak")
object CallManager {
    private const val TAG = "CallManager"
    private const val RING_TIMEOUT_MS = 45_000L
    private const val CONNECT_TIMEOUT_MS = 40_000L
    private const val RECONNECT_GIVE_UP_MS = 60_000L
    private const val MEDIA_ALIVE_MS = 10_000L
    private const val STALE_INVITE_MS = 40_000L

    private lateinit var app: Context
    private lateinit var prefs: Prefs
    private lateinit var signaling: Signaling
    private lateinit var callLog: CallLogStore
    lateinit var engine: RtcEngine
        private set
    private lateinit var router: AudioRouter
    private lateinit var ringer: Ringer

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state

    private val sessions = mutableMapOf<String, PeerSession>()
    private val participants = linkedMapOf<String, Participant>()
    private val timers = mutableMapOf<String, Job>()
    private var statsJob: Job? = null
    private var heartbeatJob: Job? = null
    private var dataSaver = false
    private var everConnected = false
    private var startedAtMs = 0L
    private var logPeers = linkedMapOf<String, String>()
    private val recentEndedCalls = ArrayDeque<String>()

    val myId: String get() = prefs.userId

    fun init(context: Context, prefs: Prefs, signaling: Signaling, callLog: CallLogStore) {
        app = context.applicationContext
        this.prefs = prefs
        this.signaling = signaling
        this.callLog = callLog
        engine = RtcEngine(app)
        router = AudioRouter(app)
        ringer = Ringer(app)
        scope.launch { signaling.incoming.collect { onSignal(it) } }
    }

    private fun update(block: (CallState) -> CallState) {
        _state.value = block(_state.value).copy(participants = participants.values.toList())
        signaling.fastMode = _state.value.phase != Phase.IDLE
    }

    private fun notice(resId: Int, arg: String? = null) = update { it.copy(notice = Notice(resId, arg)) }

    private fun hasPermission(p: String) = ContextCompat.checkSelfPermission(app, p) == PackageManager.PERMISSION_GRANTED

    // =====================================================================
    // User actions
    // =====================================================================

    /** Starts a call to one or more people. Returns false if already in a call. */
    fun startCall(peers: List<Peer>, video: Boolean): Boolean {
        if (_state.value.inCall) return false
        val targets = peers.filter { it.id != myId }.distinctBy { it.id }.take(MAX_GROUP_SIZE - 1)
        if (targets.isEmpty()) return false
        resetInternals()
        dataSaver = prefs.dataSaver
        val callId = UUID.randomUUID().toString()
        targets.forEach { participants[it.id] = Participant(it.id, it.name, ParticipantStatus.INVITED) }
        targets.forEach { logPeers[it.id] = it.name }
        startedAtMs = System.currentTimeMillis()
        val camOn = video && hasPermission(Manifest.permission.CAMERA)
        update {
            CallState(
                phase = Phase.OUTGOING, callId = callId, video = video, outgoing = true,
                inviterId = myId, inviterName = prefs.name.orEmpty(), camOn = camOn,
            )
        }
        prepareMedia(camOn)
        scope.launch { withTimeoutOrNull(3000) { signaling.refreshIce() } }
        val members = JSONArray().put(JSONObject().put("id", myId).put("name", prefs.name))
        targets.forEach { p ->
            signaling.send(p.id, msg("invite", callId).put("video", video).put("members", members).put(
                "others", JSONArray(targets.filter { it.id != p.id }.map { JSONObject().put("id", it.id).put("name", it.name) })
            ))
            startTimer("ring:${p.id}", RING_TIMEOUT_MS) { onRingTimeout(p.id) }
        }
        ringer.startRingback()
        CallService.start(app)
        return true
    }

    /** Invite someone else into the current call (group call). */
    fun addParticipant(peer: Peer): Boolean {
        val s = _state.value
        if (!s.inCall || s.phase == Phase.INCOMING) return false
        if (participants[peer.id]?.status?.let { it != ParticipantStatus.LEFT } == true) return true
        if (s.active.size + 1 >= MAX_GROUP_SIZE) {
            notice(R.string.group_full); return false
        }
        participants[peer.id] = Participant(peer.id, peer.name, ParticipantStatus.INVITED)
        logPeers[peer.id] = peer.name
        val members = JSONArray().put(JSONObject().put("id", myId).put("name", prefs.name))
        participants.values.filter { it.status == ParticipantStatus.CONNECTED && it.id != peer.id }.forEach {
            members.put(JSONObject().put("id", it.id).put("name", it.name))
        }
        signaling.send(peer.id, msg("invite", s.callId).put("video", s.video).put("members", members))
        startTimer("ring:${peer.id}", RING_TIMEOUT_MS) { onRingTimeout(peer.id) }
        update { it }
        return true
    }

    fun accept() {
        val s = _state.value
        Log.i(TAG, "accept: phase=${s.phase}")
        if (s.phase != Phase.INCOMING) return
        ringer.stopAll()
        CallNotifications.cancelIncoming(app)
        cancelTimer("incoming")
        dataSaver = prefs.dataSaver
        val camOn = s.video && hasPermission(Manifest.permission.CAMERA)
        participants[s.inviterId]?.let { participants[s.inviterId] = it.copy(status = ParticipantStatus.CONNECTING) }
        // Other members listed in the invite are only shown; the inviter sends the real roster.
        participants.keys.filter { it != s.inviterId }.forEach { participants.remove(it) }
        startedAtMs = System.currentTimeMillis()
        update { it.copy(phase = Phase.CONNECTING, camOn = camOn) }
        prepareMedia(camOn)
        CallService.start(app)
        scope.launch {
            withTimeoutOrNull(2500) { signaling.refreshIce() }
            signaling.send(s.inviterId, msg("accept", s.callId))
        }
        startTimer("connect:${s.inviterId}", CONNECT_TIMEOUT_MS) { onConnectTimeout(s.inviterId) }
    }

    fun decline() {
        val s = _state.value
        if (s.phase != Phase.INCOMING) return
        signaling.send(s.inviterId, msg("decline", s.callId))
        finish(EndReason.DECLINED, log = CallDirection.DECLINED)
    }

    fun hangup() {
        val s = _state.value
        when (s.phase) {
            Phase.INCOMING -> decline()
            Phase.IDLE, Phase.ENDED -> {}
            else -> {
                participants.values.filter { it.status != ParticipantStatus.LEFT }.forEach { p ->
                    val type = if (p.status == ParticipantStatus.INVITED || p.status == ParticipantStatus.RINGING) "cancel" else "leave"
                    signaling.send(p.id, msg(type, s.callId))
                }
                finish(EndReason.ENDED, log = if (s.outgoing) CallDirection.OUTGOING else CallDirection.INCOMING)
            }
        }
    }

    /** Leaves the "ended" screen. */
    fun dismissEnded() {
        if (_state.value.phase == Phase.ENDED) {
            cancelTimer("dismiss")
            participants.clear()
            update { CallState() }
        }
    }

    /** "Call again" after busy / no answer. */
    fun callAgain() {
        val s = _state.value
        if (s.phase != Phase.ENDED) return
        val peers = s.participants.map { Peer(it.id, it.name) }
        val video = s.video
        dismissEnded()
        startCall(peers, video)
    }

    fun toggleMic() {
        val on = !_state.value.micOn
        engine.exec { engine.setMicEnabled(on) }
        update { it.copy(micOn = on) }
        broadcastState()
    }

    fun toggleSpeaker() {
        val r = router.toggle()
        update { it.copy(audioRoute = r, bluetoothAvailable = router.available().contains(AudioRoute.BLUETOOTH)) }
    }

    fun switchCamera() {
        engine.exec { engine.switchCamera { front -> scope.launch { update { it.copy(frontCamera = front) } } } }
    }

    /**
     * Camera button. In a 1:1 voice call where the other side has no video,
     * this asks them to switch to a video call (they can decline).
     */
    fun toggleCamera() {
        val s = _state.value
        if (!s.inCall || s.phase == Phase.INCOMING) return
        if (s.camOn) {
            setCamera(false)
            if (s.videoRequestPending) update { it.copy(videoRequestPending = false) }
            return
        }
        if (!hasPermission(Manifest.permission.CAMERA)) return
        val others = s.active
        val needsRequest = !s.video && others.size == 1 && !others[0].camOn && s.phase == Phase.ACTIVE
        setCamera(true)
        if (needsRequest) {
            signaling.send(others[0].id, msg("video-req", s.callId))
            update { it.copy(videoRequestPending = true, notice = Notice(R.string.video_request_sent)) }
        }
    }

    fun respondVideoRequest(accept: Boolean) {
        val s = _state.value
        val from = s.incomingVideoRequestFrom ?: return
        update { it.copy(incomingVideoRequestFrom = null) }
        if (accept && hasPermission(Manifest.permission.CAMERA)) {
            setCamera(true)
            signaling.send(from, msg("video-ok", s.callId))
        } else {
            signaling.send(from, msg("video-no", s.callId))
        }
    }

    private fun setCamera(on: Boolean) {
        val saver = dataSaver
        if (on) {
            engine.exec { engine.ensureLocalVideo() }
            sessions.values.forEach { it.setCamera(true) }
            engine.exec {
                engine.startCamera(saver)
                post { update { it } } // the local video track now exists
            }
            if (router.route == AudioRoute.EARPIECE) router.setRoute(AudioRoute.SPEAKER)
        } else {
            sessions.values.forEach { it.setCamera(false) }
            engine.exec { engine.stopCamera() }
        }
        router.setProximityEnabled(!on)
        update { it.copy(camOn = on, audioRoute = router.route) }
        broadcastState()
    }

    // =====================================================================
    // Signaling
    // =====================================================================

    private fun msg(type: String, callId: String) = JSONObject().put("type", type).put("callId", callId)

    private fun onSignal(m: JSONObject) {
        val type = m.optString("type")
        val from = m.optString("from")
        val fromName = m.optString("fromName")
        val callId = m.optString("callId")
        val s = _state.value
        try {
            if (type == "invite") return onInvite(m, from, fromName, callId)
            if (callId != s.callId || !s.inCall && s.phase != Phase.INCOMING) {
                // Late message for a call that is over: tell an inviter/peer we're gone.
                if (type == "accept" && callId in recentEndedCalls) signaling.send(from, msg("leave", callId))
                return
            }
            when (type) {
                "ringing" -> participants[from]?.takeIf { it.status == ParticipantStatus.INVITED }?.let {
                    participants[from] = it.copy(status = ParticipantStatus.RINGING); update { st -> st }
                }
                "accept" -> onAccepted(from, fromName)
                "decline", "busy" -> onRefused(from, if (type == "busy") EndReason.BUSY else EndReason.DECLINED)
                "cancel" -> if (s.phase == Phase.INCOMING) {
                    CallNotifications.showMissed(app, fromName, s.video)
                    finish(EndReason.MISSED, log = CallDirection.MISSED)
                } else removeParticipant(from, R.string.left)
                "roster" -> onRoster(m.optJSONArray("members"))
                "join" -> onJoin(from, fromName)
                "offer" -> onOffer(from, fromName, m.optString("sdp"))
                "answer" -> {
                    extendConnectTimer(from)
                    sessions[from]?.onRemoteDescription("answer", m.optString("sdp"))
                }
                "ice" -> m.optJSONObject("c")?.let { c ->
                    extendConnectTimer(from)
                    sessions[from]?.addRemoteCandidate(
                        IceCandidate(c.optString("mid"), c.optInt("idx"), c.optString("cand"))
                    )
                }
                "ice-restart" -> sessions[from]?.restartIce()
                "leave" -> removeParticipant(from, R.string.left)
                "state" -> participants[from]?.let {
                    participants[from] = it.copy(
                        micOn = m.optBoolean("mic", true),
                        camOn = m.optBoolean("cam", false),
                        videoPausedByNetwork = m.optBoolean("vp", false),
                    )
                    update { st -> st }
                }
                "video-req" -> if (!s.camOn) update { it.copy(incomingVideoRequestFrom = from) }
                "video-ok" -> update { it.copy(videoRequestPending = false) }
                "video-no" -> {
                    if (s.videoRequestPending) setCamera(false)
                    update { it.copy(videoRequestPending = false, notice = Notice(R.string.video_request_declined)) }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "onSignal $type failed", e)
        }
    }

    private fun onInvite(m: JSONObject, from: String, fromName: String, callId: String) {
        val s = _state.value
        val age = m.optLong("_serverNow") - m.optLong("ts")
        if (age > STALE_INVITE_MS || callId in recentEndedCalls) return
        if (s.callId == callId) return // duplicate
        if (s.inCall || s.phase == Phase.INCOMING) {
            // Both called each other at the same moment: merge into one call.
            val glare = s.phase == Phase.OUTGOING && s.participants.size == 1 && s.participants[0].id == from
            if (glare) {
                if (myId < from) {
                    signaling.send(from, msg("cancel", s.callId))
                    silentlyDrop()
                } else return // they will accept ours
            } else {
                signaling.send(from, msg("busy", callId))
                CallNotifications.showMissed(app, fromName, m.optBoolean("video"))
                callLog.add(
                    CallLogEntry(callId, listOf(Peer(from, fromName)), m.optBoolean("video"), CallDirection.MISSED, System.currentTimeMillis(), 0)
                )
                return
            }
            if (_state.value.inCall) return
            acceptGlare(m, from, fromName, callId)
            return
        }
        if (_state.value.phase == Phase.ENDED) dismissEnded()
        resetInternals()
        participants[from] = Participant(from, fromName, ParticipantStatus.RINGING)
        logPeers[from] = fromName
        m.optJSONArray("members")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                if (id != from && id != myId) participants[id] = Participant(id, o.optString("name"), ParticipantStatus.CONNECTED)
            }
        }
        m.optJSONArray("others")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                if (id != myId && id !in participants) participants[id] = Participant(id, o.optString("name"), ParticipantStatus.INVITED)
            }
        }
        update {
            CallState(
                phase = Phase.INCOMING, callId = callId, video = m.optBoolean("video"), outgoing = false,
                inviterId = from, inviterName = fromName,
            )
        }
        signaling.send(from, msg("ringing", callId))
        ringer.startIncoming()
        CallNotifications.showIncoming(app, _state.value)
        startTimer("incoming", RING_TIMEOUT_MS) {
            if (_state.value.phase == Phase.INCOMING) {
                CallNotifications.showMissed(app, fromName, _state.value.video)
                finish(EndReason.MISSED, log = CallDirection.MISSED)
            }
        }
    }

    private fun acceptGlare(m: JSONObject, from: String, fromName: String, callId: String) {
        resetInternals()
        participants[from] = Participant(from, fromName, ParticipantStatus.RINGING)
        logPeers[from] = fromName
        update { CallState(phase = Phase.INCOMING, callId = callId, video = m.optBoolean("video"), inviterId = from, inviterName = fromName) }
        accept()
    }

    /** Drops our outgoing call without logging it (used when merging simultaneous calls). */
    private fun silentlyDrop() {
        ringer.stopAll()
        timers.values.forEach { it.cancel() }; timers.clear()
        releaseMedia()
        participants.clear()
        _state.value = CallState()
    }

    private fun onAccepted(from: String, fromName: String) {
        val s = _state.value
        val p = participants[from] ?: return
        if (p.status != ParticipantStatus.INVITED && p.status != ParticipantStatus.RINGING) return
        cancelTimer("ring:$from")
        participants[from] = p.copy(status = ParticipantStatus.CONNECTING, name = fromName.ifEmpty { p.name })
        // Tell the newcomer who else is already in the call; they will connect to them.
        val roster = JSONArray()
        participants.values.filter {
            it.id != from && it.status in setOf(ParticipantStatus.CONNECTED, ParticipantStatus.CONNECTING, ParticipantStatus.RECONNECTING)
        }.forEach { roster.put(JSONObject().put("id", it.id).put("name", it.name)) }
        if (roster.length() > 0) signaling.send(from, msg("roster", s.callId).put("members", roster))
        if (s.phase == Phase.OUTGOING) {
            ringer.stopAll()
            update { it.copy(phase = Phase.CONNECTING) }
        }
        createSession(from, offerer = true)
    }

    private fun onRefused(from: String, reason: EndReason) {
        val s = _state.value
        val p = participants[from] ?: return
        cancelTimer("ring:$from")
        if (s.phase == Phase.OUTGOING && participants.values.count { it.status != ParticipantStatus.LEFT } <= 1) {
            finish(reason, log = CallDirection.OUTGOING, keepScreen = true)
            return
        }
        participants[from] = p.copy(status = ParticipantStatus.LEFT)
        update { it.copy(notice = Notice(if (reason == EndReason.BUSY) R.string.state_busy else R.string.state_declined, p.name)) }
        checkEmpty()
    }

    private fun onRingTimeout(id: String) {
        val s = _state.value
        val p = participants[id] ?: return
        if (p.status != ParticipantStatus.INVITED && p.status != ParticipantStatus.RINGING) return
        signaling.send(id, msg("cancel", s.callId))
        if (s.phase == Phase.OUTGOING && participants.values.count { it.status != ParticipantStatus.LEFT } <= 1) {
            finish(
                if (p.status == ParticipantStatus.RINGING) EndReason.NO_ANSWER else EndReason.UNAVAILABLE,
                log = CallDirection.OUTGOING, keepScreen = true,
            )
            return
        }
        participants[id] = p.copy(status = ParticipantStatus.LEFT)
        update { it }
        checkEmpty()
    }

    private fun onRoster(members: JSONArray?) {
        val s = _state.value
        members ?: return
        for (i in 0 until members.length()) {
            val o = members.getJSONObject(i)
            val id = o.optString("id")
            if (id == myId || participants[id]?.status?.let { it != ParticipantStatus.LEFT } == true) continue
            participants[id] = Participant(id, o.optString("name"), ParticipantStatus.CONNECTING)
            logPeers[id] = o.optString("name")
            signaling.send(id, msg("join", s.callId))
            startTimer("connect:$id", CONNECT_TIMEOUT_MS) { onConnectTimeout(id) }
        }
        update { it }
    }

    private fun onJoin(from: String, fromName: String) {
        if (sessions.containsKey(from)) return
        if (_state.value.active.size + 1 >= MAX_GROUP_SIZE + 1) return
        val existing = participants[from]
        participants[from] = (existing ?: Participant(from, fromName, ParticipantStatus.CONNECTING))
            .copy(status = ParticipantStatus.CONNECTING)
        logPeers[from] = fromName
        update { it }
        createSession(from, offerer = true)
    }

    private fun onOffer(from: String, fromName: String, sdp: String) {
        val s = _state.value
        if (s.phase != Phase.CONNECTING && s.phase != Phase.ACTIVE) return
        extendConnectTimer(from)
        var session = sessions[from]
        if (session == null) {
            if (participants[from] == null || participants[from]?.status == ParticipantStatus.LEFT) {
                participants[from] = Participant(from, fromName, ParticipantStatus.CONNECTING)
                logPeers[from] = fromName
            }
            session = createSession(from, offerer = false) ?: return
        }
        session.onRemoteDescription("offer", sdp)
    }

    // =====================================================================
    // WebRTC sessions
    // =====================================================================

    private fun createSession(remoteId: String, offerer: Boolean): PeerSession? {
        sessions.remove(remoteId)?.close()
        val camOn = _state.value.camOn
        val session = try {
            PeerSession(remoteId, offerer, engine, engine.rtcConfig(signaling.iceServers.value), dataSaver, sessionListener)
        } catch (e: Exception) {
            Log.e(TAG, "createSession", e); return null
        }
        sessions[remoteId] = session
        if (offerer) session.startAsOfferer(camOn) else session.prepareAnswerer(camOn)
        startTimer("connect:$remoteId", CONNECT_TIMEOUT_MS) { onConnectTimeout(remoteId) }
        ensureStatsLoop()
        return session
    }

    private val sessionListener = object : PeerSession.Listener {
        override fun onLocalDescription(peer: PeerSession, type: String, sdp: String) = post {
            if (sessions[peer.remoteId] !== peer) return@post
            extendConnectTimer(peer.remoteId)
            signaling.send(peer.remoteId, msg(type, _state.value.callId).put("sdp", sdp))
        }

        override fun onLocalCandidate(peer: PeerSession, candidate: IceCandidate) = post {
            if (sessions[peer.remoteId] === peer) signaling.send(
                peer.remoteId,
                msg("ice", _state.value.callId).put(
                    "c", JSONObject().put("mid", candidate.sdpMid).put("idx", candidate.sdpMLineIndex).put("cand", candidate.sdp)
                ),
            )
        }

        override fun onRestartRequest(peer: PeerSession) = post {
            if (sessions[peer.remoteId] === peer) signaling.send(peer.remoteId, msg("ice-restart", _state.value.callId))
        }

        override fun onConnectionState(peer: PeerSession, state: PeerConnection.PeerConnectionState) = post {
            if (sessions[peer.remoteId] === peer) onPeerState(peer, state)
        }

        override fun onRemoteVideoTrack(peer: PeerSession, track: VideoTrack) = post {
            participants[peer.remoteId]?.let { participants[peer.remoteId] = it.copy(videoTrack = track); update { s -> s } }
        }

        override fun onStats(peer: PeerSession, sample: LinkSample, inbound: PeerSession.InboundSample) = post {
            if (sessions[peer.remoteId] === peer) onPeerStats(peer, sample, inbound)
        }
    }

    private fun post(block: () -> Unit) {
        scope.launch { block() }
    }

    private fun onPeerState(peer: PeerSession, st: PeerConnection.PeerConnectionState) {
        val id = peer.remoteId
        val p = participants[id] ?: return
        Log.i(TAG, "peer $id: $st (${p.status})")
        when (st) {
            PeerConnection.PeerConnectionState.CONNECTING -> if (p.status == ParticipantStatus.CONNECTING) extendConnectTimer(id)
            PeerConnection.PeerConnectionState.CONNECTED -> {
                cancelTimer("connect:$id"); cancelTimer("reconnect:$id"); cancelTimer("restart:$id")
                val wasConnecting = p.status == ParticipantStatus.CONNECTING
                participants[id] = p.copy(status = ParticipantStatus.CONNECTED)
                if (!everConnected) {
                    everConnected = true
                    ringer.stopAll()
                    update { it.copy(phase = Phase.ACTIVE, connectedAtMs = System.currentTimeMillis()) }
                    CallService.refresh(app)
                } else {
                    update { it.copy(phase = Phase.ACTIVE) }
                    if (wasConnecting && _state.value.active.size > 1) {
                        ringer.playJoined(); notice(R.string.joined, p.name)
                    }
                }
                broadcastState()
            }
            PeerConnection.PeerConnectionState.DISCONNECTED, PeerConnection.PeerConnectionState.FAILED -> {
                if (p.status == ParticipantStatus.CONNECTED) participants[id] = p.copy(status = ParticipantStatus.RECONNECTING)
                update { it }
                val delayMs = if (st == PeerConnection.PeerConnectionState.FAILED) 0L else 2500L
                startTimer("restart:$id", delayMs) {
                    val cur = sessions[id]
                    if (cur != null && cur.connectionState != PeerConnection.PeerConnectionState.CONNECTED) {
                        cur.restartIce()
                        // Keep retrying while the network is down.
                        startTimer("restart:$id", 8000) { sessions[id]?.takeIf { it.connectionState != PeerConnection.PeerConnectionState.CONNECTED }?.restartIce(force = true) }
                    }
                }
                if (timers["reconnect:$id"]?.isActive != true) armReconnectGiveUp(id)
            }
            else -> {}
        }
    }

    /** Drops a peer that stays unreachable, but never while its media is still arriving. */
    private fun armReconnectGiveUp(id: String) {
        startTimer("reconnect:$id", RECONNECT_GIVE_UP_MS) {
            val session = sessions[id]
            val mediaRecently = session != null &&
                System.currentTimeMillis() - session.lastMediaAtMs < MEDIA_ALIVE_MS
            if (mediaRecently && session.connectionState != PeerConnection.PeerConnectionState.CLOSED) {
                Log.i(TAG, "peer $id still sending media; keep waiting")
                armReconnectGiveUp(id)
            } else {
                Log.w(TAG, "giving up on $id")
                signaling.send(id, msg("leave", _state.value.callId))
                removeParticipant(id, R.string.left)
            }
        }
    }

    /**
     * Signaling and ICE progress on a slow link can take a while; as long as something is
     * still moving, give the connection a fresh window instead of failing a live attempt.
     */
    private fun extendConnectTimer(id: String) {
        if (timers["connect:$id"]?.isActive == true) {
            startTimer("connect:$id", CONNECT_TIMEOUT_MS) { onConnectTimeout(id) }
        }
    }

    private fun onConnectTimeout(id: String) {
        val p = participants[id] ?: return
        if (p.status == ParticipantStatus.CONNECTED) return
        // The UI-side status can lag behind the transport; trust the live session state.
        val session = sessions[id]
        if (session != null && (session.connectionState == PeerConnection.PeerConnectionState.CONNECTED ||
                System.currentTimeMillis() - session.lastMediaAtMs < MEDIA_ALIVE_MS)) {
            startTimer("connect:$id", CONNECT_TIMEOUT_MS) { onConnectTimeout(id) }
            return
        }
        Log.w(TAG, "connect timeout with $id")
        signaling.send(id, msg("leave", _state.value.callId))
        if (!everConnected && participants.values.count { it.status != ParticipantStatus.LEFT } <= 1) {
            finish(EndReason.FAILED, log = if (_state.value.outgoing) CallDirection.OUTGOING else CallDirection.INCOMING)
            return
        }
        removeParticipant(id, null)
    }

    private fun removeParticipant(id: String, noticeRes: Int?) {
        val p = participants[id] ?: return
        if (p.status == ParticipantStatus.LEFT) return
        sessions.remove(id)?.close()
        listOf("ring:", "connect:", "reconnect:", "restart:").forEach { cancelTimer(it + id) }
        participants[id] = p.copy(status = ParticipantStatus.LEFT, videoTrack = null)
        val remaining = participants.values.count { it.status != ParticipantStatus.LEFT }
        if (remaining > 0 && noticeRes != null) update { it.copy(notice = Notice(noticeRes, p.name)) } else update { it }
        checkEmpty()
    }

    private fun checkEmpty() {
        val s = _state.value
        if (!s.inCall) return
        if (participants.values.none { it.status != ParticipantStatus.LEFT }) {
            finish(
                if (everConnected) EndReason.ENDED else EndReason.NO_ANSWER,
                log = if (s.outgoing) CallDirection.OUTGOING else CallDirection.INCOMING,
                keepScreen = !everConnected && s.outgoing,
            )
        }
    }

    // ---- adaptive quality ------------------------------------------------

    private fun ensureStatsLoop() {
        if (statsJob?.isActive == true) return
        statsJob = scope.launch {
            while (isActive) {
                delay(2000)
                sessions.values.forEach { it.collectStats() }
            }
        }
        heartbeatJob = scope.launch {
            // Re-send our media state now and then: signaling messages can be lost on bad links.
            while (isActive) {
                delay(10_000)
                if (_state.value.phase == Phase.ACTIVE) broadcastState()
            }
        }
    }

    private fun onPeerStats(peer: PeerSession, sample: LinkSample, inbound: PeerSession.InboundSample) {
        val s = _state.value
        val changed = peer.quality.update(sample, System.currentTimeMillis(), sessions.size)
        if (changed != null) {
            peer.applyLevel(changed)
            val best = sessions.values.minOf { it.quality.level.ordinal }
            val saver = dataSaver
            engine.exec { engine.adaptCapture(VideoLevel.entries[best], saver) }
            val pausedNow = s.camOn && sessions.values.all { it.quality.level == VideoLevel.OFF }
            if (pausedNow != s.localVideoPausedByNetwork) {
                update { it.copy(localVideoPausedByNetwork = pausedNow) }
                broadcastState()
            }
        }
        val p = participants[peer.remoteId] ?: return
        val remotePoor = (inbound.lossFraction ?: 0.0) > 0.1 ||
            (p.camOn && !p.videoPausedByNetwork && inbound.videoFps != null && inbound.videoFps < 4)
        if (p.poorConnection != remotePoor) participants[peer.remoteId] = p.copy(poorConnection = remotePoor)
        val poor = peer.quality.poorConnection || participants.values.any { it.poorConnection && it.status == ParticipantStatus.CONNECTED }
        if (poor != _state.value.poorConnection || p.poorConnection != remotePoor) update { it.copy(poorConnection = poor) }
    }

    private fun broadcastState() {
        val s = _state.value
        val m = msg("state", s.callId).put("mic", s.micOn).put("cam", s.camOn).put("vp", s.localVideoPausedByNetwork)
        participants.values.filter { it.status == ParticipantStatus.CONNECTED || it.status == ParticipantStatus.CONNECTING }
            .forEach { signaling.send(it.id, JSONObject(m.toString())) }
    }

    // =====================================================================
    // Lifecycle
    // =====================================================================

    private fun prepareMedia(camOn: Boolean) {
        val hasCamera = hasPermission(Manifest.permission.CAMERA)
        val saver = dataSaver
        engine.exec {
            engine.ensureLocalAudio()
            engine.setMicEnabled(true)
            if (hasCamera) engine.ensureLocalVideo()
            if (camOn) engine.startCamera(saver)
            post { update { it.copy(frontCamera = engine.isFrontCamera) } }
        }
        val route = router.start(video = camOn)
        router.setProximityEnabled(!camOn)
        update { it.copy(audioRoute = route, micOn = true, bluetoothAvailable = router.available().contains(AudioRoute.BLUETOOTH)) }
    }

    private fun finish(reason: EndReason, log: CallDirection, keepScreen: Boolean = false) {
        val s = _state.value
        if (s.phase == Phase.ENDED || s.phase == Phase.IDLE) return
        Log.i(TAG, "call ${s.callId} ended: $reason")
        ringer.stopAll()
        if (reason == EndReason.ENDED || reason == EndReason.FAILED) ringer.playEnded()
        if (reason == EndReason.BUSY) ringer.playBusy()
        CallNotifications.cancelIncoming(app)
        timers.values.forEach { it.cancel() }; timers.clear()
        statsJob?.cancel(); heartbeatJob?.cancel()
        sessions.values.forEach { it.close() }
        sessions.clear()
        releaseMedia()
        CallService.stop(app)
        val duration = if (s.connectedAtMs > 0) (System.currentTimeMillis() - s.connectedAtMs) / 1000 else 0
        callLog.add(
            CallLogEntry(
                id = s.callId,
                peers = logPeers.map { Peer(it.key, it.value) }.ifEmpty { listOf(Peer(s.inviterId, s.inviterName)) },
                video = s.video,
                direction = log,
                startedAt = if (startedAtMs > 0) startedAtMs else System.currentTimeMillis(),
                durationSec = duration,
            )
        )
        recentEndedCalls.addLast(s.callId)
        while (recentEndedCalls.size > 20) recentEndedCalls.removeFirst()
        // Show the original call partners on the end screen (for "call again").
        val shown = participants.values.map { it.copy(videoTrack = null) }
        participants.clear()
        shown.forEach { participants[it.id] = it }
        update {
            it.copy(
                phase = Phase.ENDED, endReason = reason, camOn = false, incomingVideoRequestFrom = null,
                videoRequestPending = false, localVideoPausedByNetwork = false, poorConnection = false,
            )
        }
        startTimer("dismiss", if (keepScreen) 30_000 else 1_800) { dismissEnded() }
    }

    private fun releaseMedia() {
        engine.exec { engine.releaseMedia() }
        try { router.stop() } catch (e: Exception) { Log.w(TAG, "router.stop", e) }
    }

    private fun resetInternals() {
        timers.values.forEach { it.cancel() }; timers.clear()
        sessions.values.forEach { it.close() }; sessions.clear()
        participants.clear()
        logPeers = linkedMapOf()
        everConnected = false
        startedAtMs = 0
    }

    private fun startTimer(key: String, ms: Long, action: () -> Unit) {
        timers.remove(key)?.cancel()
        timers[key] = scope.launch {
            delay(ms)
            timers.remove(key)
            action()
        }
    }

    private fun cancelTimer(key: String) {
        timers.remove(key)?.cancel()
    }
}
