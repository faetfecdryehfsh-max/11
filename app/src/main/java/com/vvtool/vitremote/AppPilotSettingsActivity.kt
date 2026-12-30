package com.vvtool.vitremote

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * AppPilot feature target settings.
 *
 * Replaces Spinner's long, reset-to-top dropdown with a searchable app picker.
 * Search text and scroll position are retained independently for each selector
 * while this Activity is open, so choosing one app does not make the user start
 * over at the beginning of the installed-app list for the next selection.
 */
class AppPilotSettingsActivity : Activity() {
    private data class AppChoice(val label: String, val pkg: String) {
        val display: String get() = "$label\n$pkg"
    }

    private data class PickerState(var query: String = "", var firstVisible: Int = 0)

    private val pickerStates = mutableMapOf<String, PickerState>()
    private lateinit var installedApps: List<AppChoice>

    private class AppChoiceAdapter(
        private val activity: Activity,
        private val allApps: List<AppChoice>
    ) : BaseAdapter() {
        var visibleApps: List<AppChoice> = allApps
            private set

        fun filter(query: String) {
            visibleApps = if (query.isBlank()) allApps else allApps.filter {
                it.label.contains(query, true) || it.pkg.contains(query, true)
            }
            notifyDataSetChanged()
        }

        override fun getCount() = visibleApps.size
        override fun getItem(position: Int) = visibleApps[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = (convertView as? TextView) ?: TextView(activity).apply {
                setPadding(dp(18), dp(12), dp(18), dp(12))
                textSize = 14f
                minHeight = dp(58)
                setTextColor(0xff17243a.toInt())
            }
            val app = getItem(position)
            view.text = "${app.label}\n${app.pkg}"
            return view
        }

        private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).toInt()
    }

    private data class AppSelector(
        val key: String,
        val title: String,
        var selectedPackage: String,
        val button: Button
    )

    private val selectors = mutableListOf<AppSelector>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(20))
        }
        root.addView(TextView(this).apply {
            text = "AppPilot — separate app targets"
            textSize = 22f
            setTextColor(0xff10213b.toInt())
        })
        root.addView(TextView(this).apply {
            text = "Search installed apps by name or package ID. Each feature keeps its own selection. Choosing an app updates that feature without resetting the other selections."
            textSize = 14f
            setPadding(0, dp(10), 0, dp(16))
            setTextColor(0xff45566f.toInt())
        })

        @Suppress("DEPRECATION")
        installedApps = packageManager.getInstalledApplications(0).mapNotNull { info ->
            val pkg = info.packageName
            if (pkg == packageName) null else {
                val label = try { info.loadLabel(packageManager).toString() } catch (_: Exception) { pkg }
                AppChoice(label, pkg)
            }
        }.distinctBy { it.pkg }.sortedWith(
            Comparator { left: AppChoice, right: AppChoice ->
                val labelOrder = left.label.compareTo(right.label, ignoreCase = true)
                if (labelOrder != 0) labelOrder else left.pkg.compareTo(right.pkg, ignoreCase = true)
            }
        )

        addSelector(root, "feature1", "1. Feature 1 — Detect app and open native AppPilot Activity", AppPilotPrefs.detectionTarget(this))
        addSelector(root, "feature2", "2. Feature 2 — Automation target (FIND / TAP / SCROLL / WAIT / SCRAPE)", AppPilotPrefs.automationTarget(this))
        addSelector(root, "feature3", "3. Feature 3 — Remote OPEN target (CLOSE returns Home)", AppPilotPrefs.remoteTarget(this))
        addSelector(root, "feature4", "4. Feature 4 — Physical Control Block target", AppPilotPrefs.physicalBlockTarget(this))
        addSelector(root, "feature5", "5. Feature 5 — Smart form detection and bulk fill target", AppPilotPrefs.formTarget(this))
        addSelector(root, "kiosk", "Kiosk — app to keep in foreground", AppPilotPrefs.kioskTarget(this))

        val kioskSwitch = Switch(this).apply {
            text = "Enable AppPilot Kiosk monitoring"
            isChecked = AppPilotPrefs.kioskProtectionEnabled(this@AppPilotSettingsActivity)
            setTextColor(0xff17243a.toInt())
        }
        root.addView(kioskSwitch)
        root.addView(TextView(this).apply {
            text = "Kiosk monitors the selected app and attempts to reopen it if another app comes to the foreground. Home and Recents filtering is best-effort and may be bypassed by Android navigation or OEM restrictions. Back is not blocked. This is not Device Owner / Lock Task mode."
            textSize = 12f
            setTextColor(0xff526078.toInt())
            setPadding(0, dp(4), 0, dp(12))
        })

        root.addView(Button(this).apply {
            text = "Save feature and Kiosk selections"
            setOnClickListener {
                fun selected(key: String) = selectors.first { it.key == key }.selectedPackage
                val a = selected("feature1")
                val b = selected("feature2")
                val c = selected("feature3")
                if (a.isBlank() || b.isBlank() || c.isBlank()) {
                    Toast.makeText(this@AppPilotSettingsActivity, "Please select an app for Features 1, 2 and 3", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                AppPilotPrefs.setDetectionTarget(this@AppPilotSettingsActivity, a)
                AppPilotPrefs.setAutomationTarget(this@AppPilotSettingsActivity, b)
                AppPilotPrefs.setRemoteTarget(this@AppPilotSettingsActivity, c)
                AppPilotPrefs.setPhysicalBlockTarget(this@AppPilotSettingsActivity, selected("feature4"))
                AppPilotPrefs.setFormTarget(this@AppPilotSettingsActivity, selected("feature5"))
                val k = selected("kiosk")
                AppPilotPrefs.setKioskTarget(this@AppPilotSettingsActivity, k)
                if (kioskSwitch.isChecked && k.isBlank()) {
                    Toast.makeText(this@AppPilotSettingsActivity, "Select a Kiosk target before enabling Kiosk", Toast.LENGTH_LONG).show()
                    kioskSwitch.isChecked = false
                    AppPilotPrefs.setKioskProtectionEnabled(this@AppPilotSettingsActivity, false)
                } else {
                    AppPilotPrefs.setKioskProtectionEnabled(this@AppPilotSettingsActivity, kioskSwitch.isChecked)
                }
                RemoteService.instance?.syncAppPilotTargetsToFirebase()
                RemoteService.instance?.refreshPhysicalBlock()
                RemoteService.instance?.applyKioskMode(AppPilotPrefs.kioskProtectionEnabled(this@AppPilotSettingsActivity))
                Toast.makeText(this@AppPilotSettingsActivity, "Feature targets and independent Kiosk target saved", Toast.LENGTH_LONG).show()
                finish()
            }
        })
        root.addView(Button(this).apply {
            text = "Open AppPilot Activity for testing"
            setOnClickListener { startActivity(Intent(this@AppPilotSettingsActivity, AppPilotActivity::class.java)) }
        })
        root.addView(Button(this).apply { text = "Back"; setOnClickListener { finish() } })
        setContentView(root)
    }

    private fun addSelector(root: LinearLayout, key: String, title: String, saved: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(0xff17243a.toInt())
            setPadding(0, dp(10), 0, dp(4))
        })
        val selected = installedApps.firstOrNull { it.pkg == saved }
        val button = Button(this).apply {
            text = selected?.let { "${it.label}  (${it.pkg})" } ?: "Search and select installed app"
            isAllCaps = false
            setOnClickListener { showAppPicker(key, title, this) }
        }
        root.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        selectors += AppSelector(key, title, saved, button)
    }

    private fun showAppPicker(key: String, title: String, selectorButton: Button) {
        val state = pickerStates.getOrPut(key) { PickerState() }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val search = EditText(this).apply {
            hint = "Search app name or package ID"
            isSingleLine = true
            setText(state.query)
        }
        val list = ListView(this)
        val adapter = AppChoiceAdapter(this, installedApps)
        adapter.filter(state.query)
        list.adapter = adapter
        content.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(440)))

        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(content)
            .setNegativeButton("Close", null)
            .create()

        list.setOnItemClickListener { _, _, position, _ ->
            val choice = adapter.getItem(position)
            val selector = selectors.first { it.key == key }
            selector.selectedPackage = choice.pkg
            selector.button.text = "${choice.label}  (${choice.pkg})"
            state.firstVisible = list.firstVisiblePosition
            state.query = search.text?.toString().orEmpty()
            dialog.dismiss()
        }
        list.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: android.widget.AbsListView?, scrollState: Int) {}
            override fun onScroll(view: android.widget.AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {
                state.firstVisible = firstVisibleItem
            }
        })
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                state.query = s?.toString().orEmpty()
                adapter.filter(state.query)
                list.setSelection(0)
                state.firstVisible = 0
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        dialog.setOnDismissListener {
            state.query = search.text?.toString().orEmpty()
            state.firstVisible = list.firstVisiblePosition
        }
        dialog.setOnShowListener {
            list.post { list.setSelection(state.firstVisible.coerceIn(0, (adapter.count - 1).coerceAtLeast(0))) }
        }
        dialog.show()
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()
}
