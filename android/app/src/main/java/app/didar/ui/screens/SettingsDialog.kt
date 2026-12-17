package app.didar.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import app.didar.BuildConfig
import app.didar.R
import app.didar.ui.Persian

data class SettingsValues(val name: String, val dataSaver: Boolean, val server: String)

@Composable
fun SettingsDialog(
    initial: SettingsValues,
    batteryOk: Boolean,
    onBattery: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (SettingsValues) -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var dataSaver by remember { mutableStateOf(initial.dataSaver) }
    var server by remember { mutableStateOf(initial.server) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name, onValueChange = { if (it.length <= 40) name = it },
                    label = { Text(stringResource(R.string.settings_name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_data_saver), fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.settings_data_saver_desc), style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = dataSaver, onCheckedChange = { dataSaver = it })
                }
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.settings_battery), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.settings_battery_desc), style = MaterialTheme.typography.bodySmall)
                if (batteryOk) Text(stringResource(R.string.settings_battery_ok), color = MaterialTheme.colorScheme.primary)
                else OutlinedButton(onClick = onBattery) { Text(stringResource(R.string.settings_battery_button)) }
                Spacer(Modifier.height(16.dp))
                // URLs are left-to-right text even inside the Persian UI.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = server, onValueChange = { server = it },
                        label = { Text(stringResource(R.string.settings_server)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(stringResource(R.string.settings_server_desc), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.settings_about, Persian.digits(BuildConfig.VERSION_NAME)),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && server.startsWith("http"),
                onClick = { onSave(SettingsValues(name.trim(), dataSaver, server.trim())) },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
