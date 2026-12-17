package app.didar.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.didar.BuildConfig
import app.didar.R
import app.didar.ui.Persian
import app.didar.ui.components.Avatar
import app.didar.ui.components.SectionHeader
import app.didar.ui.components.cardColor
import app.didar.ui.theme.Online

data class SettingsValues(val name: String, val dataSaver: Boolean, val server: String)

/** Full-screen settings, grouped into cards: profile, calls, advanced. */
@Composable
fun SettingsDialog(
    initial: SettingsValues,
    batteryOk: Boolean,
    onBattery: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (SettingsValues) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Dialog windows don't inherit the activity's forced RTL direction.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            SettingsScreen(initial, batteryOk, onBattery, onDismiss, onSave)
        }
    }
}

/** The settings page itself (also rendered directly by the screenshot tests). */
@Composable
internal fun SettingsScreen(
    initial: SettingsValues,
    batteryOk: Boolean,
    onBattery: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (SettingsValues) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var dataSaver by remember { mutableStateOf(initial.dataSaver) }
    var server by remember { mutableStateOf(initial.server) }
    val serverValid = server.trim().startsWith("http://") || server.trim().startsWith("https://")
    val canSave = name.isNotBlank() && serverValid
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            // ---- top bar --------------------------------------------------
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
                Text(
                    stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                Button(
                    enabled = canSave,
                    onClick = { onSave(SettingsValues(name.trim(), dataSaver, server.trim())) },
                ) { Text(stringResource(R.string.save)) }
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                // ---- profile ------------------------------------------------
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Avatar(name.ifBlank { initial.name }, "me:${initial.name}", 84.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(name.ifBlank { initial.name }, style = MaterialTheme.typography.titleLarge)
                }

                SectionHeader(stringResource(R.string.settings_section_profile))
                Card {
                    Column(Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = name, onValueChange = { if (it.length <= 40) name = it },
                            label = { Text(stringResource(R.string.settings_name)) }, singleLine = true,
                            isError = name.isBlank(),
                            supportingText = { Text(stringResource(if (name.isBlank()) R.string.name_required else R.string.settings_profile_desc)) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                SectionHeader(stringResource(R.string.settings_section_calls))
                Card {
                    SettingRow(
                        icon = Icons.Filled.DataSaverOn,
                        title = stringResource(R.string.settings_data_saver),
                        body = stringResource(R.string.settings_data_saver_desc),
                        onClick = { dataSaver = !dataSaver },
                    ) { Switch(checked = dataSaver, onCheckedChange = { dataSaver = it }) }
                    HorizontalDivider(Modifier.padding(start = 72.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    SettingRow(
                        icon = Icons.Filled.BatteryChargingFull,
                        title = stringResource(R.string.settings_battery),
                        body = stringResource(R.string.settings_battery_desc),
                    ) {
                        if (batteryOk) Icon(Icons.Filled.CheckCircle, stringResource(R.string.settings_battery_ok), tint = Online)
                    }
                    if (!batteryOk) {
                        FilledTonalButton(
                            onClick = onBattery,
                            modifier = Modifier.fillMaxWidth().padding(start = 72.dp, end = 16.dp, bottom = 16.dp),
                        ) { Text(stringResource(R.string.settings_battery_button)) }
                    }
                }

                SectionHeader(stringResource(R.string.settings_section_advanced))
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(Icons.Filled.Dns)
                            Spacer(Modifier.width(16.dp))
                            Text(stringResource(R.string.settings_server_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(12.dp))
                        // URLs are left-to-right text even inside the Persian UI.
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = server, onValueChange = { server = it },
                                label = { Text(stringResource(R.string.settings_server)) }, singleLine = true,
                                isError = !serverValid,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (!serverValid) {
                            Text(
                                stringResource(R.string.settings_server_invalid), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(R.string.app_name) + " · " + stringResource(R.string.settings_about, Persian.digits(BuildConfig.VERSION_NAME)),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = RoundedCornerShape(20.dp),
        color = cardColor(),
    ) { Column { content() } }
}

@Composable
private fun IconBubble(icon: ImageVector) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    body: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBubble(icon)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}
