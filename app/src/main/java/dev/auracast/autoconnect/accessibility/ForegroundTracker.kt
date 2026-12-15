package dev.auracast.autoconnect.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Onthoudt welke app op de voorgrond stond vóór de koppelactie, zodat we daar na
 * afloop naar terug kunnen in plaats van in Instellingen of in onze eigen app te eindigen.
 */
object ForegroundTracker {
    private const val SYSTEM_UI = "com.android.systemui"

    /** Pakketnaam van het actieve app-venster, of null als onbekend. */
    fun currentPackage(service: AccessibilityService): String? =
        service.windows.orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { it.isActive || it.isFocused }
            .firstNotNullOfOrNull { it.root?.packageName?.toString() }
            ?: service.rootInActiveWindow?.packageName?.toString()

    /**
     * Brengt [pkg] terug naar voren. Onbekend, Instellingen, SystemUI (vergrendelscherm)
     * of de launcher: naar het startscherm. Instellingen wordt daarbij alleen naar de
     * achtergrond gestuurd, niet afgesloten (zo blijft de stream ongemoeid, zoals getest).
     */
    fun returnTo(context: Context, starter: Context, pkg: String?) {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launcherPkg = context.packageManager
            .resolveActivity(home, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            ?.activityInfo?.packageName
        val intent = when (pkg) {
            null, SettingsUiStrings.SETTINGS_PACKAGE, SYSTEM_UI, launcherPkg -> home
            else -> context.packageManager.getLaunchIntentForPackage(pkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                ?: home
        }
        starter.startActivity(intent)
    }
}
