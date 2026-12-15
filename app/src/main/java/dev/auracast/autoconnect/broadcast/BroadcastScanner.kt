package dev.auracast.autoconnect.broadcast

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Zoekt Auracast-uitzendingen met de gewone, publieke BLE-scan-API.
 *
 * Bewezen: een broadcast source zendt extended advertisements uit met service data
 * 0x1852 (Broadcast_ID), meestal 0x1856 (Public Broadcast) en AD-type 0x30 (naam).
 * ScanResult geeft ook Advertising SID en PA-interval. Daarmee kunnen we zonder
 * systeemrechten een complete Auracast-URI opbouwen.
 *
 * Aanname (testen op de Pixel): de JBL Smart Tx zet de naam in AD 0x30.
 *
 * De scan loopt alleen zolang de flow verzameld wordt (de UI stopt hem na ~15 s).
 */
class BroadcastScanner(private val context: Context) {

    @RequiresPermission(Manifest.permission.BLUETOOTH_SCAN)
    fun scan(): Flow<AuracastBroadcast> = callbackFlow {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null) {
            close(IllegalStateException("Bluetooth staat uit of is niet beschikbaar"))
            return@callbackFlow
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                toBroadcast(result)?.let { trySend(it) }
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { r -> toBroadcast(r)?.let { trySend(it) } }
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("BLE-scan mislukt (foutcode $errorCode)"))
            }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            // Auracast gebruikt extended advertising; legacy-only zou niets vinden.
            .setLegacy(false)
            .setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
            .build()
        // Geen ScanFilter: we parsen zelf, en de scan is kort en door de gebruiker gestart.
        scanner.startScan(null, settings, callback)
        awaitClose {
            @SuppressLint("MissingPermission")
            try {
                scanner.stopScan(callback)
            } catch (_: Exception) {
                // Bluetooth kan intussen uit zijn gezet.
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun toBroadcast(result: ScanResult): AuracastBroadcast? {
        val record = result.scanRecord ?: return null
        val baa = record.getServiceData(uuid16(AdvertisementParser.UUID_BROADCAST_AUDIO_ANNOUNCEMENT))
            ?: return null
        val broadcastId = AdvertisementParser.parseBroadcastId(baa)
        val pba = AdvertisementParser.parsePublicBroadcastFeatures(
            record.getServiceData(uuid16(AdvertisementParser.UUID_PUBLIC_BROADCAST_ANNOUNCEMENT))
        )
        val name = AdvertisementParser.parseBroadcastName(
            record.advertisingDataMap[AdvertisementParser.AD_TYPE_BROADCAST_NAME]
        ) ?: record.deviceName ?: result.device.name ?: return null

        return AuracastBroadcast(
            name = name,
            address = result.device.address,
            addressType = result.device.addressType,
            broadcastId = broadcastId,
            advertisingSid = result.advertisingSid.takeIf { it != ScanResult.SID_NOT_PRESENT },
            paInterval = result.periodicAdvertisingInterval
                .takeIf { it != ScanResult.PERIODIC_INTERVAL_NOT_PRESENT && it > 0 },
            encrypted = pba?.encrypted ?: false,
            standardQuality = pba?.standardQuality ?: false,
            highQuality = pba?.highQuality ?: false,
        )
    }

    private fun uuid16(short: Int): ParcelUuid =
        ParcelUuid.fromString("0000%04X-0000-1000-8000-00805F9B34FB".format(short))
}
