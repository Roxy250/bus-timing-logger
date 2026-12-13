package app.bustracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.bustracker.data.BusStop
import app.bustracker.location.GpsFix
import app.bustracker.location.GpsStatus
import app.bustracker.location.distanceMeters
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { if (onBack != null) TextButton(onClick = onBack) { Text("‹ Back") } },
                actions = actions
            )
        },
        content = content
    )
}

@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    height: androidx.compose.ui.unit.Dp = 72.dp,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(height),
        shape = RoundedCornerShape(16.dp),
        colors = if (danger) ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)) else ButtonDefaults.buttonColors()
    ) { Text(text, style = MaterialTheme.typography.titleLarge) }
}

@Composable
fun GpsIndicator(status: GpsStatus, fix: GpsFix?, modifier: Modifier = Modifier) {
    val (color, text) = when (status) {
        GpsStatus.AVAILABLE -> Color(0xFF2E7D32) to
            ("GPS available" + (fix?.accuracy?.let { String.format(Locale.US, " (±%.0f m)", it) } ?: ""))
        GpsStatus.GETTING -> Color(0xFFF9A825) to "Getting location…"
        GpsStatus.UNAVAILABLE -> Color(0xFFC62828) to "GPS unavailable – you can still save"
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

fun BusStop.distanceFrom(lat: Double, lon: Double): Float? {
    val la = latitude ?: return null
    val lo = longitude ?: return null
    return distanceMeters(lat, lon, la, lo)
}

fun formatDistance(m: Float): String =
    if (m < 1000) "${m.toInt()} m away" else String.format(Locale.US, "%.1f km away", m / 1000f)

/** Searchable list with an "Add new" button on top. The caller must give it a bounded height. */
@Composable
fun <T> SearchPicker(
    items: List<T>,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    sub: (T) -> String = { "" },
    selected: (T) -> Boolean = { false },
    searchHint: String,
    addLabel: String,
    onPick: (T) -> Unit,
    onAdd: (String) -> Unit
) {
    var q by rememberSaveable { mutableStateOf("") }
    val filtered = remember(items, q) {
        if (q.isBlank()) items else items.filter { (label(it) + " " + sub(it)).contains(q.trim(), ignoreCase = true) }
    }
    Column(modifier) {
        OutlinedTextField(
            value = q, onValueChange = { q = it },
            label = { Text(searchHint) }, singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { onAdd(q.trim()) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (q.isBlank()) "+ $addLabel" else "+ $addLabel “${q.trim()}”")
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onPick(item) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected(item)) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(label(item), style = MaterialTheme.typography.titleMedium)
                        val s = sub(item)
                        if (s.isNotBlank()) Text(s, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
