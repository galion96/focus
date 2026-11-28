package com.fokus.os

import android.content.Context

/**
 * Pozadinske aplikacije koje troše bateriju / šalju podatke, a nisu potrebne za rad telefona.
 * NE dodavati com.sec.android.diagmonagent: sistem ga stalno pokreće, pa se sakriven ruši u petlji ("keeps stopping").
 * Lista je namjerno konzervativna: ništa što trebaju pozivi, kamera, Knox, Samsung račun ili ažuriranja.
 * "Sakrivena" aplikacija se uopće ne pokreće; Deaktiviraj sve vraća.
 */
data class BloatGroup(val id: String, val nameRes: Int, val descRes: Int, val packages: List<String>)

object Bloat {
    val GROUPS = listOf(
        BloatGroup("samsung_telemetry", R.string.bloat_samsung, R.string.bloat_samsung_desc, listOf(
            "com.samsung.android.dqagent", "com.samsung.android.rubin.app",
            "com.samsung.android.ipsgeofence", "com.samsung.android.app.spage", "com.samsung.android.voc",
            "com.samsung.android.app.tips", "com.samsung.android.mateagent", "com.samsung.android.tvplus",
            "com.samsung.android.service.peoplestripe", "com.samsung.android.app.watchmanagerstub",
            "com.samsung.android.kidsinstaller", "com.samsung.android.forest",
            "com.samsung.android.spay", "com.samsung.android.spayfw", "com.samsung.android.oneconnect",
            "com.samsung.android.hmt.vrsvc", "com.samsung.android.hmt.vrshell",
        )),
        BloatGroup("bixby", R.string.bloat_bixby, R.string.bloat_bixby_desc, listOf(
            "com.samsung.android.bixby.agent", "com.samsung.android.bixby.wakeup",
            "com.samsung.android.bixbyvision.framework", "com.samsung.android.visionintelligence",
            "com.samsung.systemui.bixby2", "com.samsung.android.bixby.service",
        )),
        BloatGroup("facebook", R.string.bloat_facebook, R.string.bloat_facebook_desc, listOf(
            "com.facebook.appmanager", "com.facebook.services", "com.facebook.system", "com.facebook.katana",
        )),
        BloatGroup("games_ar", R.string.bloat_games, R.string.bloat_games_desc, listOf(
            "com.samsung.android.game.gamehome", "com.samsung.android.game.gametools", "com.samsung.android.game.gos",
            "com.samsung.android.arzone", "com.samsung.android.ardrawing", "com.samsung.android.aremoji",
            "com.sec.android.mimage.avatarstickers", "com.samsung.android.livestickers",
            "com.samsung.android.stickercenter", "com.samsung.android.service.livedrawing",
        )),
        BloatGroup("preinstalled", R.string.bloat_preinstalled, R.string.bloat_preinstalled_desc, listOf(
            "com.microsoft.skydrive", "com.microsoft.office.officehubrow", "com.linkedin.android",
            "com.netflix.partner.activation", "com.netflix.mediaclient",
        )),
        BloatGroup("google_extras", R.string.bloat_google, R.string.bloat_google_desc, listOf(
            "com.google.android.feedback", "com.google.android.apps.tachyon", "com.google.android.apps.wellbeing",
            "com.google.mainline.telemetry", "com.google.android.apps.turbo",
            "com.google.android.googlequicksearchbox", "com.google.android.apps.googleassistant",
        )),
    )

    val DEFAULT_ON = setOf("samsung_telemetry", "bixby", "facebook", "games_ar", "preinstalled")

    fun installed(ctx: Context, g: BloatGroup): List<String> = g.packages.filter { isInstalled(ctx, it) }

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(pkg, 0x00002000 /* MATCH_UNINSTALLED_PACKAGES */); true
    } catch (_: Exception) { false }

    fun enabledPackages(c: Config): Set<String> =
        GROUPS.filter { it.id in c.bloatGroups }.flatMap { it.packages }.toSet()
}
