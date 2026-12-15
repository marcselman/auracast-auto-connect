package dev.auracast.autoconnect.automation

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import dev.auracast.autoconnect.auracast.JoinResult
import dev.auracast.autoconnect.bluetooth.HeadsetRepository
import dev.auracast.autoconnect.data.SettingsRepository
import dev.auracast.autoconnect.log.EventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fase 3: koppelt automatisch zodra een whitelisted koptelefoon via LE Audio verbindt.
 *
 * - Event-gedreven (BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED), geen scans of polling.
 * - Draait in het app-proces dat door de gebonden AccessibilityService in leven blijft,
 *   dus ook als de app zelf niet open staat.
 * - Telefoon vergrendeld? Dan wachten we (max. [UNLOCK_WAIT_MS]) op ontgrendelen,
 *   want Instellingen opent niet boven het vergrendelscherm.
 * - Eén herkansing: vlak na het verbinden is de LE Audio-assistent soms nog niet klaar.
 * - Dubbele/gelijktijdige pogingen voorkomt de [JoinCoordinator] (cooldown + Mutex).
 */
class AutoJoinTrigger(
    private val context: Context,
    private val settings: SettingsRepository,
    private val headsets: HeadsetRepository,
    private val coordinator: JoinCoordinator,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    /** Idempotent. */
    fun start() {
        if (job?.isActive == true) return
        headsets.start()
        job = scope.launch {
            headsets.leAudioConnectedEvents.collect { address -> handle(address) }
        }
        EventLog.info(SRC, "Luistert naar verbindende koptelefoons")
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private fun handle(address: String) = scope.launch {
        val cfg = settings.settings.first()
        if (!cfg.autoConnectEnabled) return@launch
        if (!cfg.isWhitelisted(address)) {
            EventLog.info(SRC, "$address verbonden, maar niet op de whitelist: niets gedaan")
            return@launch
        }
        if (cfg.preferredBroadcast == null) {
            EventLog.warn(SRC, "Whitelisted koptelefoon verbonden, maar geen voorkeursuitzending ingesteld")
            return@launch
        }
        // Laat de stack de LE Audio-profielen (incl. broadcast-assistent) afronden.
        delay(SETTLE_DELAY_MS)

        if (!isReady()) {
            EventLog.info(SRC, "Scherm uit of vergrendeld (${deviceState()}): wacht max. ${UNLOCK_WAIT_MS / 60_000} min op ontgrendelen")
            if (!awaitUnlock()) {
                EventLog.warn(SRC, "Niet ontgrendeld binnen ${UNLOCK_WAIT_MS / 60_000} min: automatische koppeling overgeslagen")
                return@launch
            }
            EventLog.info(SRC, "Ontgrendeld (${deviceState()}): koppelen start")
            delay(UNLOCK_SETTLE_MS)
        }

        val first = coordinator.join(address, JoinTrigger.AUTOMATIC)
        if (needsRetry(first)) {
            if (!isReady()) {
                EventLog.info(SRC, "Scherm ging uit/op slot tijdens koppelen: wacht op ontgrendelen voor herkansing")
                if (!awaitUnlock()) return@launch
                delay(UNLOCK_SETTLE_MS)
            } else {
                EventLog.info(SRC, "Herkansing over ${RETRY_DELAY_MS / 1000} s")
                delay(RETRY_DELAY_MS)
            }
            coordinator.join(address, JoinTrigger.AUTOMATIC, ignoreCooldown = true)
        }
    }

    private fun needsRetry(r: JoinResult) = when (r) {
        is JoinResult.Success -> false
        is JoinResult.Unconfirmed -> true
        // Controles (whitelist, cooldown, bezig, niet verbonden) niet herhalen.
        is JoinResult.Failure -> r.step != "controle"
    }

    /**
     * Klaar om Instellingen te tonen: scherm aan én niet vergrendeld. Alleen
     * isKeyguardLocked is niet genoeg: kort na scherm-uit (vergrendel-vertraging)
     * is de keyguard nog niet actief terwijl het scherm al uit is.
     */
    private fun isReady(): Boolean {
        val interactive = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        return interactive && !locked
    }

    private fun deviceState(): String {
        val interactive = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        return "scherm ${if (interactive) "aan" else "uit"}, ${if (locked) "vergrendeld" else "ontgrendeld"}"
    }

    /**
     * Wacht tot [isReady]. Reageert direct op USER_PRESENT/SCREEN_ON en controleert
     * daarnaast elke [UNLOCK_POLL_MS] ms, voor het geval een broadcast niet aankomt
     * (bv. ontgrendelen via gezicht/Smart Lock zonder USER_PRESENT). Begrensd tot 5 min.
     */
    private suspend fun awaitUnlock(): Boolean = withTimeoutOrNull(UNLOCK_WAIT_MS) {
        val signals = Channel<Unit>(Channel.CONFLATED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { signals.trySend(Unit) }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        try {
            while (!isReady()) {
                withTimeoutOrNull(UNLOCK_POLL_MS) { signals.receive() }
            }
        } finally {
            context.unregisterReceiver(receiver)
        }
        true
    } ?: false

    private companion object {
        const val SRC = "Automatisch"
        const val SETTLE_DELAY_MS = 2_500L
        const val UNLOCK_WAIT_MS = 5 * 60_000L
        const val UNLOCK_SETTLE_MS = 1_000L
        const val UNLOCK_POLL_MS = 2_000L
        const val RETRY_DELAY_MS = 5_000L
    }
}
