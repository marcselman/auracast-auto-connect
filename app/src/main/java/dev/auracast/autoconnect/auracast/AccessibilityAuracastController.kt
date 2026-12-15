package dev.auracast.autoconnect.auracast

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.auracast.autoconnect.accessibility.AccessibilityBridge
import dev.auracast.autoconnect.accessibility.SettingsUiDriver
import dev.auracast.autoconnect.accessibility.SettingsUiStrings as S
import dev.auracast.autoconnect.bluetooth.HeadsetDevice
import dev.auracast.autoconnect.broadcast.AuracastBroadcast
import dev.auracast.autoconnect.broadcast.BroadcastQrCodec
import dev.auracast.autoconnect.log.EventLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Auracast-koppeling via de bestaande Android-UI, zonder verborgen API's.
 *
 * In plaats van door vijf schermen te navigeren (Instellingen > Verbonden apparaten >
 * ... > Een audiostream zoeken > lijst), gebruiken we hetzelfde instappunt als de
 * camera/QR-flow van Android: de exported activity `android.settings.AUDIO_STREAM_DIALOG`
 * met de Auracast-URI als extra. Instellingen toont dan één dialoog
 * "Naar audiostream luisteren - <naam> - [Annuleren] [Luisteren]". Na "Luisteren"
 * opent Instellingen zelf de audiostream-pagina, wacht tot de bron gevonden is en
 * roept intern BluetoothLeBroadcastAssistant.addSource() aan (als systeem-app).
 *
 * De AccessibilityService hoeft dus alleen:
 *  1. te controleren dat de dialoog over ónze uitzending gaat,
 *  2. op "Luisteren" te tikken,
 *  3. te wachten tot de stream op "Nu luisteren" staat.
 */
class AccessibilityAuracastController(private val context: Context) : AuracastConnectionController {

    private companion object {
        /** Zo lang moet een niet-tussenstand-samenvatting stabiel zijn om als 'actief' te gelden. */
        const val SETTLE_MS = 1_500L
    }

    override val name = "Toegankelijkheid"

    override fun availability(): ControllerAvailability {
        if (AccessibilityBridge.service.value == null) {
            return ControllerAvailability.NotReady(
                "Toegankelijkheidsservice staat uit",
                SetupAction.ENABLE_ACCESSIBILITY_SERVICE,
            )
        }
        if (resolveDialog() == null) {
            return ControllerAvailability.NotReady(
                "Instellingen biedt geen Auracast-dialoog (${S.ACTION_AUDIO_STREAM_DIALOG}) op deze Android-versie",
            )
        }
        return ControllerAvailability.Ready
    }

