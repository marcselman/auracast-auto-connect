package dev.auracast.autoconnect.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import dev.auracast.autoconnect.AuracastApp
import dev.auracast.autoconnect.log.EventLog
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Dunne service: hij doet zelf niets behalve beschikbaar zijn en UI-events
 * doorgeven. Alle logica zit in [SettingsUiDriver] en de controller, zodat de
 * service klein en goed te reviewen blijft (relevant voor Play-beleid).
 */
class AuracastAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.attach(this)
        EventLog.info("Toegankelijkheid", "Service verbonden")
        // De service houdt het app-proces in leven; daarom start de automatische trigger hier.
        (application as AuracastApp).container.autoJoin.start()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) AccessibilityBridge.onEvent(event.eventType)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        AccessibilityBridge.detach(this)
        (application as AuracastApp).container.autoJoin.stop()
        EventLog.warn("Toegankelijkheid", "Service losgekoppeld")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityBridge.detach(this)
        super.onDestroy()
    }
}

/** Procesbrede verbinding tussen de (door het systeem gebonden) service en de app. */
object AccessibilityBridge {
    private val _service = MutableStateFlow<AuracastAccessibilityService?>(null)
    val service: StateFlow<AuracastAccessibilityService?> = _service.asStateFlow()

    private val _events = MutableSharedFlow<Int>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    /** Signaal "er is iets veranderd in Instellingen"; gebruikt om dynamisch te wachten. */
    val events: SharedFlow<Int> = _events.asSharedFlow()

    internal fun attach(s: AuracastAccessibilityService) { _service.value = s }
    internal fun detach(s: AuracastAccessibilityService) { if (_service.value === s) _service.value = null }
    internal fun onEvent(type: Int) { _events.tryEmit(type) }
}
