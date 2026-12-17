package app.didar.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.didar.R
import app.didar.call.CallState
import app.didar.call.MAX_GROUP_SIZE
import app.didar.data.CallDirection
import app.didar.data.CallLogEntry
import app.didar.data.Peer
import app.didar.net.OnlineUser
import app.didar.ui.Persian
import app.didar.ui.components.Avatar
import app.didar.ui.theme.Accent
import app.didar.ui.theme.Danger
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    myName: String,
    connected: Boolean,
    callState: CallState,
    initialTab: Int,
    loadUsers: suspend () -> List<OnlineUser>?,
    callLog: List<CallLogEntry>,
    onCall: (peers: List<Peer>, video: Boolean) -> Unit,
    onReturnToCall: () -> Unit,
    onClearLog: () -> Unit,
    onOpenSettings: () -> Unit,
    showBatteryCard: Boolean,
    onBatteryCard: () -> Unit,
    onDismissBatteryCard: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var users by remember { mutableStateOf<List<OnlineUser>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var groupPicker by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            loadUsers()?.let { users = it; loaded = true }
            delay(5000)
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (searching) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text(stringResource(R.string.search_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                            )
                        } else {
                            Column {
                                Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
                                Text(myName, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                            Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, stringResource(R.string.search))
                        }
                        if (tab == 1 && callLog.isNotEmpty()) {
                            IconButton(onClick = { confirmClear = true }) {
                                Icon(Icons.Filled.DeleteSweep, stringResource(R.string.clear_log))
                            }
                        }
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = Color.White,
                        actionIconContentColor = Color.White,
                    ),
                )
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                ) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = {
                        Text(stringResource(R.string.tab_online) + if (users.isNotEmpty()) " (" + Persian.digits(users.size) + ")" else "")
                    })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_calls)) })
                }
                if (callState.inCall && callState.phase != app.didar.call.Phase.INCOMING) {
                    Row(
                        Modifier.fillMaxWidth().background(Accent).clickable(onClick = onReturnToCall).padding(10.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Call, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.tap_to_return), color = Color.White, fontWeight = FontWeight.Medium)
                    }
                }
                AnimatedVisibility(!connected) {
                    Row(
                        Modifier.fillMaxWidth().background(Color(0xFFFFF3CD)).padding(8.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.WifiOff, null, tint = Color(0xFF8A6D00), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.offline_banner), color = Color(0xFF8A6D00), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        floatingActionButton = {
            if (tab == 0 && users.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { groupPicker = true },
                    icon = { Icon(Icons.Filled.GroupAdd, null) },
                    text = { Text(stringResource(R.string.new_group_call)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val q = query.trim()
            when (tab) {
                0 -> {
                    val list = users.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (showBatteryCard) item { BatteryCard(onBatteryCard, onDismissBatteryCard) }
                        if (loaded && list.isEmpty()) item { EmptyHint(stringResource(R.string.no_online_users)) }
                        items(list, key = { it.id }) { u ->
                            UserRow(u, onVoice = { onCall(listOf(Peer(u.id, u.name)), false) }, onVideo = { onCall(listOf(Peer(u.id, u.name)), true) })
                            HorizontalDivider(Modifier.padding(start = 80.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
                else -> {
                    val list = callLog.filter { e -> q.isEmpty() || e.peers.any { it.name.contains(q, ignoreCase = true) } }
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (list.isEmpty()) item { EmptyHint(stringResource(R.string.no_calls)) }
                        items(list, key = { it.id }) { e ->
                            LogRow(e, onCall = { onCall(e.peers, e.video) })
                            HorizontalDivider(Modifier.padding(start = 80.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (groupPicker) GroupPicker(users, onDismiss = { groupPicker = false }) { peers, video ->
        groupPicker = false
        onCall(peers, video)
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.clear_log)) },
        text = { Text(stringResource(R.string.clear_log_confirm)) },
        confirmButton = { TextButton(onClick = { confirmClear = false; onClearLog() }) { Text(stringResource(R.string.delete), color = Danger) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun BatteryCard(onClick: () -> Unit, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_battery), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
            }
            Text(stringResource(R.string.settings_battery_desc), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onClick) { Text(stringResource(R.string.settings_battery_button)) }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UserRow(u: OnlineUser, onVoice: () -> Unit, onVideo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onVoice).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Avatar(u.name, u.id, 52.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape).background(Color.White).padding(2.dp)
                    .clip(CircleShape).background(Accent)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(u.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.online), color = Accent, style = MaterialTheme.typography.bodySmall)
        }
        IconButton(onClick = onVoice) { Icon(Icons.Filled.Call, stringResource(R.string.voice_call), tint = MaterialTheme.colorScheme.primary) }
        IconButton(onClick = onVideo) { Icon(Icons.Filled.Videocam, stringResource(R.string.video_call), tint = MaterialTheme.colorScheme.primary) }
    }
}

@Composable
private fun LogRow(e: CallLogEntry, onCall: () -> Unit) {
    val missed = e.direction == CallDirection.MISSED
    val name = e.peers.joinToString("، ") { it.name }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onCall).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(e.peers.firstOrNull()?.name ?: "؟", e.peers.firstOrNull()?.id ?: "", 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (missed) Danger else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint, label) = when (e.direction) {
                    CallDirection.OUTGOING -> Triple(Icons.AutoMirrored.Filled.CallMade, Accent, R.string.log_outgoing)
                    CallDirection.INCOMING -> Triple(Icons.AutoMirrored.Filled.CallReceived, Accent, R.string.log_incoming)
                    CallDirection.MISSED -> Triple(Icons.AutoMirrored.Filled.CallMissed, Danger, R.string.log_missed)
                    CallDirection.DECLINED -> Triple(Icons.Filled.CallEnd, Danger, R.string.log_declined)
                }
                Icon(icon, stringResource(label), tint = tint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                val dur = if (e.durationSec > 0) " · " + Persian.duration(e.durationSec) else ""
                Text(
                    Persian.dateTime(e.startedAt, stringResource(R.string.today), stringResource(R.string.yesterday)) + dur,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onCall) {
            Icon(
                if (e.video) Icons.Filled.Videocam else Icons.Filled.Call,
                stringResource(R.string.call_back), tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun GroupPicker(users: List<OnlineUser>, onDismiss: () -> Unit, onStart: (List<Peer>, Boolean) -> Unit) {
    val selected = remember { mutableStateListOf<String>() }
    val max = MAX_GROUP_SIZE - 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.new_group_call))
                Text(stringResource(R.string.group_call_pick, Persian.digits(max)), style = MaterialTheme.typography.bodySmall)
            }
        },
        text = {
            LazyColumn(Modifier.height(320.dp)) {
                items(users, key = { it.id }) { u ->
                    val checked = u.id in selected
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                            if (checked) selected.remove(u.id) else if (selected.size < max) selected.add(u.id)
                        }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Avatar(u.name, u.id, 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(u.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            Row {
                val peers = users.filter { it.id in selected }.map { Peer(it.id, it.name) }
                TextButton(enabled = peers.isNotEmpty(), onClick = { onStart(peers, false) }) {
                    Icon(Icons.Filled.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.start_voice))
                }
                TextButton(enabled = peers.isNotEmpty(), onClick = { onStart(peers, true) }) {
                    Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.start_video))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

