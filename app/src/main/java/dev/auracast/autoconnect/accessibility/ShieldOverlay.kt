package dev.auracast.autoconnect.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Schermvullende laag van het type TYPE_ACCESSIBILITY_OVERLAY. Die ligt boven alle
 * app-vensters, dus ook boven Instellingen, terwijl de service eronder via
 * accessibility-acties (geen echte aanrakingen) blijft klikken.
 *
 * Tik op de laag om hem weg te halen (noodrem als er iets blijft hangen).
 * Altijd aanroepen op de main thread.
 */
class ShieldOverlay(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var label: TextView? = null

    fun show(text: String) {
        if (view != null) {
            label?.text = text
            return
        }
        val dark = (service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bg = service.getColor(if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50)
        val fg = service.getColor(if (dark) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900)

        val text1 = TextView(service).apply {
            this.text = text
            setTextColor(fg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            setPadding(48, 32, 48, 0)
        }
        val content = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(ProgressBar(service))
            addView(text1)
        }
        val root = FrameLayout(service).apply {
            setBackgroundColor(bg)
            addView(content, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER,
            ))
            setOnClickListener { hide() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        wm.addView(root, params)
        view = root
        label = text1
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        label = null
    }
}
