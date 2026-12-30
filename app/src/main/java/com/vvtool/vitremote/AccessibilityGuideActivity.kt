package com.vvtool.vitremote

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast

/**
 * Kita's illustrated two-step activation guide. The supplied artwork is the visible UI;
 * transparent, accessible hit targets keep both illustrated buttons functional.
 */
class AccessibilityGuideActivity : Activity() {
    private lateinit var artwork: ImageView
    private lateinit var batteryStatus: TextView
    private lateinit var accessibilityStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)

        val root = FrameLayout(this).apply { setBackgroundColor(0xff07143b.toInt()) }
        artwork = ImageView(this).apply {
            setImageResource(R.drawable.kita_accessibility_guide)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Kita device activation guide. Step one: unrestricted battery. Step two: enable Accessibility."
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(artwork, FrameLayout.LayoutParams(-1, -1))

        val batteryButton = transparentAction("Set unrestricted battery", "Open Android battery settings") {
            requestBatteryExemption()
        }
        val accessibilityButton = transparentAction("Enable Accessibility", "Review the permission explanation and open Android Accessibility settings") {
            showAccessibilityDisclosure()
        }
        root.addView(batteryButton)
        root.addView(accessibilityButton)

        batteryStatus = statusOverlay("Battery: checking")
        accessibilityStatus = statusOverlay("Accessibility: checking")
        root.addView(batteryStatus)
        root.addView(accessibilityStatus)

        val more = Button(this).apply {
            text = "⋮"
            contentDescription = "More guide settings"
            textSize = 22f
            setTextColor(0xffffffff.toInt())
            setBackgroundColor(0x55000000)
            setOnClickListener { showMoreMenu(this) }
        }
        root.addView(more, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END))
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionArtworkControls(root, batteryButton, accessibilityButton, batteryStatus, accessibilityStatus) }
        setContentView(root)
        root.post { positionArtworkControls(root, batteryButton, accessibilityButton, batteryStatus, accessibilityStatus) }
        ensureNotificationPermission()
    }

    private fun transparentAction(label: String, description: String, action: () -> Unit): Button = Button(this).apply {
        text = ""
        contentDescription = "$label. $description"
        isFocusable = true
        isClickable = true
        alpha = 0.015f
        setOnClickListener { action() }
    }

    private fun statusOverlay(initial: String) = TextView(this).apply {
        text = initial
        textSize = 10f
        gravity = Gravity.CENTER
        setTextColor(0xffffffff.toInt())
        setBackgroundColor(0xdd17314a.toInt())
        setPadding(dp(3), dp(1), dp(3), dp(1))
        isClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun positionArtworkControls(root: FrameLayout, battery: View, accessibility: View, batteryLabel: View, accessibilityLabel: View) {
        val drawable = artwork.drawable ?: return
        val iw = drawable.intrinsicWidth.toFloat().coerceAtLeast(1f)
        val ih = drawable.intrinsicHeight.toFloat().coerceAtLeast(1f)
        val scale = minOf(root.width / iw, root.height / ih)
        val dw = iw * scale
        val dh = ih * scale
        val left = (root.width - dw) / 2f
        val top = (root.height - dh) / 2f
        fun place(view: View, x1: Float, y1: Float, x2: Float, y2: Float) {
            val p = view.layoutParams as FrameLayout.LayoutParams
            p.width = ((x2 - x1) * dw).toInt().coerceAtLeast(dp(36))
            p.height = ((y2 - y1) * dh).toInt().coerceAtLeast(dp(28))
            p.leftMargin = (left + x1 * dw).toInt()
            p.topMargin = (top + y1 * dh).toInt()
            view.layoutParams = p
        }
        // Hit boxes align with the two gold action bars in the supplied 1024x1536 artwork.
        place(battery, 0.33f, 0.466f, 0.94f, 0.518f)
        place(accessibility, 0.33f, 0.724f, 0.94f, 0.779f)
        place(batteryLabel, 0.775f, 0.865f, 0.94f, 0.891f)
        place(accessibilityLabel, 0.775f, 0.895f, 0.94f, 0.922f)
    }

    private fun refreshStatuses() {
        val batteryOk = isBatteryExempt()
        val accessibilityOk = isAccessibilityEnabled()
        batteryStatus.text = if (batteryOk) "Battery: done" else "Battery: pending"
        accessibilityStatus.text = if (accessibilityOk) "Accessibility: done" else "Accessibility: pending"
        batteryStatus.setTextColor(if (batteryOk) 0xffaaff9a.toInt() else 0xffffffff.toInt())
        accessibilityStatus.setTextColor(if (accessibilityOk) 0xffaaff9a.toInt() else 0xffffffff.toInt())
    }

    private fun showAccessibilityDisclosure() {
        AlertDialog.Builder(this)
            .setTitle("Review Accessibility permission")
            .setMessage(AppPilotPrefs.accessibilityDisclosure(this) + "\n\nEnable the Kita service yourself in Android Settings. It is used for the remote actions and features you explicitly configure. Do not use it to collect passwords or private message contents.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Open Accessibility settings") { _, _ ->
                ensureNotificationPermission()
                try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                catch (_: Exception) { Toast.makeText(this, "Open Settings and search for Accessibility", Toast.LENGTH_LONG).show() }
            }
            .show()
    }

    private fun showMoreMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(if (LauncherIconController.isAutoHideEnabled(this@AccessibilityGuideActivity)) "Turn automatic icon hiding OFF" else "Turn automatic icon hiding ON")
            if (isAccessibilityEnabled()) menu.add("Continue to Kita")
            menu.add("Exit Kita")
            setOnMenuItemClickListener { item ->
                when {
                    item.title.toString().startsWith("Turn automatic") -> {
                        val next = !LauncherIconController.isAutoHideEnabled(this@AccessibilityGuideActivity)
                        LauncherIconController.setAutoHideEnabled(this@AccessibilityGuideActivity, next)
                        if (next) ensureNotificationPermission()
                        Toast.makeText(this@AccessibilityGuideActivity, "Automatic icon hiding: ${if (next) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
                    }
                    item.title.toString() == "Continue to Kita" -> {
                        startActivity(Intent(this@AccessibilityGuideActivity, MainActivity::class.java))
                        finish()
                    }
                    else -> finishAffinity()
                }
                true
            }
            show()
        }
    }

    private fun isBatteryExempt(): Boolean = (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)

    private fun requestBatteryExemption() {
        if (isBatteryExempt()) { Toast.makeText(this, "Battery use is already unrestricted", Toast.LENGTH_SHORT).show(); refreshStatuses(); return }
        try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
        catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            catch (_: Exception) { Toast.makeText(this, "Open Settings > Battery > App battery usage and choose Unrestricted", Toast.LENGTH_LONG).show() }
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 6410)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 6410 && grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Notifications denied: automatic icon hiding still works, but the restore notification will be unavailable.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatuses()
        if (isAccessibilityEnabled() && LauncherIconController.isAutoHideEnabled(this)) {
            LauncherIconController.applyAutoHideAfterAccessibility(applicationContext)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finishAffinity() }

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val component = ComponentName(this, RemoteService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == component }
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()
}
