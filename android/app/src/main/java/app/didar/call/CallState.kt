package app.didar.call

import org.webrtc.VideoTrack

enum class Phase { IDLE, INCOMING, OUTGOING, CONNECTING, ACTIVE, ENDED }

enum class EndReason { ENDED, BUSY, DECLINED, NO_ANSWER, UNAVAILABLE, FAILED, MISSED }

enum class ParticipantStatus { INVITED, RINGING, CONNECTING, CONNECTED, RECONNECTING, LEFT }

data class Participant(
    val id: String,
    val name: String,
    val status: ParticipantStatus,
    val micOn: Boolean = true,
    val camOn: Boolean = false,
    /** The remote stopped sending video because *their* uplink is too weak. */
    val videoPausedByNetwork: Boolean = false,
    val poorConnection: Boolean = false,
    val videoTrack: VideoTrack? = null,
)

/** A short message shown on the call screen (string resource + optional argument). */
data class Notice(val resId: Int, val arg: String? = null, val id: Long = System.nanoTime())

data class CallState(
    val phase: Phase = Phase.IDLE,
    val callId: String = "",
    /** The call was started as a video call. */
    val video: Boolean = false,
    val outgoing: Boolean = false,
    val inviterId: String = "",
    val inviterName: String = "",
    /** Everyone in the call except us (the incoming screen lists invite members). */
    val participants: List<Participant> = emptyList(),
    val micOn: Boolean = true,
    val camOn: Boolean = false,
    val frontCamera: Boolean = true,
    val audioRoute: AudioRoute = AudioRoute.EARPIECE,
    val bluetoothAvailable: Boolean = false,
    val connectedAtMs: Long = 0,
    val endReason: EndReason? = null,
    /** Our own video is paused because our uplink is too weak. */
    val localVideoPausedByNetwork: Boolean = false,
    val poorConnection: Boolean = false,
    val incomingVideoRequestFrom: String? = null,
    val videoRequestPending: Boolean = false,
    val notice: Notice? = null,
) {
    val isGroup: Boolean get() = participants.count { it.status != ParticipantStatus.LEFT } > 1 || groupInvite
    val groupInvite: Boolean get() = participants.size > 1
    val active: List<Participant> get() = participants.filter { it.status != ParticipantStatus.LEFT }
    val inCall: Boolean get() = phase != Phase.IDLE && phase != Phase.ENDED
    val title: String
        get() = active.ifEmpty { participants }.joinToString("، ") { it.name }.ifEmpty { inviterName }
}

const val MAX_GROUP_SIZE = 4 // including us: mesh calls must stay small on weak links
