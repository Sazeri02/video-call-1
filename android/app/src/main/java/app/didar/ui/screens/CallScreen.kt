package app.didar.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.SignalCellularAlt1Bar
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.didar.R
import app.didar.call.AudioRoute
import app.didar.call.CallManager
import app.didar.call.CallState
import app.didar.call.EndReason
import app.didar.call.MAX_GROUP_SIZE
import app.didar.call.Participant
import app.didar.call.ParticipantStatus
import app.didar.call.Phase
import app.didar.data.Peer
import app.didar.net.OnlineUser
import app.didar.ui.Persian
import app.didar.ui.components.Avatar
import app.didar.ui.components.VideoView
import app.didar.ui.theme.Accent
import app.didar.ui.theme.CallBg
import app.didar.ui.theme.Danger
import kotlinx.coroutines.delay
import org.webrtc.VideoTrack
import kotlin.math.roundToInt

class CallActions(
    val accept: () -> Unit,
    val decline: () -> Unit,
    val hangup: () -> Unit,
    val toggleMic: () -> Unit,
    val toggleCamera: () -> Unit,
    val switchCamera: () -> Unit,
    val toggleSpeaker: () -> Unit,
    val addParticipant: (Peer) -> Unit,
    val respondVideo: (Boolean) -> Unit,
    val callAgain: () -> Unit,
    val close: () -> Unit,
    val loadUsers: suspend () -> List<OnlineUser>?,
)

private fun Participant.hasVideo() = camOn && !videoPausedByNetwork && videoTrack != null && status == ParticipantStatus.CONNECTED

