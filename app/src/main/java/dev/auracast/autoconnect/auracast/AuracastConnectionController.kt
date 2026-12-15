package dev.auracast.autoconnect.auracast

import dev.auracast.autoconnect.bluetooth.HeadsetDevice
import dev.auracast.autoconnect.broadcast.AuracastBroadcast

/**
 * De enige plek waar "laat deze koptelefoon naar deze uitzending luisteren" gebeurt.
 * De rest van de app kent alleen deze interface, zodat we later een
 * NativeAuracastController (als Android ooit een publieke API biedt) of een
 * ExternalBleAuracastController kunnen inpluggen zonder UI of triggers te wijzigen.
 */
interface AuracastConnectionController {
    /** Korte naam voor logs. */
    val name: String

    /** Kan deze controller nu een poging doen? Zo niet: waarom niet (voor de UI). */
    fun availability(): ControllerAvailability

    /**
     * Laat [headset] aan [broadcast] deelnemen. Mag lang duren (UI-automatisering),
     * wordt nooit gelijktijdig aangeroepen (de JoinCoordinator serialiseert).
     */
    suspend fun join(headset: HeadsetDevice, broadcast: AuracastBroadcast): JoinResult
}

sealed interface ControllerAvailability {
    data object Ready : ControllerAvailability
    data class NotReady(val reason: String, val action: SetupAction? = null) : ControllerAvailability
}

enum class SetupAction { ENABLE_ACCESSIBILITY_SERVICE, GRANT_BLUETOOTH_PERMISSIONS }

sealed interface JoinResult {
    /** De uitzending staat in Instellingen op "Nu luisteren"/"Listening now". */
    data class Success(val detail: String) : JoinResult

    /** De actie is uitgevoerd maar het resultaat kon niet worden bevestigd. */
    data class Unconfirmed(val detail: String) : JoinResult

    data class Failure(val step: String, val reason: String) : JoinResult
}
