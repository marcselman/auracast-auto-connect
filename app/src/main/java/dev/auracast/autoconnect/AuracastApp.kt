package dev.auracast.autoconnect

import android.app.Application
import dev.auracast.autoconnect.auracast.AccessibilityAuracastController
import dev.auracast.autoconnect.automation.AutoJoinTrigger
import dev.auracast.autoconnect.automation.JoinCoordinator
import dev.auracast.autoconnect.bluetooth.HeadsetRepository
import dev.auracast.autoconnect.broadcast.BroadcastScanner
import dev.auracast.autoconnect.data.SettingsRepository
import dev.auracast.autoconnect.log.EventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

/** Handmatige dependency-container: klein genoeg dat Hilt/Koin nog niet loont. */
class AuracastApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        EventLog.init(this)
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(app)
    val headsets = HeadsetRepository(app)
    val scanner = BroadcastScanner(app)
    val controller = AccessibilityAuracastController(app)
    val coordinator = JoinCoordinator(app, settings, headsets, controller, appScope)
    val autoJoin = AutoJoinTrigger(app, settings, headsets, coordinator, appScope)
}
