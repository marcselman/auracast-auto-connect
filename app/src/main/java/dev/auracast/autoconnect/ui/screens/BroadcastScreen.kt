package dev.auracast.autoconnect.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.auracast.autoconnect.broadcast.AuracastBroadcast
import dev.auracast.autoconnect.broadcast.BroadcastQrCodec
import dev.auracast.autoconnect.ui.ScanState

@Composable
fun BroadcastScreen(
    modifier: Modifier,
    permissionsGranted: Boolean,
    preferred: AuracastBroadcast?,
    scan: ScanState,
    onRequestPermissions: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onSelect: (AuracastBroadcast, String?) -> Unit,
    onSetFromUri: (String) -> String?,
    onClear: () -> Unit,
) {
    var pendingSelection by remember { mutableStateOf<AuracastBroadcast?>(null) }
    var uriText by remember { mutableStateOf("") }
    var uriError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Voorkeursuitzending", style = MaterialTheme.typography.titleMedium)
                    if (preferred == null) {
                        Text("Nog niet ingesteld. De app koppelt nooit aan een uitzending die je hier niet expliciet kiest.")
                    } else {
                        BroadcastDetails(preferred)
                        SelectionContainer {
                            Text(BroadcastQrCodec.encode(preferred), fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = onClear) { Text("Wissen") }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Uitzendingen zoeken", style = MaterialTheme.typography.titleMedium)
                    Text("Korte BLE-scan (15 s) naar Auracast-zenders in de buurt. Zet de JBL en tv aan.",
                        style = MaterialTheme.typography.bodySmall)
                    when {
                        !permissionsGranted -> Button(onClick = onRequestPermissions) { Text("Toestemming geven") }
                        scan.scanning -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            OutlinedButton(onClick = onStopScan) { Text("Stoppen") }
                        }
                        else -> Button(onClick = onStartScan) { Text("Zoeken") }
                    }
                    scan.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        items(scan.results, key = { it.identityKey }) { b ->
            Card(Modifier.fillMaxWidth().clickable { pendingSelection = b }) {
                Column(Modifier.padding(16.dp)) {
                    BroadcastDetails(b)
                    Text("Tik om als voorkeur in te stellen", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Of: Auracast-URI plakken", style = MaterialTheme.typography.titleMedium)
                    Text("Inhoud van een Auracast-QR-code, begint met BLUETOOTH:UUID:184F;",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = uriText, onValueChange = { uriText = it; uriError = null },
                        modifier = Modifier.fillMaxWidth(), minLines = 2,
                        isError = uriError != null, supportingText = uriError?.let { { Text(it) } },
                    )
                    Button(onClick = { uriError = onSetFromUri(uriText); if (uriError == null) uriText = "" },
                        enabled = uriText.isNotBlank()) { Text("Opslaan") }
                }
            }
        }
    }

    pendingSelection?.let { b ->
        var password by remember(b) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingSelection = null },
            title = { Text("'${b.name}' als voorkeur?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BroadcastDetails(b)
                    if (b.encrypted) {
                        OutlinedTextField(value = password, onValueChange = { password = it },
                            label = { Text("Wachtwoord (Broadcast Code)") })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onSelect(b, password.ifEmpty { null }); pendingSelection = null }) { Text("Instellen") }
            },
            dismissButton = { TextButton(onClick = { pendingSelection = null }) { Text("Annuleren") } },
        )
    }
}

@Composable
private fun BroadcastDetails(b: AuracastBroadcast) {
    Text(b.name, style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("ID ${b.broadcastIdHex ?: "?"}", style = MaterialTheme.typography.bodySmall)
        b.address?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (b.encrypted) Text("🔒 versleuteld", style = MaterialTheme.typography.bodySmall)
        if (b.highQuality) Text("HQ", style = MaterialTheme.typography.bodySmall)
        else if (b.standardQuality) Text("SQ", style = MaterialTheme.typography.bodySmall)
    }
}
