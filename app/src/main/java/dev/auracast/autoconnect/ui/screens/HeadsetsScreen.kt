package dev.auracast.autoconnect.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.auracast.autoconnect.auracast.ControllerAvailability
import dev.auracast.autoconnect.auracast.JoinResult
import dev.auracast.autoconnect.automation.DeviceJoinState
import dev.auracast.autoconnect.data.AppSettings
import dev.auracast.autoconnect.ui.DeviceRow

@Composable
fun HeadsetsScreen(
    modifier: Modifier,
    permissionsGranted: Boolean,
    bluetoothOn: Boolean,
    accessibilityOn: Boolean,
    controllerStatus: ControllerAvailability,
    settings: AppSettings,
    rows: List<DeviceRow>,
    onRequestPermissions: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleWhitelist: (DeviceRow, Boolean) -> Unit,
    onJoinNow: (String) -> Unit,
    onAutoConnectChange: (Boolean) -> Unit,
    onReturnToAppChange: (Boolean) -> Unit,
    onShieldChange: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SetupCard(permissionsGranted, bluetoothOn, accessibilityOn, controllerStatus, settings,
                onRequestPermissions, onOpenAccessibilitySettings)
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    SwitchRow("Automatisch verbinden", "Koppelt zodra een koptelefoon van de whitelist via LE Audio verbindt (toegankelijkheidsservice moet aan staan)",
                        settings.autoConnectEnabled, onAutoConnectChange)
                    SwitchRow("Koppelen afschermen", "Verbergt de schermen van Instellingen tijdens het koppelen (tik om te tonen)",
                        settings.shieldDuringJoin, onShieldChange)
                    SwitchRow("Na koppelen terug naar vorig scherm", null, settings.returnAfterJoin, onReturnToAppChange)
                }
            }
        }
        item {
            Text("Gekoppelde apparaten", style = MaterialTheme.typography.titleMedium)
        }
        if (rows.isEmpty()) {
            item { Text(if (permissionsGranted) "Geen gekoppelde apparaten gevonden." else "Geef eerst Bluetooth-toestemming.") }
        }
        items(rows, key = { it.address }) { row ->
            DeviceCard(row, settings.preferredBroadcast != null, onToggleWhitelist, onJoinNow)
        }
    }
}

@Composable
private fun SetupCard(
    permissionsGranted: Boolean,
    bluetoothOn: Boolean,
    accessibilityOn: Boolean,
    controllerStatus: ControllerAvailability,
    settings: AppSettings,
    onRequestPermissions: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
) {
    val allOk = permissionsGranted && bluetoothOn && accessibilityOn &&
        controllerStatus is ControllerAvailability.Ready && settings.preferredBroadcast != null
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (allOk) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (allOk) "Klaar om te koppelen" else "Instellen", style = MaterialTheme.typography.titleMedium)
            Check("Bluetooth-toestemming", permissionsGranted)
            if (!permissionsGranted) Button(onClick = onRequestPermissions) { Text("Toestemming geven") }
            Check("Bluetooth aan", bluetoothOn)
            Check("Toegankelijkheidsservice aan", accessibilityOn)
            if (!accessibilityOn) {
                FilledTonalButton(onClick = onOpenAccessibilitySettings) { Text("Toegankelijkheid openen") }
                Text(
                    "Zet 'Auracast Auto Connect' aan onder Gedownloade apps. Grijs? App-info > ⋮ > " +
                        "'Beperkte instellingen toestaan'.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val dialogOk = controllerStatus is ControllerAvailability.Ready ||
                (controllerStatus as? ControllerAvailability.NotReady)?.action != null
            Check("Auracast-dialoog in Instellingen beschikbaar", dialogOk)
            Check("Voorkeursuitzending: ${settings.preferredBroadcast?.name ?: "niet ingesteld (tab Uitzending)"}",
                settings.preferredBroadcast != null)
        }
    }
}

@Composable
private fun Check(label: String, ok: Boolean) {
    Text((if (ok) "✓  " else "✗  ") + label, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun DeviceCard(
    row: DeviceRow,
    broadcastConfigured: Boolean,
    onToggleWhitelist: (DeviceRow, Boolean) -> Unit,
    onJoinNow: (String) -> Unit,
) {
    val d = row.device
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(row.name, style = MaterialTheme.typography.titleSmall)
                    Text(row.address, style = MaterialTheme.typography.bodySmall)
                }
                Text("Whitelist", style = MaterialTheme.typography.labelSmall)
                Switch(checked = row.whitelisted, onCheckedChange = { onToggleWhitelist(row, it) },
                    modifier = Modifier.padding(start = 8.dp))
            }
            val status = when {
                d == null -> "Niet meer gekoppeld"
                d.leAudioConnected -> "Verbonden via LE Audio"
                d.classicConnected -> "Verbonden (klassiek, geen LE Audio)"
                else -> "Niet verbonden"
            }
            val caps = buildList {
                if (d?.supportsLeAudio == true) add("LE Audio")
                if (d?.supportsBroadcastSink == true) add("Auracast-ontvanger (BASS)")
            }
            Text(status + if (caps.isNotEmpty()) " · " + caps.joinToString(", ") else "",
                style = MaterialTheme.typography.bodySmall)

            JoinStateText(row.joinState)

            if (row.whitelisted) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                val running = row.joinState is DeviceJoinState.Running
                Button(
                    onClick = { onJoinNow(row.address) },
                    enabled = !running && d?.leAudioConnected == true && broadcastConfigured,
                ) {
                    if (running) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  Bezig…")
                    } else {
                        Text("Nu aan uitzending koppelen")
                    }
                }
            }
        }
    }
}

@Composable
private fun JoinStateText(state: DeviceJoinState) {
    val (text, color) = when (state) {
        DeviceJoinState.Idle -> return
        DeviceJoinState.Running -> "Koppelen…" to MaterialTheme.colorScheme.primary
        is DeviceJoinState.Done -> when (val r = state.result) {
            is JoinResult.Success -> "✓ ${r.detail}" to MaterialTheme.colorScheme.primary
            is JoinResult.Unconfirmed -> "? ${r.detail}" to MaterialTheme.colorScheme.tertiary
            is JoinResult.Failure -> "✗ ${r.step}: ${r.reason}" to MaterialTheme.colorScheme.error
        }
    }
    Text(text, color = color, style = MaterialTheme.typography.bodySmall)
}
