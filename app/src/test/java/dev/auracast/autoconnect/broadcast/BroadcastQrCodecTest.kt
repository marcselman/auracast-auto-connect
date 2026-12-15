package dev.auracast.autoconnect.broadcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastQrCodecTest {

    private val jbl = AuracastBroadcast(
        name = "JBL Smart Tx",
        address = "C0:FF:EE:12:34:56",
        addressType = 1,
        broadcastId = 0xA1B2C3,
        advertisingSid = 1,
        paInterval = 0x48,
        standardQuality = true,
    )

    @Test
    fun encodeProducesSettingsCompatibleUri() {
        val uri = BroadcastQrCodec.encode(jbl)
        assertEquals(
            "BLUETOOTH:UUID:184F;BN:SkJMIFNtYXJ0IFR4;AT:1;AD:C0FFEE123456;BI:A1B2C3;SQ:1;AS:1;PI:48;;",
            uri,
        )
    }

    @Test
    fun roundTrip() {
        assertEquals(jbl, BroadcastQrCodec.decode(BroadcastQrCodec.encode(jbl)))
    }

    @Test
    fun roundTripWithBroadcastCode() {
        val enc = jbl.copy(encrypted = true, broadcastCode = "geheim123")
        assertEquals(enc, BroadcastQrCodec.decode(BroadcastQrCodec.encode(enc)))
    }

    @Test
    fun decodeMinimalUriWithOnlyName() {
        val b = BroadcastQrCodec.decode("BLUETOOTH:UUID:184F;BN:SkJMIFNtYXJ0IFR4;;")
        assertEquals("JBL Smart Tx", b.name)
        assertNull(b.address)
        assertNull(b.broadcastId)
    }

    @Test
    fun decodeRejectsMissingName() {
        val e = runCatching { BroadcastQrCodec.decode("BLUETOOTH:UUID:184F;BI:1;;") }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
    }

    @Test
    fun decodeRejectsOtherScheme() {
        val e = runCatching { BroadcastQrCodec.decode("WIFI:S:foo;;") }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
    }

    @Test
    fun parsesBroadcastIdLittleEndian() {
        assertEquals(0xA1B2C3, AdvertisementParser.parseBroadcastId(byteArrayOf(0xC3.toByte(), 0xB2.toByte(), 0xA1.toByte())))
        assertNull(AdvertisementParser.parseBroadcastId(byteArrayOf(1, 2)))
    }

    @Test
    fun parsesPublicBroadcastFeatures() {
        val f = AdvertisementParser.parsePublicBroadcastFeatures(byteArrayOf(0x03, 0x00))!!
        assertTrue(f.encrypted)
        assertTrue(f.standardQuality)
        assertEquals(false, f.highQuality)
    }
}
