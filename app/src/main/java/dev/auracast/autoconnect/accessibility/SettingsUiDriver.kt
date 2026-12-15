package dev.auracast.autoconnect.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Kleine, generieke helper om de UI van Instellingen te lezen en te bedienen via
 * AccessibilityNodeInfo. Geen coördinaten, geen vaste sleeps: we wachten op
 * accessibility-events (met een korte poll als vangnet) tot een conditie waar is.
 */
class SettingsUiDriver(private val service: AccessibilityService) {

    /** Alle root-nodes van vensters van Instellingen (dialogen zijn aparte vensters). */
    fun settingsRoots(): List<AccessibilityNodeInfo> {
        val fromWindows = service.windows.orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }
            .filter { it.packageName == SettingsUiStrings.SETTINGS_PACKAGE }
        if (fromWindows.isNotEmpty()) return fromWindows
        return listOfNotNull(service.rootInActiveWindow?.takeIf { it.packageName == SettingsUiStrings.SETTINGS_PACKAGE })
    }

    fun isSettingsInForeground(): Boolean = settingsRoots().isNotEmpty()

    fun findById(viewId: String): AccessibilityNodeInfo? =
        settingsRoots().firstNotNullOfOrNull { root ->
            root.findAccessibilityNodeInfosByViewId(viewId).firstOrNull { it.isVisibleToUser }
        }

    /** Exacte tekstmatch (hoofdletterongevoelig) op tekst of content description. */
    fun findByExactText(candidates: List<String>): AccessibilityNodeInfo? =
        settingsRoots().firstNotNullOfOrNull { root ->
            candidates.firstNotNullOfOrNull { text ->
                root.findAccessibilityNodeInfosByText(text).firstOrNull { node ->
                    node.isVisibleToUser && (node.text?.toString()?.trim()?.equals(text, true) == true ||
                        node.contentDescription?.toString()?.trim()?.equals(text, true) == true)
                }
            }
        }

    /** Tekst van een node of van zijn directe broers/zussen (voorkeur: summary naast title). */
    fun siblingTexts(node: AccessibilityNodeInfo, levelsUp: Int = 2): List<String> {
        var container: AccessibilityNodeInfo? = node
        repeat(levelsUp) { container = container?.parent ?: container }
        val result = mutableListOf<String>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 4) return
            n.text?.toString()?.let { result += it.trim() }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(container, 0)
        return result
    }

    /** Klik op de node, of op de dichtstbijzijnde klikbare voorouder. */
    fun click(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
        }
        return false
    }

    /**
     * Wacht tot [probe] een waarde oplevert. Wordt opnieuw geëvalueerd bij elk
     * UI-event uit Instellingen, en minstens elke [pollMs] ms.
     */
    suspend fun <T : Any> awaitCondition(timeoutMs: Long, pollMs: Long = 300, probe: () -> T?): T? =
        withTimeoutOrNull(timeoutMs) {
            while (true) {
                probe()?.let { return@withTimeoutOrNull it }
                withTimeoutOrNull(pollMs) { AccessibilityBridge.events.first() }
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }

    suspend fun pressBack() {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        delay(150)
    }
}
