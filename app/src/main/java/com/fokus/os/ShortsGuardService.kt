package com.fokus.os

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Prepoznaje Shorts u YouTube aplikaciji i odmah ga zatvara (tipka Nazad).
 * Prepoznavanje ide preko ID-eva elemenata Shorts playera; ako YouTube promijeni izgled,
 * dovoljno je dopuniti listu SHORTS_IDS.
 */
class ShortsGuardService : AccessibilityService() {
    companion object {
        const val YT = "com.google.android.youtube"
        private const val TAG = "FokusGuard"
        private val SHORTS_IDS = listOf(
            "reel_recycler", "reel_player_page_container", "reel_watch_player",
            "reel_watch_fragment_root", "shorts_container", "reel_player_overlay_container",
        ).map { "$YT:id/$it" }

        fun isEnabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, ShortsGuardService::class.java).flattenToString()
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.split(':').any { it.equals(me, ignoreCase = true) ||
                it.equals("${ctx.packageName}/.ShortsGuardService", ignoreCase = true) }
        }
    }

    private var lastAction = 0L

    // Accessibility servis stalno radi, pa ovdje odmah sakrivamo tek instalirane aplikacije
    // (prije nego se otvore iz Play trgovine), neovisno o DNS filteru.
    private val pkgReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: android.content.Intent) {
            Thread { Policy.apply(applicationContext, force = true) }.start()
        }
    }

    /** Drugi početni ekrani (npr. Samsung One UI Home) — ako se pojave umjesto Focusa, vraćamo na Focus. */
    private var otherHomes: Set<String> = emptySet()

    override fun onServiceConnected() {
        super.onServiceConnected()
        otherHomes = try {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }.filter { it != packageName }.toSet()
        } catch (_: Exception) { emptySet() }
        // slušamo i te pakete, ne samo YouTube
        serviceInfo = serviceInfo.apply { packageNames = (otherHomes + YT).toTypedArray() }
        try {
            registerReceiver(pkgReceiver, android.content.IntentFilter(android.content.Intent.ACTION_PACKAGE_ADDED)
                .apply { addDataScheme("package") })
        } catch (_: Exception) {}
        // ako je YouTube bio sakriven jer zaštita nije radila, vrati ga
        Thread { Policy.apply(applicationContext) }.start()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null) return
        if (e.packageName in otherHomes) { guardHome(e); return }
        if (e.packageName != YT) return
        if (!Store.get(this).shortsGuard) return
        val now = System.currentTimeMillis()
        if (now - lastAction < 700) return
        // gledamo SVE prozore (podijeljeni ekran), ne samo onaj u fokusu
        val roots = try { windows.mapNotNull { it.root } } catch (_: Exception) { emptyList() } +
            listOfNotNull(rootInActiveWindow)
        if (roots.filter { it.packageName == YT }.any { isShorts(it) }) {
            lastAction = now
            Log.i(TAG, "Shorts zatvoren")
            performGlobalAction(GLOBAL_ACTION_BACK)
            Toast.makeText(this, R.string.guard_blocked, Toast.LENGTH_SHORT).show()
        }
    }

    /** Tuđi launcher u prvom planu (osim ekrana nedavnih aplikacija) → Home, a to je Focus. */
    private fun guardHome(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val cls = e.className?.toString() ?: return
        if (cls.contains("Recents", ignoreCase = true) || !Store.get(this).setupDone) return
        if (!cls.endsWith("LauncherActivity") && !cls.contains("Launcher", ignoreCase = true)) return
        val now = System.currentTimeMillis()
        if (now - lastAction < 700) return
        lastAction = now
        Log.i(TAG, "tuđi launcher ($cls) → Focus")
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun isShorts(root: AccessibilityNodeInfo): Boolean {
        for (id in SHORTS_IDS) {
            val found = try { root.findAccessibilityNodeInfosByViewId(id) } catch (_: Exception) { null }
            if (found != null && found.any { it.isVisibleToUser }) return true
        }
        return false
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try { unregisterReceiver(pkgReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        // zaštita ugašena: sakrij YouTube dok se ne vrati
        Thread { Policy.apply(applicationContext, force = true) }.start()
        return super.onUnbind(intent)
    }
}
