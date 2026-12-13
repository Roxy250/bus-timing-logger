package app.bustracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()

    AppScaffold(title = "Settings", onBack = onBack) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingCard {
                Text("Your name", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = s.name,
                    onValueChange = { v -> vm.updateSettings { it.copy(name = v, nameAsked = true) } },
                    singleLine = true,
                    label = { Text("Used in the greeting") },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            SettingCard {
                SwitchRow(
                    title = "AMOLED black mode",
                    sub = "Pure black background. Saves battery on OLED screens.",
                    checked = s.amoled
                ) { v -> vm.updateSettings { it.copy(amoled = v) } }
            }

            SettingCard {
                SwitchRow(
                    title = "Auto stop detection (Inside Bus)",
                    sub = "While a journey is open, watches your GPS speed and offers to add a stop when the bus halts. " +
                        "Shows live speed. Uses more battery and keeps the screen on during the journey.",
                    checked = s.autoStop
                ) { v -> vm.updateSettings { it.copy(autoStop = v) } }
            }

            SettingCard {
                Text("Duplicate warning (Bus Stop)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Warn when the same bus, direction and stop was already recorded within:",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 2 to "2 min", 5 to "5 min", 10 to "10 min").forEach { (m, label) ->
                        FilterChip(
                            selected = s.dupMinutes == m,
                            onClick = { vm.updateSettings { it.copy(dupMinutes = m) } },
                            label = { Text(label) }
                        )
                    }
                }
                Text(
                    "The same window is used to flag possible duplicates when importing.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
