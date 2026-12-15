package dev.auracast.autoconnect.automation

import android.content.Context
import android.content.Intent
import dev.auracast.autoconnect.accessibility.AccessibilityBridge
import dev.auracast.autoconnect.accessibility.ForegroundTracker
import dev.auracast.autoconnect.accessibility.ShieldOverlay
import dev.auracast.autoconnect.auracast.AuracastConnectionController
import dev.auracast.autoconnect.auracast.ControllerAvailability
import dev.auracast.autoconnect.auracast.JoinResult
import dev.auracast.autoconnect.bluetooth.HeadsetRepository
import dev.auracast.autoconnect.data.SettingsRepository
import dev.auracast.autoconnect.log.EventLog
import dev.auracast.autoconnect.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

enum class JoinTrigger { MANUAL, AUTOMATIC }

sealed interface DeviceJoinState {
    data object Idle : DeviceJoinState
    data object Running : DeviceJoinState
    data class Done(val result: JoinResult, val at: Long) : DeviceJoinState
}

/**
 * Bewaakt de regels rond elke koppelpoging, los van hóe er gekoppeld wordt:
 * - alleen apparaten op de whitelist;
 * - alleen de expliciet geconfigureerde uitzending;
 * - nooit twee pogingen tegelijk (één Mutex voor de hele app, want er is maar één UI);
 * - per apparaat een korte cooldown tegen dubbele triggers (fase 3).
 */
class JoinCoordinator(
    private val context: Context,
    private val settings: SettingsRepository,
    private val headsets: HeadsetRepository,
    private val controller: AuracastConnectionController,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val lastAttempt = mutableMapOf<String, Long>()

    private val _states = MutableStateFlow<Map<String, DeviceJoinState>>(emptyMap())
    val states: StateFlow<Map<String, DeviceJoinState>> = _states.asStateFlow()

    fun requestJoin(address: String, trigger: JoinTrigger) {
        scope.launch { join(address, trigger) }
    }

    suspend fun join(address: String, trigger: JoinTrigger, ignoreCooldown: Boolean = false): JoinResult {
        val src = if (trigger == JoinTrigger.MANUAL) "Handmatig" else "Automatisch"
        val cfg = settings.settings.first()

        if (!cfg.isWhitelisted(address)) {
            return fail(address, src, JoinResult.Failure("controle", "$address staat niet op de whitelist; niets gedaan"))
        }
        val broadcast = cfg.preferredBroadcast
            ?: return fail(address, src, JoinResult.Failure("controle", "Geen voorkeursuitzending ingesteld"))

        headsets.refresh()
        val headset = headsets.find(address)
            ?: return fail(address, src, JoinResult.Failure("controle", "Apparaat $address is niet (meer) gekoppeld"))
        if (!headset.leAudioConnected) {
            return fail(
                address, src,
                JoinResult.Failure("controle", "${headset.name} is niet via LE Audio verbonden (Auracast-assistentie vereist LE Audio)"),
            )
        }
        val otherLe = headsets.devices.value.count { it.leAudioConnected && it.address != address }
        if (otherLe > 0) {
            EventLog.warn(src, "Er zijn nog $otherLe andere LE Audio-apparaten verbonden; Instellingen kiest zelf het doelapparaat")
        }

        when (val a = controller.availability()) {
            is ControllerAvailability.NotReady ->
                return fail(address, src, JoinResult.Failure("controle", a.reason))
            ControllerAvailability.Ready -> Unit
        }

        if (trigger == JoinTrigger.AUTOMATIC && !ignoreCooldown) {
            val last = lastAttempt[address]
            if (last != null && System.currentTimeMillis() - last < AUTO_COOLDOWN_MS) {
                EventLog.info(src, "${headset.name}: overgeslagen, vorige poging < ${AUTO_COOLDOWN_MS / 1000} s geleden")
                return JoinResult.Failure("controle", COOLDOWN)
            }
        }

        if (!mutex.tryLock()) {
            EventLog.warn(src, "${headset.name}: er loopt al een koppelactie; deze aanvraag wordt genegeerd")
            return JoinResult.Failure("controle", BUSY)
        }
        try {
            lastAttempt[address] = System.currentTimeMillis()
            _states.update { it + (address to DeviceJoinState.Running) }
            EventLog.info(src, "${headset.name} → '${broadcast.name}' via ${controller.name}")
            val service = AccessibilityBridge.service.value
            val previous = service?.let { runCatching { ForegroundTracker.currentPackage(it) }.getOrNull() }
            val shield = if (cfg.shieldDuringJoin && service != null) ShieldOverlay(service) else null
            if (shield != null) {
                withContext(Dispatchers.Main) {
                    runCatching { shield.show("${headset.name} koppelen aan ${broadcast.name}…") }
                        .onFailure { EventLog.warn(src, "Afschermlaag tonen mislukt: ${it.message}") }
                }
            }
            var result: JoinResult = JoinResult.Failure("onverwacht", "geen resultaat")
            try {
                result = try {
                    controller.join(headset, broadcast)
                } catch (e: Exception) {
                    JoinResult.Failure("onverwacht", e.message ?: e.javaClass.simpleName)
                }
                report(src, headset.name, result)
                _states.update { it + (address to DeviceJoinState.Done(result, System.currentTimeMillis())) }
                if (result is JoinResult.Success && cfg.returnAfterJoin) {
                    returnToPrevious(previous)
                    // Laat de terugkeer-animatie onder de laag afronden: geen flits van Instellingen.
                    if (shield != null) delay(SHIELD_LINGER_MS)
                }
            } finally {
                // Bij een fout/onbevestigd blijft Instellingen zichtbaar, zodat je ziet wat er is.
                shield?.let { withContext(NonCancellable + Dispatchers.Main) { it.hide() } }
            }
            return result
        } finally {
            mutex.unlock()
        }
    }

    private fun fail(address: String, src: String, r: JoinResult.Failure): JoinResult {
        EventLog.error(src, r.reason)
        _states.update { it + (address to DeviceJoinState.Done(r, System.currentTimeMillis())) }
        return r
    }

    private fun report(src: String, device: String, r: JoinResult) = when (r) {
        is JoinResult.Success -> EventLog.success(src, "$device: ${r.detail}")
        is JoinResult.Unconfirmed -> EventLog.warn(src, "$device: ${r.detail}")
        is JoinResult.Failure -> EventLog.error(src, "$device: mislukt bij '${r.step}': ${r.reason}")
    }

    private suspend fun returnToPrevious(previous: String?) = withContext(Dispatchers.Main) {
        // Starten vanuit de gebonden accessibility service valt onder de BAL-uitzondering.
        val starter: Context = AccessibilityBridge.service.value ?: context
        runCatching {
            if (previous == context.packageName) {
                starter.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                )
            } else {
                ForegroundTracker.returnTo(context, starter, previous)
            }
            EventLog.info("Automatisering", "Terug naar ${previous ?: "startscherm"}")
        }.onFailure { EventLog.warn("Automatisering", "Terugkeren mislukt: ${it.message}") }
    }

    companion object {
        /** Dubbele verbindingsevents binnen dit venster negeren (koptelefoon die snel herstart mag wel). */
        private const val AUTO_COOLDOWN_MS = 15_000L
        const val COOLDOWN = "cooldown"
        const val BUSY = "Er loopt al een koppelactie"
        private const val SHIELD_LINGER_MS = 600L
    }
}
