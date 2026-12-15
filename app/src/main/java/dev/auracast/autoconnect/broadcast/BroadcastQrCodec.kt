package dev.auracast.autoconnect.broadcast

import java.util.Base64

/**
 * Leest/schrijft het Bluetooth SIG "Broadcast Audio URI"-formaat
 * (`BLUETOOTH:UUID:184F;BN:...;...;;`) dat ook in Auracast-QR-codes staat.
 *
 * Het formaat en de veldnamen volgen de parser die Android Instellingen zelf gebruikt
 * (SettingsLib BluetoothLeBroadcastMetadataExt): BN (Base64 naam, verplicht), AT, AD
 * (adres zonder dubbele punten), BI (hex), BC (Base64 code), SQ/HQ, AS (hex SID), PI (hex).
 *
 * Pure Kotlin, zodat het met gewone JVM-unit-tests getest kan worden.
 */
object BroadcastQrCodec {
    const val SCHEME = "BLUETOOTH:UUID:184F;"
    private const val SUFFIX = ";;"

    fun encode(b: AuracastBroadcast): String {
        val entries = mutableListOf<Pair<String, String>>()
        entries += "BN" to b64(b.name)
        if (b.address != null && b.addressType != null) {
            entries += "AT" to b.addressType.toString()
            entries += "AD" to b.address.replace(":", "").uppercase()
        }
        b.broadcastId?.let { entries += "BI" to "%X".format(it) }
        b.broadcastCode?.takeIf { it.isNotEmpty() }?.let { entries += "BC" to b64(it) }
        if (b.standardQuality) entries += "SQ" to "1"
        if (b.highQuality) entries += "HQ" to "1"
        b.advertisingSid?.let { entries += "AS" to "%X".format(it) }
        b.paInterval?.let { entries += "PI" to "%X".format(it) }
        return SCHEME + entries.joinToString(";") { "${it.first}:${it.second}" } + SUFFIX
    }

    /** @throws IllegalArgumentException bij een ongeldige of onvolledige string. */
    fun decode(input: String): AuracastBroadcast {
        val trimmed = input.trim()
        require(trimmed.startsWith(SCHEME, ignoreCase = true)) {
            "Geen Auracast-URI: moet beginnen met $SCHEME"
        }
        val body = trimmed.substring(SCHEME.length).removeSuffix(SUFFIX).removeSuffix(";")
        val fields = body.split(';')
            .filter { it.isNotEmpty() }
            .associate { field ->
                val idx = field.indexOf(':')
                if (idx < 0) field to "" else field.substring(0, idx) to field.substring(idx + 1)
            }
        val name = fields["BN"]?.let { unb64(it) }
        require(!name.isNullOrBlank()) { "Veld BN (uitzendingsnaam) ontbreekt" }
        val address = fields["AD"]?.takeIf { it.length == 12 }?.chunked(2)?.joinToString(":")
        val addressType = fields["AT"]?.toIntOrNull()
        require(address == null || addressType != null) { "AD zonder AT is ongeldig" }
        val code = fields["BC"]?.let { unb64(it) }
        return AuracastBroadcast(
            name = name,
            address = address,
            addressType = addressType,
            broadcastId = fields["BI"]?.toIntOrNull(16),
            advertisingSid = fields["AS"]?.toIntOrNull(16),
            paInterval = fields["PI"]?.toIntOrNull(16),
            encrypted = code != null,
            standardQuality = fields["SQ"] == "1",
            highQuality = fields["HQ"] == "1",
            broadcastCode = code,
        )
    }

    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))
    private fun unb64(s: String) = String(Base64.getDecoder().decode(s), Charsets.UTF_8)
}
