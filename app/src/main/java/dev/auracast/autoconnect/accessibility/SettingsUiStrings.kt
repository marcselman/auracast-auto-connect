package dev.auracast.autoconnect.accessibility

/**
 * Teksten en view-id's uit AOSP Settings (packages/apps/Settings), gebruikt als
 * herkenningspunten. View-id's hebben voorrang; teksten zijn de fallback en dekken
 * Engels en Nederlands. Bron: res/values(-nl)/strings.xml en
 * AudioStreamsDialogFragment.java in AOSP.
 *
 * AANNAME: de Pixel-build van Instellingen gebruikt dezelfde id's en teksten als AOSP.
 * Moet op het toestel bevestigd worden (zie testplan, stap 3).
 */
object SettingsUiStrings {
    const val SETTINGS_PACKAGE = "com.android.settings"

    /** Exported activity in AOSP Settings, zonder permissie (AudioStreamConfirmDialogActivity). */
    const val ACTION_AUDIO_STREAM_DIALOG = "android.settings.AUDIO_STREAM_DIALOG"
    /** Extra met de Auracast-URI (AudioStreamsDashboardFragment.KEY_BROADCAST_METADATA). */
    const val EXTRA_BROADCAST_METADATA = "key_broadcast_metadata"

    const val ID_DIALOG_TITLE = "$SETTINGS_PACKAGE:id/dialog_title"
    const val ID_DIALOG_SUBTITLE = "$SETTINGS_PACKAGE:id/dialog_subtitle"
    const val ID_DIALOG_SUBTITLE_2 = "$SETTINGS_PACKAGE:id/dialog_subtitle_2"
    const val ID_LEFT_BUTTON = "$SETTINGS_PACKAGE:id/left_button"
    const val ID_RIGHT_BUTTON = "$SETTINGS_PACKAGE:id/right_button"
    /** Pixel (Android 17, dec 2026): de dialoog is een AlertDialog met standaard-knoppen. */
    const val ID_POSITIVE_BUTTON = "android:id/button1"
    const val ID_NEGATIVE_BUTTON = "android:id/button2"

    val LISTEN_DIALOG_TITLE = listOf("Listen to audio stream", "Naar audiostream luisteren")
    val CANNOT_LISTEN_TITLE = listOf("Can't listen to audio stream", "Kan de audiostream niet beluisteren")
    val LISTEN_BUTTON = listOf("Listen", "Luisteren")

    val LISTENING_NOW = listOf("Listening now", "Nu luisteren")
    /**
     * Tussenstanden: nog niet klaar. Let op: op de Pixel toont een stream die speelt
     * NIET "Nu luisteren" maar de programma-info van de zender (bij de JBL "PBP DEMO").
     */
    val CONNECTING = listOf("Connecting…", "Connecting...", "Verbinden…", "Verbinden...")
    val PAUSED = listOf("Paused by host", "Onderbroken door host")
    val FAILED = listOf(
        "Can't connect. Try again.", "Kan geen verbinding maken. Probeer het opnieuw.",
        "Check password and try again", "Check het wachtwoord en probeer het opnieuw",
    )
}
