package dev.auracast.autoconnect.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothLeAudio
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.ParcelUuid
import dev.auracast.autoconnect.log.EventLog
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Discovery van gekoppelde en verbonden apparaten, uitsluitend met publieke API's:
 * - BluetoothAdapter.getBondedDevices()
 * - profielproxy's (LE_AUDIO, A2DP, HEADSET) -> getConnectedDevices()
 * - broadcasts bij verbindingswijzigingen (geen polling, geen scans).
 *
 * Fase 3 gebruikt [connectionEvents] als trigger.
 */
class HeadsetRepository(private val context: Context) {

    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? = manager?.adapter
    private val proxies = ConcurrentHashMap<Int, BluetoothProfile>()

    private val _devices = MutableStateFlow<List<HeadsetDevice>>(emptyList())
    val devices: StateFlow<List<HeadsetDevice>> = _devices.asStateFlow()

    private val _bluetoothEnabled = MutableStateFlow(adapter?.isEnabled == true)
    val bluetoothEnabled: StateFlow<Boolean> = _bluetoothEnabled.asStateFlow()

    /** "Apparaat (adres) is zojuist via LE Audio verbonden": de trigger voor fase 3. */
    private val _leAudioConnectedEvents = MutableSharedFlow<String>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val leAudioConnectedEvents: SharedFlow<String> = _leAudioConnectedEvents.asSharedFlow()

    private var started = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                _bluetoothEnabled.value = adapter?.isEnabled == true
            }
            if (intent.action == BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED &&
                intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_CONNECTED
            ) {
                val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (device != null) {
                    EventLog.info("Bluetooth", "LE Audio verbonden: ${device.address}")
                    refresh()
                    _leAudioConnectedEvents.tryEmit(device.address)
                }
            }
            refresh()
        }
    }

    fun hasConnectPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Idempotent; aanroepen zodra BLUETOOTH_CONNECT is verleend. */
    fun start() {
        if (started || adapter == null || !hasConnectPermission()) {
            refresh()
            return
        }
        started = true
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
            addAction(BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        listOf(BluetoothProfile.LE_AUDIO, BluetoothProfile.A2DP, BluetoothProfile.HEADSET).forEach { profile ->
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                    proxies[p] = proxy
                    refresh()
                }

                override fun onServiceDisconnected(p: Int) {
                    proxies.remove(p)
                    refresh()
                }
            }, profile)
        }
        refresh()
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        _bluetoothEnabled.value = adapter?.isEnabled == true
        if (adapter == null || !hasConnectPermission() || !adapter.isEnabled) {
            _devices.value = emptyList()
            return
        }
        val le = connectedAddresses(BluetoothProfile.LE_AUDIO)
        val classic = connectedAddresses(BluetoothProfile.A2DP) + connectedAddresses(BluetoothProfile.HEADSET)
        _devices.value = adapter.bondedDevices.orEmpty()
            .map { d ->
                val uuids = d.uuids.orEmpty().toSet()
                HeadsetDevice(
                    address = d.address,
                    name = d.alias ?: d.name ?: d.address,
                    leAudioConnected = d.address in le,
                    classicConnected = d.address in classic,
                    supportsBroadcastSink = BASS in uuids,
                    supportsLeAudio = PACS in uuids || ASCS in uuids,
                )
            }
            .sortedWith(compareByDescending<HeadsetDevice> { it.connected }.thenBy { it.name.lowercase() })
    }

    fun find(address: String): HeadsetDevice? = _devices.value.firstOrNull { it.address == address }

    @SuppressLint("MissingPermission")
    private fun connectedAddresses(profile: Int): Set<String> =
        try {
            proxies[profile]?.connectedDevices.orEmpty().map { it.address }.toSet()
        } catch (_: SecurityException) {
            emptySet()
        }

    private companion object {
        fun uuid16(v: Int): ParcelUuid = ParcelUuid.fromString("0000%04X-0000-1000-8000-00805F9B34FB".format(v))
        val BASS = uuid16(0x184F)
        val PACS = uuid16(0x1850)
        val ASCS = uuid16(0x184E)
    }
}
