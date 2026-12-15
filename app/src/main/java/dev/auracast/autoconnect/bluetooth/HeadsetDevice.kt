package dev.auracast.autoconnect.bluetooth

/** Een gekoppeld Bluetooth-apparaat zoals de app het ziet. */
data class HeadsetDevice(
    val address: String,
    val name: String,
    /** Via het LE Audio-profiel verbonden: voorwaarde voor Auracast-assistentie. */
    val leAudioConnected: Boolean,
    /** Via klassieke audio (A2DP/HFP) verbonden. */
    val classicConnected: Boolean,
    /** Adverteert de Broadcast Audio Scan Service (0x184F) => kan Auracast-ontvanger zijn. */
    val supportsBroadcastSink: Boolean,
    /** Adverteert LE Audio (PACS 0x1850 of ASCS 0x184E). */
    val supportsLeAudio: Boolean,
) {
    val connected: Boolean get() = leAudioConnected || classicConnected
}
