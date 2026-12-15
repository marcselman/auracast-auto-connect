package dev.auracast.autoconnect.broadcast

/**
 * Pure parsing van de LE Audio advertising-velden die een gewone app via de publieke
 * scan-API (ScanRecord) te zien krijgt. Gescheiden van Android-klassen voor unit-tests.
 */
object AdvertisementParser {
    /** Broadcast Audio Announcement Service UUID. */
    const val UUID_BROADCAST_AUDIO_ANNOUNCEMENT = 0x1852
    /** Public Broadcast Announcement Service UUID (Auracast / PBP). */
    const val UUID_PUBLIC_BROADCAST_ANNOUNCEMENT = 0x1856
    /** AD-type "Broadcast Name". */
    const val AD_TYPE_BROADCAST_NAME = 0x30

    /** Broadcast_ID: 3 bytes little endian. */
    fun parseBroadcastId(serviceData: ByteArray?): Int? {
        if (serviceData == null || serviceData.size < 3) return null
        return (serviceData[0].toInt() and 0xFF) or
            ((serviceData[1].toInt() and 0xFF) shl 8) or
            ((serviceData[2].toInt() and 0xFF) shl 16)
    }

    data class PublicBroadcastFeatures(
        val encrypted: Boolean,
        val standardQuality: Boolean,
        val highQuality: Boolean,
    )

    /** Eerste byte van de PBA-servicedata: bit0 encryptie, bit1 SQ, bit2 HQ. */
    fun parsePublicBroadcastFeatures(serviceData: ByteArray?): PublicBroadcastFeatures? {
        if (serviceData == null || serviceData.isEmpty()) return null
        val f = serviceData[0].toInt()
        return PublicBroadcastFeatures(
            encrypted = f and 0x01 != 0,
            standardQuality = f and 0x02 != 0,
            highQuality = f and 0x04 != 0,
        )
    }

    fun parseBroadcastName(raw: ByteArray?): String? =
        raw?.takeIf { it.isNotEmpty() }?.toString(Charsets.UTF_8)?.trimEnd('\u0000')?.takeIf { it.isNotBlank() }
}
