package app.didar.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PeopleOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.didar.R
import app.didar.call.CallState
import app.didar.call.MAX_GROUP_SIZE
import app.didar.call.Phase
import app.didar.data.CallDirection
import app.didar.data.CallLogEntry
import app.didar.data.Peer
import app.didar.net.OnlineUser
import app.didar.ui.Persian
import app.didar.ui.components.Avatar
import app.didar.ui.components.CountBadge
import app.didar.ui.components.EmptyState
import app.didar.ui.components.InlineBanner
import app.didar.ui.components.PresenceAvatar
import app.didar.ui.components.RowAction
import app.didar.ui.components.SectionHeader
import app.didar.ui.components.cardColor
import app.didar.ui.components.isDarkScheme
import app.didar.ui.theme.Online
import app.didar.ui.theme.Warning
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
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                Header(
                    myName = myName,
                    connected = connected,
                    showClear = tab == 1 && callLog.isNotEmpty(),
                    onClear = { confirmClear = true },
                    onOpenSettings = onOpenSettings,
                )
                SearchField(query, onChange = { query = it }, Modifier.padding(horizontal = 16.dp))
                Spacer(Modifier.height(12.dp))
                SegmentedTabs(
                    selected = tab,
                    onSelect = { tab = it },
                    onlineCount = users.size,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                AnimatedVisibility(
                    callState.inCall && callState.phase != Phase.INCOMING,
                    enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut(),
                ) {
                    InlineBanner(
                        icon = Icons.Filled.Call,
                        text = stringResource(R.string.tap_to_return),
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                        onClick = onReturnToCall,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        leading = { LiveDot(MaterialTheme.colorScheme.onPrimary) },
                    )
                }
                AnimatedVisibility(!connected, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    InlineBanner(
                        icon = Icons.Filled.WifiOff,
                        text = stringResource(R.string.offline_banner),
                        container = Warning.copy(alpha = 0.16f),
                        content = if (isDarkScheme()) Color(0xFFFFD48A) else Color(0xFF7A4B00),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        floatingActionButton = {
            AnimatedVisibility(tab == 0 && users.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                ExtendedFloatingActionButton(
                    onClick = { groupPicker = true },
                    icon = { Icon(Icons.Filled.GroupAdd, null) },
                    text = { Text(stringResource(R.string.new_group_call)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(18.dp),
                    elevation = FloatingActionButtonDefaults.elevation(2.dp, 4.dp, 2.dp, 3.dp),
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val q = query.trim()
            val listPadding = PaddingValues(bottom = 96.dp)
            when (tab) {
                0 -> {
                    val list = users.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
                        if (showBatteryCard) item { BatteryCard(onBatteryCard, onDismissBatteryCard) }
                        when {
                            loaded && list.isEmpty() && q.isNotEmpty() -> item {
                                EmptyState(Icons.Filled.SearchOff, stringResource(R.string.no_results), stringResource(R.string.no_results_body))
                            }
                            loaded && list.isEmpty() -> item {
                                EmptyState(Icons.Filled.PeopleOutline, stringResource(R.string.no_online_title), stringResource(R.string.no_online_body))
                            }
                            list.isNotEmpty() -> item {
                                SectionHeader(stringResource(R.string.online_now), trailing = Persian.digits(list.size))
                            }
                        }
                        itemsIndexed(list, key = { _, u -> u.id }) { i, u ->
                            GroupedRow(i, list.size) {
                                UserRow(u, onVoice = { onCall(listOf(Peer(u.id, u.name)), false) }, onVideo = { onCall(listOf(Peer(u.id, u.name)), true) })
                            }
                        }
                    }
                }
                else -> {
                    val list = callLog.filter { e -> q.isEmpty() || e.peers.any { it.name.contains(q, ignoreCase = true) } }
                    val today = stringResource(R.string.today)
                    val yesterday = stringResource(R.string.yesterday)
                    val byDay = list.groupBy { Persian.day(it.startedAt, today, yesterday) }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
                        if (list.isEmpty()) item {
                            if (q.isNotEmpty()) EmptyState(Icons.Filled.SearchOff, stringResource(R.string.no_results), stringResource(R.string.no_results_body))
                            else EmptyState(Icons.Filled.History, stringResource(R.string.no_calls), stringResource(R.string.no_calls_body))
                        }
                        byDay.forEach { (day, entries) ->
                            item(key = "h-$day") { SectionHeader(day) }
                            itemsIndexed(entries, key = { _, e -> e.id }) { i, e ->
                                GroupedRow(i, entries.size) { LogRow(e, onCall = { onCall(e.peers, e.video) }) }
                            }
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
        icon = { Icon(Icons.Filled.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.clear_log)) },
        text = { Text(stringResource(R.string.clear_log_confirm)) },
        confirmButton = {
            Button(
                onClick = { confirmClear = false; onClearLog() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Header(myName: String, connected: Boolean, showClear: Boolean, onClear: () -> Unit, onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.clip(CircleShape).clickable(onClick = onOpenSettings)) {
            PresenceAvatar(myName, "me:$myName", 44.dp, online = connected)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (connected) Online else Warning))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (connected) myName + " · " + stringResource(R.string.online) else stringResource(R.string.connecting_server),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showClear) {
            IconButton(onClick = onClear) {
                Icon(Icons.Filled.DeleteOutline, stringResource(R.string.clear_log), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, stringResource(R.string.settings), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.close), modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SegmentedTabs(selected: Int, onSelect: (Int) -> Unit, onlineCount: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(44.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp),
    ) {
        listOf(R.string.tab_online, R.string.tab_calls).forEachIndexed { i, label ->
            val isSel = i == selected
            val bg by animateColorAsState(
                if (isSel) cardColor() else Color.Transparent, label = "tab-bg",
            )
            val fg by animateColorAsState(
                if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "tab-fg",
            )
            Row(
                Modifier.weight(1f).fillMaxSize().clip(CircleShape).background(bg).clickable { onSelect(i) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = fg)
                if (i == 0 && onlineCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    CountBadge(Persian.digits(onlineCount), isSel)
                }
            }
        }
    }
}

@Composable
private fun LiveDot(color: Color) {
    val t = rememberInfiniteTransition(label = "live")
    val a by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(10.dp).alpha(a).clip(CircleShape).background(color))
}

/** Rows rendered as one segmented rounded card: large outer corners, small inner ones. */
@Composable
private fun GroupedRow(index: Int, count: Int, content: @Composable () -> Unit) {
    val r = 20.dp
    val shape: Shape = when {
        count == 1 -> RoundedCornerShape(r)
        index == 0 -> RoundedCornerShape(topStart = r, topEnd = r, bottomStart = 4.dp, bottomEnd = 4.dp)
        index == count - 1 -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = r, bottomEnd = r)
        else -> RoundedCornerShape(4.dp)
    }
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.5.dp),
        shape = shape,
        color = cardColor(),
    ) { content() }
}

@Composable
private fun BatteryCard(onClick: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.BatteryAlert, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_battery), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(R.string.settings_battery_desc), style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.later), color = MaterialTheme.colorScheme.onTertiaryContainer) }
                Spacer(Modifier.width(4.dp))
                Button(
                    onClick = onClick,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) { Text(stringResource(R.string.settings_battery_button)) }
            }
        }
    }
}

