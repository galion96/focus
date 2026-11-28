package com.fokus.os

import android.content.Context
import org.json.JSONArray
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet
import org.json.JSONObject

data class Config(
    var setupDone: Boolean = false,
    var locked: Boolean = false,
    var allowedApps: MutableSet<String> = mutableSetOf(),
    var whitelistMode: Boolean = false,
    var blockRules: MutableList<String> = mutableListOf(),
    var allowRules: MutableList<String> = mutableListOf("duckduckgo.com"),
    var dnsFilter: Boolean = true,
    var unlockSentences: Int = 3,
    var unlockDelayMin: Int = 0,
    var unlockReadyAt: Long = 0L,
    var unlockedUntil: Long = 0L,
    var blockDebugging: Boolean = true,
    var hiddenByUs: MutableSet<String> = mutableSetOf(),
    var bloatGroups: MutableSet<String> = mutableSetOf(),
    var shortsGuard: Boolean = true,
    var appOrder: MutableList<String> = mutableListOf(),
    var strictInstalls: Boolean = false,
    var perPage: Int = 0,               // 0 = automatski koliko stane
    var sortAlpha: Boolean = false,     // true = abecedno, false = vlastiti raspored
) {
    val isUnlocked: Boolean get() = !locked || System.currentTimeMillis() < unlockedUntil

    /** Zaključano i nije u prozoru otključavanja: tada vrijede i najstroža ograničenja (debugging, instalacije). */
    val enforcing: Boolean get() = locked && System.currentTimeMillis() >= unlockedUntil

    /** Kolekcije se dijele između UI niti, VPN niti i WebView niti: copy-on-write sprečava ConcurrentModificationException. */
    fun makeThreadSafe(): Config {
        if (allowedApps !is CopyOnWriteArraySet) allowedApps = CopyOnWriteArraySet(allowedApps)
        if (blockRules !is CopyOnWriteArrayList) blockRules = CopyOnWriteArrayList(blockRules)
        if (allowRules !is CopyOnWriteArrayList) allowRules = CopyOnWriteArrayList(allowRules)
        if (hiddenByUs !is CopyOnWriteArraySet) hiddenByUs = CopyOnWriteArraySet(hiddenByUs)
        if (bloatGroups !is CopyOnWriteArraySet) bloatGroups = CopyOnWriteArraySet(bloatGroups)
        if (appOrder !is CopyOnWriteArrayList) appOrder = CopyOnWriteArrayList(appOrder)
        return this
    }

    fun toJson(): String = JSONObject().apply {
        put("setupDone", setupDone); put("locked", locked)
        put("allowedApps", JSONArray(allowedApps.toList()))
        put("whitelistMode", whitelistMode)
        put("blockRules", JSONArray(blockRules)); put("allowRules", JSONArray(allowRules))
        put("dnsFilter", dnsFilter)
        put("unlockSentences", unlockSentences); put("unlockDelayMin", unlockDelayMin)
        put("unlockReadyAt", unlockReadyAt); put("unlockedUntil", unlockedUntil)
        put("blockDebugging", blockDebugging)
        put("hiddenByUs", JSONArray(hiddenByUs.toList()))
        put("bloatGroups", JSONArray(bloatGroups.toList()))
        put("shortsGuard", shortsGuard)
        put("appOrder", JSONArray(appOrder))
        put("strictInstalls", strictInstalls)
        put("perPage", perPage); put("sortAlpha", sortAlpha)
    }.toString()

    companion object {
        private fun JSONArray?.strings(): MutableList<String> {
            val out = mutableListOf<String>()
            if (this != null) for (i in 0 until length()) out.add(getString(i))
            return out
        }

        fun fromJson(s: String?): Config {
            if (s.isNullOrBlank()) return Config()
            val o = JSONObject(s)
            return Config(
                setupDone = o.optBoolean("setupDone"),
                locked = o.optBoolean("locked"),
                allowedApps = o.optJSONArray("allowedApps").strings().toMutableSet(),
                whitelistMode = o.optBoolean("whitelistMode"),
                blockRules = o.optJSONArray("blockRules").strings(),
                allowRules = o.optJSONArray("allowRules").strings(),
                dnsFilter = o.optBoolean("dnsFilter", true),
                unlockSentences = o.optInt("unlockSentences", 3),
                unlockDelayMin = o.optInt("unlockDelayMin", 0),
                unlockReadyAt = o.optLong("unlockReadyAt"),
                unlockedUntil = o.optLong("unlockedUntil"),
                blockDebugging = o.optBoolean("blockDebugging"),
                hiddenByUs = o.optJSONArray("hiddenByUs").strings().toMutableSet(),
                bloatGroups = o.optJSONArray("bloatGroups").strings().toMutableSet(),
                shortsGuard = o.optBoolean("shortsGuard", true),
                appOrder = o.optJSONArray("appOrder").strings(),
                strictInstalls = o.optBoolean("strictInstalls"),
                perPage = o.optInt("perPage", 0),
                sortAlpha = o.optBoolean("sortAlpha"),
            )
        }
    }
}

object Store {
    @Volatile private var cached: Config? = null

    fun get(ctx: Context): Config {
        cached?.let { return it }
        // pokvaren JSON ne smije srušiti početni ekran; čuvamo ga sa strane i nastavljamo
        val raw = prefs(ctx).getString("cfg", null)
        val c = try { Config.fromJson(raw) } catch (e: Exception) {
            prefs(ctx).edit().putString("cfg_broken", raw).commit()
            Config(setupDone = raw != null, locked = raw != null)
        }.makeThreadSafe()
        cached = c
        return c
    }

    @Synchronized
    fun save(ctx: Context, c: Config) {
        c.makeThreadSafe()
        cached = c
        prefs(ctx).edit().putString("cfg", c.toJson()).commit()
    }

    fun reset(ctx: Context) {
        cached = null
        prefs(ctx).edit().clear().commit()
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("fokus", Context.MODE_PRIVATE)
}