@Composable
fun CallScreen(state: CallState, inPip: Boolean, actions: CallActions) {
    val localTrack: VideoTrack? = if (state.camOn) CallManager.engine.videoTrack else null
    val others = state.active
    val group = others.size > 1
    val single = others.firstOrNull() ?: state.participants.firstOrNull()

    if (inPip) {
        PipContent(state, single, localTrack)
        return
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var swapped by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val anyVideo = localTrack != null || others.any { it.hasVideo() }
    val lastTouch = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lastTouch.longValue, anyVideo, state.phase) {
        if (anyVideo && state.phase == Phase.ACTIVE) {
            delay(5000)
            controlsVisible = false
        } else controlsVisible = true
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF123A33), CallBg)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                controlsVisible = !controlsVisible
                lastTouch.longValue = System.currentTimeMillis()
            },
    ) {
        // ---- main stage ------------------------------------------------------
        when {
            state.phase == Phase.INCOMING ->
                state.participants.firstOrNull { it.id == state.inviterId }?.let { BigAvatar(it, state) }
            group && state.phase != Phase.ENDED -> GroupGrid(others, localTrack, state)
            else -> {
                val remoteVideo = single?.takeIf { it.hasVideo() }?.videoTrack
                val bigIsLocal = (swapped && remoteVideo != null && localTrack != null) || (remoteVideo == null && localTrack != null && state.phase != Phase.ACTIVE)
                val bigTrack = if (bigIsLocal) localTrack else remoteVideo
                if (bigTrack != null) {
                    VideoView(bigTrack, Modifier.fillMaxSize(), mirror = bigIsLocal && state.frontCamera)
                } else if (single != null) {
                    BigAvatar(single, state)
                }
                // Small draggable self view (tap to swap), like the big messengers.
                val smallTrack = when {
                    bigTrack == null -> localTrack
                    bigIsLocal -> remoteVideo
                    else -> localTrack
                }
                if (smallTrack != null && state.phase != Phase.ENDED) {
                    DraggablePreview(
                        track = smallTrack,
                        mirror = smallTrack === localTrack && state.frontCamera,
                        controlsVisible = controlsVisible,
                        onTap = { if (remoteVideo != null && localTrack != null) swapped = !swapped },
                    )
                }
            }
        }

        // ---- top: names, status ---------------------------------------------
        AnimatedVisibility(
            visible = controlsVisible || !anyVideo || state.phase != Phase.ACTIVE,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopInfo(state, single, group, onAdd = { showAdd = true })
        }

        // ---- banners --------------------------------------------------------
        Column(
            Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!group && single != null && single.camOn && single.videoPausedByNetwork && state.phase == Phase.ACTIVE) {
                Banner(stringResource(R.string.video_paused_bandwidth))
            }
            if (state.localVideoPausedByNetwork) Banner(stringResource(R.string.your_video_paused))
        }

        // ---- bottom controls ------------------------------------------------
        Box(Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(bottom = 24.dp)) {
            when (state.phase) {
                Phase.INCOMING -> IncomingControls(state, actions)
                Phase.ENDED -> EndedControls(state, actions)
                else -> AnimatedVisibility(controlsVisible || !anyVideo, enter = fadeIn(), exit = fadeOut()) {
                    InCallControls(state, actions)
                }
            }
        }

        NoticeToast(state, Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp))
    }

    state.incomingVideoRequestFrom?.let { fromId ->
        val name = state.participants.firstOrNull { it.id == fromId }?.name.orEmpty()
        AlertDialog(
            onDismissRequest = { actions.respondVideo(false) },
            title = { Text(stringResource(R.string.switch_to_video_q)) },
            text = { Text(stringResource(R.string.switch_to_video_ask, name)) },
            confirmButton = { TextButton(onClick = { actions.respondVideo(true) }) { Text(stringResource(R.string.switch_action)) } },
            dismissButton = { TextButton(onClick = { actions.respondVideo(false) }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showAdd) AddParticipantDialog(state, actions, onDismiss = { showAdd = false })
}

@Composable
private fun statusText(state: CallState, single: Participant?): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.phase) {
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    return when (state.phase) {
        Phase.INCOMING -> stringResource(
            when {
                state.groupInvite && state.video -> R.string.incoming_group_video
                state.groupInvite -> R.string.incoming_group_voice
                state.video -> R.string.incoming_video
                else -> R.string.incoming_voice
            }
        )
        Phase.OUTGOING -> stringResource(
            if (state.participants.any { it.status == ParticipantStatus.RINGING }) R.string.state_ringing else R.string.state_calling
        )
        Phase.CONNECTING -> stringResource(R.string.state_connecting)
        Phase.ACTIVE -> when {
            single?.status == ParticipantStatus.RECONNECTING && state.active.size == 1 -> stringResource(R.string.state_reconnecting)
            else -> Persian.duration(((now - state.connectedAtMs) / 1000).coerceAtLeast(0))
        }
        Phase.ENDED -> stringResource(
            when (state.endReason) {
                EndReason.BUSY -> R.string.state_busy
                EndReason.DECLINED -> R.string.state_declined
                EndReason.NO_ANSWER -> R.string.state_no_answer
                EndReason.UNAVAILABLE -> R.string.state_unavailable
                EndReason.FAILED -> R.string.state_failed
                else -> R.string.state_ended
            }
        )
        Phase.IDLE -> ""
    }
}

@Composable
private fun TopInfo(state: CallState, single: Participant?, group: Boolean, onAdd: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            .systemBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(40.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.end_to_end), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            if (state.phase == Phase.ACTIVE && state.active.size + 1 < MAX_GROUP_SIZE) {
                RoundIcon(Icons.Filled.PersonAdd, stringResource(R.string.add_participant), Color.White.copy(alpha = 0.15f), onAdd, 40.dp)
            } else Spacer(Modifier.size(40.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (state.phase == Phase.INCOMING) state.inviterName else state.title,
            color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        if (state.phase == Phase.INCOMING && state.groupInvite) {
            val others = state.participants.filter { it.id != state.inviterId }
            Text(
                others.joinToString("، ") { it.name }, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(statusText(state, single), color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
        if (group && state.phase == Phase.ACTIVE) {
            Text(
                stringResource(R.string.participants_count, Persian.digits(state.active.size + 1)),
                color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp,
            )
        }
        if (state.poorConnection && state.phase == Phase.ACTIVE) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFB45309).copy(alpha = 0.85f)).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.SignalCellularAlt1Bar, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.poor_connection), color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun BigAvatar(p: Participant, state: CallState) {
    val pulsing = state.phase == Phase.OUTGOING || state.phase == Phase.INCOMING || state.phase == Phase.CONNECTING
    val t = rememberInfiniteTransition(label = "pulse")
    val scale by t.animateFloat(1f, if (pulsing) 1.12f else 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(170.dp).scale(scale).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)))
            Avatar(p.name, p.id, 132.dp)
            if (!p.micOn && state.phase == Phase.ACTIVE) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.MicOff, stringResource(R.string.muted_badge), tint = Color.White, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
private fun GroupGrid(others: List<Participant>, localTrack: VideoTrack?, state: CallState) {
    val tiles: List<Participant?> = others + listOf(null) // null = me
    val rows = tiles.chunked(2)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(top = 120.dp, bottom = 120.dp, start = 6.dp, end = 6.dp)) {
        rows.forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                row.forEach { p ->
                    Box(
                        Modifier.weight(1f).fillMaxSize().padding(3.dp).clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.06f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (p == null) {
                            if (localTrack != null) VideoView(localTrack, Modifier.fillMaxSize(), mirror = state.frontCamera)
                            else Avatar(stringResource(R.string.you), CallManager.myId, 72.dp)
                            TileLabel(stringResource(R.string.you), !state.micOn, false)
                        } else {
                            val track = p.videoTrack.takeIf { p.hasVideo() }
                            if (track != null) VideoView(track, Modifier.fillMaxSize()) else Avatar(p.name, p.id, 72.dp)
                            TileLabel(
                                p.name + when (p.status) {
                                    ParticipantStatus.CONNECTING, ParticipantStatus.INVITED -> " · " + stringResource(R.string.state_calling)
                                    ParticipantStatus.RINGING -> " · " + stringResource(R.string.state_ringing)
                                    ParticipantStatus.RECONNECTING -> " · " + stringResource(R.string.state_reconnecting)
                                    else -> ""
                                },
                                !p.micOn, p.poorConnection,
                            )
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.TileLabel(name: String, muted: Boolean, poor: Boolean) {
    Row(
        Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (muted) {
            Icon(Icons.Filled.MicOff, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
        }
        if (poor) {
            Icon(Icons.Filled.SignalCellularAlt1Bar, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
        }
        Text(name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DraggablePreview(track: VideoTrack, mirror: Boolean, controlsVisible: Boolean, onTap: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val density = LocalDensity.current
        val w = 110.dp
        val h = 160.dp
        val maxX = with(density) { (maxWidth - w - 24.dp).toPx() }
        val maxY = with(density) { (maxHeight - h - 24.dp).toPx() }
        val bottomInset = with(density) { (if (controlsVisible) 130.dp else 24.dp).toPx() }
        var pos by remember { mutableStateOf(androidx.compose.ui.geometry.Offset(0f, -1f)) }
        if (pos.y < 0) pos = androidx.compose.ui.geometry.Offset(0f, maxY - bottomInset + with(density) { 24.dp.toPx() })
        val y = pos.y.coerceIn(with(density) { 90.dp.toPx() }, (maxY - bottomInset + with(density) { 24.dp.toPx() }).coerceAtLeast(0f))
        Box(
            Modifier
                .offset { IntOffset(pos.x.roundToInt() + with(density) { 12.dp.roundToPx() }, y.roundToInt()) }
                .size(w, h)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragEnd = {
                            // Snap to the nearest side.
                            pos = pos.copy(x = if (pos.x < maxX / 2) 0f else maxX)
                        },
                    ) { change, drag ->
                        change.consume()
                        pos = androidx.compose.ui.geometry.Offset(
                            (pos.x + drag.x).coerceIn(0f, maxX),
                            (y + drag.y).coerceIn(0f, maxY),
                        )
                    }
                }
                .clickable(onClick = onTap),
        ) {
            VideoView(track, Modifier.fillMaxSize(), mirror = mirror, overlay = true)
        }
    }
}

@Composable
private fun Banner(text: String) {
    Text(
        text,
        color = Color.White,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun NoticeToast(state: CallState, modifier: Modifier) {
    var visible by remember { mutableStateOf<String?>(null) }
    val notice = state.notice
    val text = notice?.let { if (it.arg != null) stringResource(it.resId, it.arg) else stringResource(it.resId) }
    LaunchedEffect(notice?.id) {
        if (text != null) {
            visible = text
            delay(3000)
            visible = null
        }
    }
    AnimatedVisibility(visible != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Banner(visible.orEmpty())
    }
}

@Composable
private fun InCallControls(state: CallState, a: CallActions) {
    Row(
        Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(36.dp)).background(Color(0xFF1F2C2A).copy(alpha = 0.92f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.camOn) {
            RoundIcon(Icons.Filled.Cameraswitch, stringResource(R.string.flip_camera), Color.White.copy(alpha = 0.12f), a.switchCamera)
        } else {
            val (icon, label) = when (state.audioRoute) {
                AudioRoute.SPEAKER -> Icons.AutoMirrored.Filled.VolumeUp to R.string.speaker
                AudioRoute.BLUETOOTH -> Icons.Filled.Bluetooth to R.string.bluetooth
                AudioRoute.WIRED -> Icons.Filled.Headset to R.string.earpiece
                AudioRoute.EARPIECE -> Icons.Filled.PhoneInTalk to R.string.earpiece
            }
            RoundIcon(
                icon, stringResource(label),
                if (state.audioRoute == AudioRoute.SPEAKER || state.audioRoute == AudioRoute.BLUETOOTH) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f),
                a.toggleSpeaker,
                tint = if (state.audioRoute == AudioRoute.SPEAKER || state.audioRoute == AudioRoute.BLUETOOTH) Color.Black else Color.White,
            )
        }
        RoundIcon(
            if (state.camOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
            stringResource(if (state.camOn) R.string.camera_off else R.string.camera_on),
            if (state.camOn) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.12f),
            a.toggleCamera,
            modifier = Modifier.alpha(if (state.videoRequestPending) 0.6f else 1f),
        )
        RoundIcon(
            if (state.micOn) Icons.Filled.Mic else Icons.Filled.MicOff,
            stringResource(if (state.micOn) R.string.mute else R.string.unmute),
            if (state.micOn) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.9f),
            a.toggleMic,
            tint = if (state.micOn) Color.White else Color.Black,
        )
        if (state.camOn) {
            RoundIcon(
                Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.speaker),
                if (state.audioRoute == AudioRoute.SPEAKER) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f),
                a.toggleSpeaker, tint = if (state.audioRoute == AudioRoute.SPEAKER) Color.Black else Color.White,
            )
        }
        RoundIcon(Icons.Filled.CallEnd, stringResource(R.string.end_call), Danger, a.hangup)
    }
}

@Composable
private fun IncomingControls(state: CallState, a: CallActions) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            LabeledButton(Icons.Filled.CallEnd, stringResource(R.string.decline), Danger, a.decline)
            val t = rememberInfiniteTransition(label = "accept")
            val bounce by t.animateFloat(0f, -10f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "b")
            LabeledButton(
                if (state.video) Icons.Filled.Videocam else Icons.Filled.Call, stringResource(R.string.accept), Accent, a.accept,
                Modifier.offset { IntOffset(0, bounce.roundToInt()) },
            )
        }
    }
}

@Composable
private fun EndedControls(state: CallState, a: CallActions) {
    val retry = state.outgoing && state.endReason in setOf(EndReason.BUSY, EndReason.NO_ANSWER, EndReason.UNAVAILABLE, EndReason.DECLINED, EndReason.FAILED)
    if (!retry) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        LabeledButton(Icons.Filled.Close, stringResource(R.string.close), Color.White.copy(alpha = 0.2f), a.close)
        LabeledButton(if (state.video) Icons.Filled.Videocam else Icons.Filled.Call, stringResource(R.string.call_again), Accent, a.callAgain)
    }
}

@Composable
private fun LabeledButton(icon: ImageVector, label: String, bg: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        RoundIcon(icon, label, bg, onClick, 68.dp)
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White, fontSize = 14.sp)
    }
}

@Composable
private fun RoundIcon(
    icon: ImageVector,
    label: String,
    bg: Color,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 56.dp,
    tint: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.size(size).clip(CircleShape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(size * 0.45f))
    }
}

