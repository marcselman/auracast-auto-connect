package dev.auracast.autoconnect.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.auracast.autoconnect.ui.screens.BroadcastScreen
import dev.auracast.autoconnect.ui.screens.HeadsetsScreen
import dev.auracast.autoconnect.ui.screens.LogScreen
import dev.auracast.autoconnect.ui.theme.AuracastTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AuracastTheme { App(vm) } }
    }
}

private val BT_PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(vm: MainViewModel) {
    val context = LocalContext.current
    fun granted() = BT_PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var permissionsGranted by remember { mutableStateOf(granted()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionsGranted = granted()
        vm.onResume()
    }
    LifecycleResumeEffect(Unit) {
        permissionsGranted = granted()
        vm.onResume()
        onPauseOrDispose { }
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val rows by vm.rows.collectAsStateWithLifecycle()
    val accessibilityOn by vm.accessibilityEnabled.collectAsStateWithLifecycle()
    val btOn by vm.bluetoothEnabled.collectAsStateWithLifecycle()
    val controllerStatus by vm.controllerStatus.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val log by vm.log.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { CenterAlignedTopAppBar(title = { Text("Auracast Auto Connect") }) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Headphones, null) }, label = { Text("Koptelefoons") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.Podcasts, null) }, label = { Text("Uitzending") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("Logboek") })
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (tab) {
            0 -> HeadsetsScreen(
                modifier = modifier,
                permissionsGranted = permissionsGranted,
                bluetoothOn = btOn,
                accessibilityOn = accessibilityOn,
                controllerStatus = controllerStatus,
                settings = settings,
                rows = rows,
                onRequestPermissions = { permissionLauncher.launch(BT_PERMISSIONS) },
                onOpenAccessibilitySettings = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                onToggleWhitelist = vm::setWhitelisted,
                onJoinNow = vm::joinNow,
                onAutoConnectChange = vm::setAutoConnect,
                onReturnToAppChange = vm::setReturnToApp,
                onShieldChange = vm::setShield,
            )
            1 -> BroadcastScreen(
                modifier = modifier,
                permissionsGranted = permissionsGranted,
                preferred = settings.preferredBroadcast,
                scan = scan,
                onRequestPermissions = { permissionLauncher.launch(BT_PERMISSIONS) },
                onStartScan = vm::startScan,
                onStopScan = vm::stopScan,
                onSelect = vm::selectBroadcast,
                onSetFromUri = vm::setBroadcastFromUri,
                onClear = vm::clearBroadcast,
            )
            else -> LogScreen(modifier = modifier, entries = log, onClear = vm::clearLog)
        }
    }
}