    override suspend fun join(headset: HeadsetDevice, broadcast: AuracastBroadcast): JoinResult {
        val service = AccessibilityBridge.service.value
            ?: return JoinResult.Failure("voorbereiding", "Toegankelijkheidsservice staat uit")
        val driver = SettingsUiDriver(service)
        val uri = BroadcastQrCodec.encode(broadcast)

        // Stap 1: dialoog openen
        val intent = dialogIntent(uri)
        if (resolveDialog() == null) {
            return JoinResult.Failure("dialoog openen", "Activity ${S.ACTION_AUDIO_STREAM_DIALOG} niet gevonden in Instellingen")
        }
        EventLog.info(name, "Stap 1: Auracast-dialoog van Instellingen openen voor '${broadcast.name}'")
        try {
            withContext(Dispatchers.Main) { service.startActivity(intent) }
        } catch (e: Exception) {
            return JoinResult.Failure("dialoog openen", "startActivity mislukt: ${e.message}")
        }

        // Stap 2: wachten op de dialoog en controleren waar hij over gaat
        val dialog = driver.awaitCondition(timeoutMs = 8_000) { readDialog(driver) }
            ?: return JoinResult.Failure("dialoog", "Dialoog verscheen niet binnen 8 s (scherm vergrendeld of UI gewijzigd?)")

        if (dialog.title != null && S.CANNOT_LISTEN_TITLE.any { it.equals(dialog.title, true) }) {
            dialog.button?.let { driver.click(it) }
            return JoinResult.Failure(
                "dialoog",
                "Instellingen meldt '${dialog.title}': ${dialog.subtitles.joinToString(" / ")}. " +
                    "Is de koptelefoon via LE Audio verbonden?",
            )
        }
        val buttonOk = dialog.buttonText != null && S.LISTEN_BUTTON.any { it.equals(dialog.buttonText, true) }
        if (!buttonOk) {
            return JoinResult.Failure("dialoog", "Onverwachte dialoog: titel='${dialog.title}', knop='${dialog.buttonText}'. Niets aangeklikt.")
        }
        // Veiligheidscontrole: nooit op Luisteren tikken voor een andere uitzending.
        if (dialog.subtitles.none { it.equals(broadcast.name, ignoreCase = true) }) {
            dialog.cancel?.let { driver.click(it) }
            return JoinResult.Failure(
                "dialoog",
                "Dialoog noemt een andere uitzending (${dialog.subtitles.joinToString(" / ")}) dan '${broadcast.name}'. Geannuleerd.",
            )
        }
        dialog.subtitles.firstOrNull { !it.equals(broadcast.name, true) }?.let {
            EventLog.info(name, "Instellingen: $it")
        }
        if (!driver.click(dialog.button!!)) {
            return JoinResult.Failure("dialoog", "Tikken op '${dialog.buttonText}' mislukte")
        }
        EventLog.info(name, "Stap 2: op '${dialog.buttonText}' getikt")

        // Stap 3: wachten tot de stream in Instellingen een eindtoestand heeft.
        // AOSP toont dan "Nu luisteren"; de Pixel toont de programma-info van de zender
        // (bv. "PBP DEMO"). Daarom: expliciete succes-/fouttekst, of een samenvatting die
        // geen tussenstand is en minstens SETTLE_MS onveranderd blijft.
        var loggedConnecting = false
        var lastPaused: String? = null
        var candidate: String? = null
        var candidateSince = 0L
        val outcome = driver.awaitCondition(timeoutMs = 25_000, pollMs = 250) {
            val nameNode = driver.findByExactText(listOf(broadcast.name)) ?: return@awaitCondition null
            val summary = driver.siblingTexts(nameNode, levelsUp = 1)
                .firstOrNull { !it.equals(broadcast.name, true) }.orEmpty()
            fun matches(list: List<String>) = list.any { it.equals(summary, true) }
            when {
                matches(S.LISTENING_NOW) ->
                    JoinResult.Success("Instellingen toont '$summary' voor '${broadcast.name}'")
                matches(S.FAILED) ->
                    JoinResult.Failure("verbinden", "Instellingen meldt: $summary")
                summary.isEmpty() || matches(S.CONNECTING) || matches(S.PAUSED) -> {
                    candidate = null
                    if (matches(S.PAUSED)) lastPaused = summary
                    if (!loggedConnecting && matches(S.CONNECTING)) {
                        loggedConnecting = true
                        EventLog.info(name, "Stap 3: Instellingen is aan het verbinden…")
                    }
                    null
                }
                else -> {
                    val now = System.currentTimeMillis()
                    if (candidate != summary) {
                        candidate = summary
                        candidateSince = now
                        null
                    } else if (now - candidateSince >= SETTLE_MS) {
                        JoinResult.Success(
                            "Stream '${broadcast.name}' actief in Instellingen (status: '$summary')" +
                                if (loggedConnecting) "" else ", luisterde waarschijnlijk al",
                        )
                    } else {
                        null
                    }
                }
            }
        }
        return outcome ?: JoinResult.Unconfirmed(
            if (lastPaused != null) "Stream blijft op '$lastPaused' staan. Staat de tv/JBL aan?"
            else "Geen eindstatus gezien binnen 25 s. Controleer of je geluid hoort; Instellingen blijft open.",
        )
    }

    private data class DialogState(
        val title: String?,
        val subtitles: List<String>,
        val button: android.view.accessibility.AccessibilityNodeInfo?,
        val buttonText: String?,
        val cancel: android.view.accessibility.AccessibilityNodeInfo?,
    )

    private fun readDialog(driver: SettingsUiDriver): DialogState? {
        // Alleen een knop accepteren als er ook een audiostream-dialoogtitel staat;
        // android:id/button1 komt in elke AlertDialog voor.
        val titleNode = driver.findById(S.ID_DIALOG_TITLE) ?: return null
        val button = driver.findById(S.ID_RIGHT_BUTTON) ?: driver.findById(S.ID_POSITIVE_BUTTON)
            ?: driver.findByExactText(S.LISTEN_BUTTON) ?: return null
        val title = titleNode.text?.toString()
        val subtitles = listOfNotNull(
            driver.findById(S.ID_DIALOG_SUBTITLE)?.text?.toString(),
            driver.findById(S.ID_DIALOG_SUBTITLE_2)?.text?.toString(),
        ).map { it.trim() }.filter { it.isNotEmpty() }
        return DialogState(
            title = title?.trim(),
            subtitles = subtitles,
            button = button,
            buttonText = button.text?.toString()?.trim(),
            cancel = driver.findById(S.ID_LEFT_BUTTON) ?: driver.findById(S.ID_NEGATIVE_BUTTON),
        )
    }

    private fun dialogIntent(uri: String) = Intent(S.ACTION_AUDIO_STREAM_DIALOG)
        .setPackage(S.SETTINGS_PACKAGE)
        .putExtra(S.EXTRA_BROADCAST_METADATA, uri)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    private fun resolveDialog() = context.packageManager.resolveActivity(
        Intent(S.ACTION_AUDIO_STREAM_DIALOG).setPackage(S.SETTINGS_PACKAGE),
        PackageManager.ResolveInfoFlags.of(0),
    )
}
