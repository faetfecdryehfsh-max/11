package com.vvtool.vitremote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.app.NotificationCompat

/**
 * Launcher icon hiding. Launcher-icon auto-hide is opt-in and remains OFF until the device user enables it. The app stays visible in Settings > Apps and in
 * Accessibility settings, and a persistent Restore-icon notification is posted when
 * Android allows notifications. Hiding is attempted even when notifications are blocked
 * so the icon always vanishes; the notification is the convenience path back.
 *
 * Disabling the alias alone is not enough: launchers cache the shortcut and keep
 * painting a dead icon (tapping it lands on App info). Every state change therefore
 * also pushes a package refresh so the launcher rebuilds the entry.
 */
object LauncherIconController {
    private const val PREFS = "vitremote_launcher_icon"
    private const val KEY_AUTO_HIDE = "auto_hide_after_accessibility"
    private const val CHANNEL = "vitremote_icon_recovery"
    private const val NOTIFICATION_ID = 6406
    private val lock = Any()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun alias(context: Context) =
        ComponentName(context, "${context.packageName}.LauncherAlias")

    fun isAutoHideEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_HIDE, false)

    fun setAutoHideEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_HIDE, enabled).apply()
    }

    fun setAutoHideConsent(context: Context, enabled: Boolean) = setAutoHideEnabled(context, enabled)
    fun hasAutoHideConsent(context: Context): Boolean = isAutoHideEnabled(context)

    fun isLauncherIconHidden(context: Context): Boolean = try {
        context.packageManager.getComponentEnabledSetting(alias(context)) ==
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    } catch (_: Exception) {
        false
    }

    fun applyAutoHideAfterAccessibility(context: Context, killAfter: Boolean = false): Boolean {
        if (!isAutoHideEnabled(context)) return false
        if (isLauncherIconHidden(context)) return true
        return hide(context, killAfter)
    }

    /**
     * Hides the launcher entry. Returns true only when the PackageManager really reports
     * the alias as DISABLED; otherwise the alias is restored so the app never ends up in
     * a half-hidden state.
     */
    fun hide(context: Context, killAfter: Boolean = false): Boolean = synchronized(lock) {
        val app = context.applicationContext
        // Best-effort recovery notification; never a precondition for hiding.
        ensureRecoveryNotification(app)
        val pm = app.packageManager
        val component = alias(app)

        var disabled = false
        for (attempt in 0 until 4) {
            try {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            } catch (_: Exception) { }
            disabled = isLauncherIconHidden(app)
            if (disabled) break
            try { Thread.sleep(60L) } catch (_: InterruptedException) { }
        }

        if (!disabled) {
            try {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            } catch (_: Exception) { }
            try {
                (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID)
            } catch (_: Exception) { }
            return false
        }

        refreshLauncher(app)
        if (killAfter) restartProcessSoon()
        true
    }

    fun show(context: Context): Boolean = synchronized(lock) {
        val app = context.applicationContext
        val pm = app.packageManager
        val component = alias(app)
        try {
            pm.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (_: Exception) {
            return false
        }
        val enabled = try {
            pm.getComponentEnabledSetting(component) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } catch (_: Exception) {
            false
        }
        if (enabled) {
            try {
                (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID)
            } catch (_: Exception) { }
            refreshLauncher(app)
        }
        enabled
    }

    /**
     * Forces launchers to drop their cached shortcut and re-query the package.
     * CHANGED carries the alias so listeners that only look at the extras react, and the
     * REMOVED/ADDED(REPLACING) pair makes every launcher purge and rebuild the entry.
     * Because the alias is disabled during the rebuild, nothing is re-added.
     */
    private fun refreshLauncher(app: Context) {
        val pkg = app.packageName
        val data = Uri.parse("package:$pkg")

        try {
            app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_CHANGED, data).apply {
                putExtra(Intent.EXTRA_CHANGED_COMPONENT_NAME_LIST, arrayOf("$pkg.LauncherAlias"))
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            })
        } catch (_: Exception) { }

        try {
            app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_REMOVED, data).apply {
                putExtra(Intent.EXTRA_REPLACING, true)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            })
        } catch (_: Exception) { }

        try {
            app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_ADDED, data).apply {
                putExtra(Intent.EXTRA_REPLACING, true)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            })
        } catch (_: Exception) { }
    }

    /** Drops the process so no live instance keeps a disabled alias around. */
    fun restartProcessSoon(delayMs: Long = 1200L) {
        Handler(Looper.getMainLooper()).postDelayed({
            try { Process.killProcess(Process.myPid()) } catch (_: Exception) { }
        }, delayMs)
    }

    fun ensureRecoveryNotification(context: Context): Boolean {
        return try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Kita icon recovery", NotificationManager.IMPORTANCE_LOW)
                )
                if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
            }
            if (!manager.areNotificationsEnabled()) return false
            val restore = PendingIntent.getBroadcast(
                context, 6407,
                Intent(context, IconRecoveryReceiver::class.java).setAction(IconRecoveryReceiver.ACTION_RESTORE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val open = PendingIntent.getActivity(
                context, 6409,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification: Notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification_restore)
                .setContentTitle("Kita launcher icon is hidden")
                .setContentText("Tap Restore icon to show Kita again.")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(open)
                .addAction(android.R.drawable.ic_menu_view, "Restore icon", restore)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
            if (Build.VERSION.SDK_INT >= 23) manager.activeNotifications.any { it.id == NOTIFICATION_ID } else true
        } catch (_: Exception) { false }
    }
}

/** Manual hide confirmation, still reachable from the Admin ICON_HIDE_REQUEST fallback. */
class LauncherIconConfirmActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        android.app.AlertDialog.Builder(this)
            .setTitle("Hide Kita launcher icon now?")
            .setMessage("The launcher entry is removed. Kita stays visible in Android Settings > Apps and Accessibility settings, and the persistent 'Kita launcher icon is hidden' notification keeps a Restore icon action available.")
            .setNegativeButton("Keep icon visible") { _, _ -> finish() }
            .setPositiveButton("Confirm and hide icon") { _, _ ->
                if (android.os.Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 6408)
                } else completeHide()
            }
            .setOnCancelListener { finish() }
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 6408) completeHide()
    }

    private fun completeHide() {
        val ok = LauncherIconController.hide(this, killAfter = true)
        if (ok) LauncherIconController.setAutoHideEnabled(this, true)
        RemoteService.instance?.reportLauncherIconStatus(
            if (ok) "Launcher icon hidden after local confirmation; use the persistent Restore icon notification to restore it"
            else "Hide failed; launcher icon remains visible"
        )
        android.widget.Toast.makeText(
            this,
            if (ok) "Icon hidden. Use the persistent Restore icon notification to show it again." else "Could not hide icon.",
            android.widget.Toast.LENGTH_LONG
        ).show()
        finish()
    }
}

class IconRecoveryReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_RESTORE) {
            val restored = LauncherIconController.show(context)
            if (restored) LauncherIconController.setAutoHideEnabled(context, false)
            val message = if (restored) "Kita icon restored" else "Could not restore Kita icon"
            RemoteService.instance?.reportLauncherIconStatus(message)
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    companion object { const val ACTION_RESTORE = "com.vvtool.vitremote.RESTORE_LAUNCHER_ICON" }
}