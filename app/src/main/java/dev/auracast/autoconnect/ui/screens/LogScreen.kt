package dev.auracast.autoconnect.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.auracast.autoconnect.log.LogEntry
import dev.auracast.autoconnect.log.LogLevel

@Composable
fun LogScreen(modifier: Modifier, entries: List<LogEntry>, onClear: () -> Unit) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val text = entries.reversed().joinToString("\n") { it.toLine() }
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                        "Logboek delen",
                    ),
                )
            }, enabled = entries.isNotEmpty()) { Text("Delen") }
            OutlinedButton(onClick = onClear, enabled = entries.isNotEmpty()) { Text("Wissen") }
        }
        if (entries.isEmpty()) {
            Text("Nog geen gebeurtenissen.", Modifier.padding(16.dp))
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp)) {
            items(entries) { e ->
                val color = when (e.level) {
                    LogLevel.ERROR -> MaterialTheme.colorScheme.error
                    LogLevel.WARNING -> MaterialTheme.colorScheme.tertiary
                    LogLevel.SUCCESS -> MaterialTheme.colorScheme.primary
                    LogLevel.INFO -> MaterialTheme.colorScheme.onSurface
                }
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text("${e.timeText} · ${e.source}", style = MaterialTheme.typography.labelSmall)
                    Text(e.message, color = color, style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider()
            }
        }
    }
}
