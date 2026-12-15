package dev.auracast.autoconnect.ui

import android.annotation.SuppressLint
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.auracast.autoconnect.AuracastApp
import dev.auracast.autoconnect.accessibility.AccessibilityBridge
import dev.auracast.autoconnect.auracast.ControllerAvailability
import dev.auracast.autoconnect.automation.DeviceJoinState
import dev.auracast.autoconnect.automation.JoinTrigger
import dev.auracast.autoconnect.bluetooth.HeadsetDevice
import dev.auracast.autoconnect.broadcast.AuracastBroadcast
import dev.auracast.autoconnect.broadcast.BroadcastQrCodec
import dev.auracast.autoconnect.data.AppSettings
import dev.auracast.autoconnect.log.EventLog
import dev.auracast.autoconnect.log.LogEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class DeviceRow(
    val address: String,
    val name: String,
    val device: HeadsetDevice?,
    val whitelisted: Boolean,
    val joinState: DeviceJoinState,
)

data class ScanState(
    val scanning: Boolean = false,
    val results: List<AuracastBroadcast> = emptyList(),
    val error: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as AuracastApp).container

    val settings: StateFlow<AppSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val accessibilityEnabled: StateFlow<Boolean> =
        AccessibilityBridge.service.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val bluetoothEnabled: StateFlow<Boolean> = c.headsets.bluetoothEnabled

    val log: StateFlow<List<LogEntry>> = EventLog.entries

    val rows: StateFlow<List<DeviceRow>> = combine(
        c.headsets.devices, c.settings.settings, c.coordinator.states,
    ) { devices, cfg, states ->
        val bonded = devices.map { d ->
            DeviceRow(d.address, d.name, d, cfg.isWhitelisted(d.address), states[d.address] ?: DeviceJoinState.Idle)
        }
        // Whitelisted maar (nu) niet gekoppeld: toch tonen, zodat je ze kunt verwijderen.
        val missing = cfg.whitelist.filter { w -> devices.none { it.address.equals(w.address, true) } }
            .map { DeviceRow(it.address, it.name, null, true, states[it.address] ?: DeviceJoinState.Idle) }
        bonded + missing
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _scan = MutableStateFlow(ScanState())
    val scan: StateFlow<ScanState> = _scan.asStateFlow()
    private var scanJob: Job? = null

    private val _controllerStatus = MutableStateFlow<ControllerAvailability>(ControllerAvailability.Ready)
    val controllerStatus: StateFlow<ControllerAvailability> = _controllerStatus.asStateFlow()

    /** Aanroepen bij onResume en na permissiewijzigingen. */
    fun onResume() {
        c.headsets.start()
        c.headsets.refresh()
        _controllerStatus.value = c.controller.availability()
    }

    fun setWhitelisted(row: DeviceRow, whitelisted: Boolean) = viewModelScope.launch {
        c.settings.setWhitelisted(row.address, row.name, whitelisted)
        EventLog.info("Whitelist", "${row.name} ${if (whitelisted) "toegevoegd" else "verwijderd"}")
    }

    fun joinNow(address: String) = c.coordinator.requestJoin(address, JoinTrigger.MANUAL)

    @SuppressLint("MissingPermission") // UI start de scan pas na verleende BLUETOOTH_SCAN
    fun startScan() {
        scanJob?.cancel()
        _scan.value = ScanState(scanning = true)
        EventLog.info("Scan", "Zoeken naar Auracast-uitzendingen (15 s)")
        scanJob = viewModelScope.launch {
            withTimeoutOrNull(SCAN_DURATION_MS) {
                c.scanner.scan()
                    .catch { e -> _scan.update { it.copy(error = e.message) } }
                    .collect { found ->
                        _scan.update { s ->
                            val others = s.results.filterNot { it.identityKey == found.identityKey }
                            s.copy(results = (others + found).sortedBy { it.name.lowercase() })
                        }
                    }
            }
            _scan.update { it.copy(scanning = false) }
            EventLog.info("Scan", "Klaar: ${_scan.value.results.size} uitzending(en) gevonden")
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        _scan.update { it.copy(scanning = false) }
    }

    fun selectBroadcast(b: AuracastBroadcast, password: String?) = viewModelScope.launch {
        val withCode = if (!password.isNullOrEmpty()) b.copy(broadcastCode = password, encrypted = true) else b
        c.settings.setPreferredBroadcast(withCode)
        EventLog.success("Uitzending", "Voorkeursuitzending: '${b.name}' (id ${b.broadcastIdHex ?: "?"})")
    }

    /** @return foutmelding, of null bij succes. */
    fun setBroadcastFromUri(text: String): String? = try {
        val b = BroadcastQrCodec.decode(text)
        selectBroadcast(b, null)
        null
    } catch (e: IllegalArgumentException) {
        e.message ?: "Ongeldige URI"
    }

    fun clearBroadcast() = viewModelScope.launch {
        c.settings.setPreferredBroadcast(null)
        EventLog.info("Uitzending", "Voorkeursuitzending gewist")
    }

    fun setAutoConnect(enabled: Boolean) = viewModelScope.launch { c.settings.setAutoConnect(enabled) }
    fun setShield(enabled: Boolean) = viewModelScope.launch { c.settings.setShield(enabled) }
    fun setReturnToApp(enabled: Boolean) = viewModelScope.launch { c.settings.setReturnToApp(enabled) }
    fun clearLog() = EventLog.clear()

    private companion object {
        const val SCAN_DURATION_MS = 15_000L
    }
}
