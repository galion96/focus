package com.fokus.os

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock

class LauncherActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Col.BG)
            setPadding(dp(28), dp(48), dp(28), dp(20))
        }
        root.addView(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            textSize = 56f; setTextColor(Col.FG)
        })
        root.addView(TextClock(this).apply {
            val f = android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEdMMMM")
            format24Hour = f; format12Hour = f
            textSize = 16f; setTextColor(Col.MUTED)
            setPadding(0, 0, 0, dp(28))
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(label(getString(R.string.settings_link), 15f, Col.MUTED).apply {
            gravity = Gravity.END
            setOnClickListener { startActivity(Intent(this@LauncherActivity, SettingsActivity::class.java)) }
        })
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val c = Store.get(this)
        if (!c.setupDone) {
            startActivity(Intent(this, WizardActivity::class.java))
            return
        }
        render()
        Thread { Policy.apply(applicationContext); runOnUiThread { render() } }.start()
    }

    private fun render() {
        list.removeAllViews()
        val c = Store.get(this)
        val apps = Policy.launchableApps(this)
            .filter { it.pkg in c.allowedApps && packageManager.getLaunchIntentForPackage(it.pkg) != null }
        val items = (apps.map { it.label to { launch(it.pkg) } } +
            (getString(R.string.browser) to { startActivity(Intent(this, BrowserActivity::class.java)) }))
            .sortedBy { it.first.lowercase() }
        if (Policy.youtubeNeedsGuard(this, c)) {
            list.addView(label(getString(R.string.guard_launcher_warning), 15f, Col.RED).apply {
                setPadding(0, 0, 0, dp(14))
                setOnClickListener {
                    try { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
                }
            })
        }
        for ((name, action) in items) {
            list.addView(label(name, 26f).apply {
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { action() }
            })
        }
    }

    private fun launch(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) toast(getString(R.string.app_unavailable)) else startActivity(i)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { /* početni ekran: ne radi ništa */ }
}
