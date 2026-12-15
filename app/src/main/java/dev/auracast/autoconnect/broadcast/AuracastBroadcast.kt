package dev.auracast.autoconnect.broadcast

/**
 * Wat we van een Auracast-uitzending weten. Dit is een app-eigen model en dus
 * bewust géén android.bluetooth.BluetoothLeBroadcastMetadata: die klasse kan een
 * gewone app wel construeren, maar niet aan addSource() geven (dat is @SystemApi).
 *
 * Alleen [name] is verplicht; de rest maakt het voor Instellingen makkelijker en
 * eenduidiger om precies deze bron te vinden.
 */
data class AuracastBroadcast(
    /** Broadcast Name (AD-type 0x30), bv. "JBL Smart Tx". */
    val name: String,
    /** Adres van de adverteerder, "AA:BB:CC:DD:EE:FF". */
    val address: String? = null,
    /** 0 = public, 1 = random (BluetoothDevice.ADDRESS_TYPE_*). */
    val addressType: Int? = null,
    /** 24-bits Broadcast_ID uit de Broadcast Audio Announcement (0x1852). */
    val broadcastId: Int? = null,
    /** Advertising SID van de extended advertising set. */
    val advertisingSid: Int? = null,
    /** Periodic advertising interval (eenheden van 1,25 ms). */
    val paInterval: Int? = null,
    /** Public Broadcast Announcement: encryptie-bit. */
    val encrypted: Boolean = false,
    val standardQuality: Boolean = false,
    val highQuality: Boolean = false,
    /** Broadcast Code (wachtwoord) als UTF-8 tekst, alleen bij versleutelde uitzendingen. */
    val broadcastCode: String? = null,
) {
    /** Sleutel om dezelfde uitzending te herkennen tussen scans. */
    val identityKey: String
        get() = broadcastId?.let { "id:%06X".format(it) } ?: "name:$name"

    val broadcastIdHex: String?
        get() = broadcastId?.let { "%06X".format(it) }
}
