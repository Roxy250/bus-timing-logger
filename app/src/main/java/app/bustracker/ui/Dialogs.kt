@file:OptIn(ExperimentalMaterial3Api::class)

package app.bustracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.bustracker.data.Bus
import app.bustracker.data.BusStop
import app.bustracker.data.Route
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BusDialog(
    initial: Bus?,
    prefill: String = "",
    existing: List<Bus> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (Bus) -> Unit
) {
    var clash by remember { mutableStateOf<Bus?>(null) }
    var reg by remember { mutableStateOf(initial?.regNo ?: "") }
    var name by remember { mutableStateOf(initial?.name ?: prefill) }
    var desc by remember { mutableStateOf(initial?.description ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add new bus" else "Edit bus") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(reg, { reg = it }, label = { Text("Registration no. (optional)") }, singleLine = true)
                OutlinedTextField(name, { name = it }, label = { Text("Bus / route name") }, singleLine = true)
                OutlinedTextField(desc, { desc = it }, label = { Text("Description (optional)") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = reg.isNotBlank() || name.isNotBlank(),
                onClick = {
                    val bus = (initial ?: Bus()).copy(regNo = reg.trim(), name = name.trim(), description = desc.trim())
                    val other = existing.firstOrNull { it.id != bus.id && sameBus(it, bus) }
                    if (other != null) clash = other else onSave(bus)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    clash?.let { other ->
        ConfirmDialog(
            title = "Bus already in your list",
            text = "You already added “${other.label()}”. Add this one anyway?",
            confirmLabel = "Add anyway",
            onConfirm = {
                onSave((initial ?: Bus()).copy(regNo = reg.trim(), name = name.trim(), description = desc.trim()))
                clash = null
            },
            onDismiss = { clash = null }
        )
    }
}

private fun sameBus(a: Bus, b: Bus): Boolean {
    fun n(s: String) = s.filter { it.isLetterOrDigit() }.lowercase()
    return if (n(a.regNo).isNotEmpty() && n(b.regNo).isNotEmpty()) n(a.regNo) == n(b.regNo)
    else n(a.regNo).isEmpty() && n(b.regNo).isEmpty() && n(a.name).isNotEmpty() && n(a.name) == n(b.name)
}

/** Name only. Coordinates are supplied by the caller when a new stop is created, and never edited here. */
@Composable
fun StopDialog(title: String, initialName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Bus stop name") }, singleLine = true) },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun RouteDialog(initial: Route?, onDismiss: () -> Unit, onSave: (List<Route>) -> Unit) {
    var origin by remember { mutableStateOf(initial?.origin ?: "") }
    var dest by remember { mutableStateOf(initial?.destination ?: "") }
    var routeName by remember { mutableStateOf(initial?.routeName ?: "") }
    var reverse by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add route" else "Edit route") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(origin, { origin = it }, label = { Text("From") }, singleLine = true)
                OutlinedTextField(dest, { dest = it }, label = { Text("To") }, singleLine = true)
                OutlinedTextField(routeName, { routeName = it }, label = { Text("Route name (optional)") }, singleLine = true)
                if (initial == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = reverse, onCheckedChange = { reverse = it })
                        Text("Also add the opposite direction")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = origin.isNotBlank() && dest.isNotBlank(), onClick = {
                val o = origin.trim()
                val d = dest.trim()
                val n = routeName.trim().ifBlank { "$o-$d" }
                if (initial != null) {
                    onSave(listOf(initial.copy(routeName = n, origin = o, destination = d)))
                } else {
                    val list = mutableListOf(Route(routeName = n, origin = o, destination = d))
                    if (reverse) list.add(Route(routeName = n, origin = d, destination = o))
                    onSave(list)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String = "Delete", onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditDateTimeDialog(initialMs: Long, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    val zone = ZoneId.systemDefault()
    val init = Instant.ofEpochMilli(initialMs).atZone(zone)
    var date by remember { mutableStateOf(init.toLocalDate()) }
    var hour by remember { mutableIntStateOf(init.hour) }
    var minute by remember { mutableIntStateOf(init.minute) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set date & time") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showDate = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())))
                }
                OutlinedButton(onClick = { showTime = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault())))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli())
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showDate) {
        val st = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } }
        ) { DatePicker(state = st) }
    }

    if (showTime) {
        val ts = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { showTime = false },
            text = { TimePicker(state = ts) },
            confirmButton = {
                TextButton(onClick = { hour = ts.hour; minute = ts.minute; showTime = false }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } }
        )
    }
}

/**
 * Pick an existing stop (nearest first when the stop's GPS is known), or type a name.
 * The GPS fix of the stop was already taken when "+ ADD STOP" was pressed.
 */
@Composable
fun StopNameDialog(
    current: String,
    stops: List<BusStop>,
    lat: Double?,
    lon: Double?,
    onDismiss: () -> Unit,
    onChoose: (name: String, existing: BusStop?, addToList: Boolean) -> Unit
) {
    var q by remember { mutableStateOf(current) }
    val sorted = remember(stops, lat, lon) {
        if (lat != null && lon != null) stops.sortedBy { it.distanceFrom(lat, lon) ?: Float.MAX_VALUE } else stops
    }
    val matches = remember(sorted, q) {
        if (q.isBlank()) sorted else sorted.filter { it.name.contains(q.trim(), ignoreCase = true) }
    }
    val exact = stops.any { it.name.equals(q.trim(), ignoreCase = true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Which stop is this?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    q, { q = it }, label = { Text("Search or type stop name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    items(matches.take(50), key = { it.id }) { s ->
                        val d = if (lat != null && lon != null) s.distanceFrom(lat, lon) else null
                        Text(
                            s.name + (d?.let { "  ·  ${formatDistance(it)}" } ?: ""),
                            modifier = Modifier.fillMaxWidth().clickable { onChoose(s.name, s, false) }.padding(vertical = 12.dp)
                        )
                    }
                }
                if (q.isNotBlank() && !exact) {
                    Button(onClick = { onChoose(q.trim(), null, true) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Add “${q.trim()}” as new stop")
                    }
                    OutlinedButton(onClick = { onChoose(q.trim(), null, false) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Use this name only")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Skip for now") } }
    )
}