@Composable
private fun PipContent(state: CallState, single: Participant?, localTrack: VideoTrack?) {
    Box(Modifier.fillMaxSize().background(CallBg), contentAlignment = Alignment.Center) {
        val remote = single?.takeIf { it.hasVideo() }?.videoTrack
        when {
            remote != null -> VideoView(remote, Modifier.fillMaxSize())
            localTrack != null -> VideoView(localTrack, Modifier.fillMaxSize(), mirror = state.frontCamera)
            single != null -> Avatar(single.name, single.id, 56.dp)
        }
    }
}

@Composable
private fun AddParticipantDialog(state: CallState, a: CallActions, onDismiss: () -> Unit) {
    var users by remember { mutableStateOf<List<OnlineUser>?>(null) }
    LaunchedEffect(Unit) { users = a.loadUsers() ?: emptyList() }
    val inCall = state.active.map { it.id }.toSet()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_participant)) },
        text = {
            val list = users.orEmpty().filter { it.id !in inCall }
            if (users != null && list.isEmpty()) Text(stringResource(R.string.no_online_users))
            LazyColumn(Modifier.height(300.dp)) {
                items(list, key = { it.id }) { u ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { a.addParticipant(Peer(u.id, u.name)); onDismiss() }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(u.name, u.id, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(u.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