@Composable
private fun UserRow(u: OnlineUser, onVoice: () -> Unit, onVideo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onVoice).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PresenceAvatar(u.name, u.id, 48.dp, ring = cardColor())
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(u.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.online), color = Online, style = MaterialTheme.typography.bodySmall)
        }
        RowAction(Icons.Filled.Call, stringResource(R.string.voice_call), onVoice)
        Spacer(Modifier.width(8.dp))
        RowAction(Icons.Filled.Videocam, stringResource(R.string.video_call), onVideo)
    }
}

@Composable
private fun LogRow(e: CallLogEntry, onCall: () -> Unit) {
    val missed = e.direction == CallDirection.MISSED
    val name = e.peers.joinToString("، ") { it.name }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onCall).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (e.peers.size > 1) GroupAvatar(e.peers) else Avatar(e.peers.firstOrNull()?.name ?: "؟", e.peers.firstOrNull()?.id ?: "", 48.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val bad = e.direction == CallDirection.MISSED || e.direction == CallDirection.DECLINED
                val (icon, label) = when (e.direction) {
                    CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade to R.string.log_outgoing
                    CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived to R.string.log_incoming
                    CallDirection.MISSED -> Icons.AutoMirrored.Filled.CallMissed to R.string.log_missed
                    CallDirection.DECLINED -> Icons.Filled.CallEnd to R.string.log_declined
                }
                val tint = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                val parts = buildList {
                    add(stringResource(label))
                    add(Persian.time(e.startedAt))
                    if (e.durationSec > 0) add(Persian.duration(e.durationSec))
                }
                Text(
                    parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RowAction(if (e.video) Icons.Filled.Videocam else Icons.Filled.Call, stringResource(R.string.call_back), onCall)
    }
}

/** Two overlapping avatars for a group call. */
@Composable
private fun GroupAvatar(peers: List<Peer>) {
    Box(Modifier.size(48.dp)) {
        val a = peers[0]
        val b = peers[1]
        Avatar(a.name, a.id, 34.dp, Modifier.align(Alignment.TopStart))
        Box(
            Modifier.align(Alignment.BottomEnd).size(36.dp).clip(CircleShape)
                .background(cardColor()).padding(2.dp),
        ) { Avatar(b.name, b.id, 32.dp) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupPicker(users: List<OnlineUser>, onDismiss: () -> Unit, onStart: (List<Peer>, Boolean) -> Unit) {
    val selected = remember { mutableStateListOf<String>() }
    val max = MAX_GROUP_SIZE - 1
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(stringResource(R.string.new_group_call), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (selected.isEmpty()) stringResource(R.string.group_call_pick, Persian.digits(max))
                    else stringResource(R.string.group_selected, Persian.digits(selected.size), Persian.digits(max)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(selected.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(users.filter { it.id in selected }, key = { it.id }) { u ->
                        Row(
                            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
                                .clickable { selected.remove(u.id) }.padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(u.name, u.id, 24.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(u.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.Close, stringResource(R.string.close), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                itemsIndexed(users, key = { _, u -> u.id }) { i, u ->
                    val checked = u.id in selected
                    val disabled = !checked && selected.size >= max
                    GroupedRow(i, users.size) {
                        Row(
                            Modifier.fillMaxWidth().alpha(if (disabled) 0.45f else 1f).clickable(enabled = !disabled) {
                                if (checked) selected.remove(u.id) else selected.add(u.id)
                            }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PresenceAvatar(u.name, u.id, 44.dp, ring = cardColor())
                            Spacer(Modifier.width(16.dp))
                            Text(u.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
            }
            val peers = users.filter { it.id in selected }.map { Peer(it.id, it.name) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    enabled = peers.isNotEmpty(), onClick = { onStart(peers, false) },
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Icon(Icons.Filled.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.voice_call))
                }
                Button(
                    enabled = peers.isNotEmpty(), onClick = { onStart(peers, true) },
                    modifier = Modifier.weight(1f).height(52.dp),
                ) {
                    Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.video_call))
                }
            }
        }
    }
}
