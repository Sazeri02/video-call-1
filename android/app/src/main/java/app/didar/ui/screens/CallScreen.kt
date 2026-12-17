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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.PeopleOutline
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import app.didar.ui.components.EmptyState
import app.didar.ui.theme.CallBgTop
import app.didar.ui.theme.CallGlass
import app.didar.ui.theme.Warning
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
            .background(Brush.verticalGradient(listOf(CallBgTop, CallBg, CallBg)))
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
            icon = { Icon(Icons.Filled.Videocam, null) },
            title = { Text(stringResource(R.string.switch_to_video_q)) },
            text = { Text(stringResource(R.string.switch_to_video_ask, name)) },
            confirmButton = { Button(onClick = { actions.respondVideo(true) }) { Text(stringResource(R.string.switch_action)) } },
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
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(44.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Lock, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(11.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.end_to_end), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                }
            }
            if (state.phase == Phase.ACTIVE && state.active.size + 1 < MAX_GROUP_SIZE) {
                RoundIcon(Icons.Filled.PersonAdd, stringResource(R.string.add_participant), Color.White.copy(alpha = 0.12f), onAdd, 44.dp)
            } else Spacer(Modifier.size(44.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            if (state.phase == Phase.INCOMING) state.inviterName else state.title,
            color = Color.White, style = MaterialTheme.typography.headlineMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        if (state.phase == Phase.INCOMING && state.groupInvite) {
            val others = state.participants.filter { it.id != state.inviterId }
            Text(
                others.joinToString("، ") { it.name }, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(2.dp))
        val status = statusText(state, single)
        val ended = state.phase == Phase.ENDED && state.endReason != null && state.endReason != EndReason.ENDED
        Text(
            status,
            color = if (ended) Color(0xFFFF9C9C) else Color.White.copy(alpha = 0.78f),
            style = MaterialTheme.typography.titleSmall,
        )
        if (group && state.phase == Phase.ACTIVE) {
            Text(
                stringResource(R.string.participants_count, Persian.digits(state.active.size + 1)),
                color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.labelMedium,
            )
        }
        if (state.poorConnection && state.phase == Phase.ACTIVE) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.clip(CircleShape).background(Warning.copy(alpha = 0.18f))
                    .border(1.dp, Warning.copy(alpha = 0.35f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.SignalCellularAlt1Bar, null, tint = Warning, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.poor_connection), color = Color(0xFFFFD48A), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun BigAvatar(p: Participant, state: CallState) {
    val pulsing = state.phase == Phase.OUTGOING || state.phase == Phase.INCOMING || state.phase == Phase.CONNECTING
    val t = rememberInfiniteTransition(label = "ripple")
    val progress by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "p")
    val avatarSize = 136.dp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(280.dp).drawBehind {
                val base = avatarSize.toPx() / 2f
                val maxR = size.minDimension / 2f
                if (pulsing) {
                    // Three staggered rings expanding outward and fading.
                    for (i in 0 until 3) {
                        val f = (progress + i / 3f) % 1f
                        val r = base + (maxR - base) * FastOutSlowInEasing.transform(f)
                        drawCircle(Color.White.copy(alpha = 0.16f * (1f - f)), radius = r)
                    }
                } else {
                    drawCircle(Color.White.copy(alpha = 0.06f), radius = base + 18.dp.toPx())
                }
                drawCircle(Color.White.copy(alpha = 0.18f), radius = base + 4.dp.toPx(), style = Stroke(1.5.dp.toPx()))
            },
            contentAlignment = Alignment.Center,
        ) {
            Avatar(p.name, p.id, avatarSize)
            if (!p.micOn && state.phase == Phase.ACTIVE) {
                Box(
                    Modifier.align(Alignment.Center).offset(x = 48.dp, y = 48.dp).size(38.dp).clip(CircleShape)
                        .background(CallBg).padding(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.MicOff, stringResource(R.string.muted_badge), tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

@Composable
private fun GroupGrid(others: List<Participant>, localTrack: VideoTrack?, state: CallState) {
    val tiles: List<Participant?> = others + listOf(null) // null = me
    val rows = tiles.chunked(2)
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(top = 130.dp, bottom = 120.dp, start = 8.dp, end = 8.dp)) {
        rows.forEach { row ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                row.forEach { p ->
                    Box(
                        Modifier.weight(1f).fillMaxSize().padding(4.dp).clip(RoundedCornerShape(22.dp))
                            .background(CallGlass)
                            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp)),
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
        Modifier.align(Alignment.BottomStart).padding(10.dp).clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (muted) {
            Icon(Icons.Filled.MicOff, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
        }
        if (poor) {
            Icon(Icons.Filled.SignalCellularAlt1Bar, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
        }
        Text(name, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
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
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(18.dp)).background(CallGlass.copy(alpha = 0.92f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
        Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(40.dp)).background(CallGlass.copy(alpha = 0.92f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(40.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
        // Wider pill so the destructive action stands apart from the toggles.
        Box(
            Modifier.size(width = 72.dp, height = 56.dp).clip(CircleShape).background(Danger).clickable(onClick = a.hangup),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.CallEnd, stringResource(R.string.end_call), tint = Color.White, modifier = Modifier.size(28.dp)) }
    }
}

@Composable
private fun IncomingControls(state: CallState, a: CallActions) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            LabeledButton(Icons.Filled.CallEnd, stringResource(R.string.decline), Danger, a.decline)
            val t = rememberInfiniteTransition(label = "accept")
            val halo by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "h")
            LabeledButton(
                if (state.video) Icons.Filled.Videocam else Icons.Filled.Call, stringResource(R.string.accept), Accent, a.accept,
                halo = halo,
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
private fun LabeledButton(icon: ImageVector, label: String, bg: Color, onClick: () -> Unit, modifier: Modifier = Modifier, halo: Float? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Box(
            Modifier.size(72.dp).drawBehind {
                if (halo != null) {
                    val r = size.minDimension / 2f
                    drawCircle(bg.copy(alpha = 0.45f * (1f - halo)), radius = r * (1f + 0.55f * halo))
                }
            },
            contentAlignment = Alignment.Center,
        ) { RoundIcon(icon, label, bg, onClick, 72.dp) }
        Spacer(Modifier.height(10.dp))
        Text(label, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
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
        Icon(icon, label, tint = tint, modifier = Modifier.size(size * 0.42f))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddParticipantDialog(state: CallState, a: CallActions, onDismiss: () -> Unit) {
    var users by remember { mutableStateOf<List<OnlineUser>?>(null) }
    LaunchedEffect(Unit) { users = a.loadUsers() ?: emptyList() }
    val inCall = state.active.map { it.id }.toSet()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.add_participant), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            val list = users.orEmpty().filter { it.id !in inCall }
            if (users != null && list.isEmpty()) {
                EmptyState(Icons.Filled.PeopleOutline, stringResource(R.string.no_online_title), stringResource(R.string.no_online_body))
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp).padding(top = 8.dp)) {
                items(list, key = { it.id }) { u ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp))
                            .clickable { a.addParticipant(Peer(u.id, u.name)); onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(u.name, u.id, 44.dp)
                        Spacer(Modifier.width(16.dp))
                        Text(u.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Filled.PersonAdd, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
