package com.fokus.os

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import android.util.Log
import android.view.inputmethod.InputMethodManager

class FokusAdmin : DeviceAdminReceiver()

/** Boot, kraj prozora otključavanja (alarm) i slično: ponovo primijeni pravila. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        // nakon ažuriranja Focusa sistem privremeno pokaže Samsungov launcher: vrati Focus na ekran
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED && Store.get(context).setupDone) {
            try {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { android.util.Log.w("Fokus", "home after update", e) }
        }
        Thread {
            try { Policy.apply(context.applicationContext, force = true) } finally { pending.finish() }
        }.start()
    }
}

data class AppEntry(val pkg: String, val label: String)

object Policy {
    private const val TAG = "Fokus"
    private const val MATCH_HIDDEN = 0x00002000 // PackageManager.MATCH_UNINSTALLED_PACKAGES

    private val LOCK_RESTRICTIONS = buildList {
        add(UserManager.DISALLOW_FACTORY_RESET)
        add(UserManager.DISALLOW_SAFE_BOOT)
        add(UserManager.DISALLOW_CONFIG_DATE_TIME)
        add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
        add(UserManager.DISALLOW_ADD_USER)
        add(UserManager.DISALLOW_APPS_CONTROL)
        add(UserManager.DISALLOW_CONFIG_VPN)
        if (Build.VERSION.SDK_INT >= 29) {
            add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY)
            add(UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
        }
    }

    /** Paketi koje bi bilo dobro imati odmah označene u čarobnjaku. */
    private val SUGGESTED = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "com.spotify.music", "com.Slack",
        "com.google.android.gm", "com.microsoft.office.outlook", "com.samsung.android.email.provider",
        "com.google.android.apps.maps", "app.organicmaps", "net.osmand",
        "com.sec.android.app.camera", "com.samsung.android.dialer", "com.google.android.dialer",
        "com.samsung.android.messaging", "com.google.android.apps.messaging",
        "com.samsung.android.app.contacts", "com.google.android.contacts",
        "com.sec.android.app.clockpackage", "com.google.android.deskclock",
        "com.samsung.android.calendar", "com.google.android.calendar",
        "com.sec.android.gallery3d", "com.google.android.apps.photos",
        // komunikacija i posao
        "com.viber.voip", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.beeper.android",
        "com.microsoft.teams", "us.zoom.videomeetings",
        // 2FA
        "com.google.android.apps.authenticator2", "com.authy.authy", "com.twofasapp", "com.verisign.mvip.main",
        // banke i plaćanje (BiH / HR)
        "org.ping.intesasanpaolo.elba.mobile", "hr.erstebank.george", "com.aircash.aircash",
        "com.transferwise.android", "com.payoneer.android", "ba.raiffeisen.rbbhmobile", "ba.unicredit.mobile",
        "hr.pbz.mobile", "hr.zaba.mobile", "hr.rba.mobile",
        // satovi, zdravlje
        "com.garmin.android.apps.connectmobile", "com.samsung.android.app.watchmanager",
    )

    fun admin(ctx: Context) = ComponentName(ctx, FokusAdmin::class.java)
    fun dpm(ctx: Context): DevicePolicyManager = ctx.getSystemService(DevicePolicyManager::class.java)
    fun isOwner(ctx: Context) = dpm(ctx).isDeviceOwnerApp(ctx.packageName)

    fun browserPackages(ctx: Context): Set<String> {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE)
        @Suppress("DEPRECATION")
        val list = ctx.packageManager.queryIntentActivities(i, MATCH_HIDDEN or 0x00020000 /* MATCH_ALL */)
        return list.map { it.activityInfo.packageName }.toSet() - ctx.packageName
    }

    /** Ovo se nikad ne sakriva, inače telefon (pozivi, tipkovnica, ažuriranja) prestane raditi. */
    private fun isSystem(ctx: Context, pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        val ai = ctx.packageManager.getApplicationInfo(pkg, MATCH_HIDDEN)
        ai.flags and (android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    } catch (_: Exception) { false }

    /** Sistemske tipkovnice; samo njih dozvoljavamo dok je zaključano (inače bi "tipkovnica" bila izlaz). */
    fun systemImes(ctx: Context): List<String> = try {
        ctx.getSystemService(InputMethodManager::class.java)?.inputMethodList
            ?.map { it.packageName }?.distinct()?.filter { isSystem(ctx, it) } ?: emptyList()
    } catch (_: Exception) { emptyList() }

    fun neverHide(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        // Izuzeci (početni ekran, telefon, SMS, tipkovnica) vrijede SAMO za sistemske aplikacije;
        // inače bi instalirani launcher/tipkovnica/SMS aplikacija zauvijek izbjegli sakrivanje.
        val dynamic = mutableSetOf<String>()
        val s = mutableSetOf(
            ctx.packageName, "com.android.settings", "com.android.systemui", "com.android.phone",
            "com.samsung.android.incallui", "com.android.server.telecom", "com.android.vending",
            "com.sec.android.app.samsungapps", "com.google.android.gms",
        )
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), MATCH_HIDDEN)
            .forEach { dynamic.add(it.activityInfo.packageName) }
        try { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { dynamic.add(it) } } catch (_: Exception) {}
        try { Telephony.Sms.getDefaultSmsPackage(ctx)?.let { dynamic.add(it) } } catch (_: Exception) {}
        dynamic.addAll(systemImes(ctx))
        s.addAll(dynamic.filter { isSystem(ctx, it) })
        return s
    }

    /** Sve aplikacije s ikonom (uključujući one koje smo sakrili), bez browsera i sistemskih postavki. */
    fun launchableApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val browsers = browserPackages(ctx)
        val skip = browsers + ctx.packageName + "com.android.settings"
        @Suppress("DEPRECATION")
        val list = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), MATCH_HIDDEN)
        val seen = mutableMapOf<String, AppEntry>()
        for (ri in list) {
            val p = ri.activityInfo.packageName
            if (p in skip || p in seen) continue
            seen[p] = AppEntry(p, ri.loadLabel(pm).toString())
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    fun suggested(ctx: Context): Set<String> {
        val pm = ctx.packageManager
        val s = SUGGESTED.toMutableSet()
        try { ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { s.add(it) } } catch (_: Exception) {}
        try { Telephony.Sms.getDefaultSmsPackage(ctx)?.let { s.add(it) } } catch (_: Exception) {}
        pm.resolveActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE), 0)?.activityInfo?.packageName?.let { s.add(it) }
        return s
    }

    @Volatile private var lastApply = 0L

    /** Primijeni pravila. Bez force se preskače ako je zadnja primjena bila prije < 3 s (Home se često otvara). */
    @Synchronized
    fun apply(ctx: Context, force: Boolean = false) {
        if (!isOwner(ctx)) return
        val now = System.currentTimeMillis()
        if (!force && now - lastApply < 3000) return
        lastApply = now
        val c = Store.get(ctx)
        val dpm = dpm(ctx)
        val admin = admin(ctx)

        try {
            val f = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm.addPersistentPreferredActivity(admin, f, ComponentName(ctx, LauncherActivity::class.java))
        } catch (e: Exception) { Log.w(TAG, "home", e) }

        if (!c.setupDone) return

        val keep = neverHide(ctx)
        val browsers = browserPackages(ctx)
        val launchable = launchableApps(ctx).map { it.pkg }.toSet()
        val bloat = Bloat.enabledPackages(c).filter { Bloat.isInstalled(ctx, it) }.toSet()
        val candidates = launchable + browsers + bloat + c.hiddenByUs
        // YouTube je dozvoljen samo dok radi zaštita od Shortsa (ako je uključena)
        val ytBlocked = youtubeNeedsGuard(ctx, c)
        var changed = false
        for (p in candidates) {
            val hide = p !in keep && (p in browsers ||
                (p in launchable && p !in c.allowedApps) ||
                (p !in launchable && p in bloat) ||
                (p == ShortsGuardService.YT && ytBlocked))
            try {
                if (dpm.isApplicationHidden(admin, p) != hide) {
                    // zapiši PRIJE sakrivanja, da Deaktiviraj uvijek zna šta treba vratiti
                    if (hide && c.hiddenByUs.add(p)) Store.save(ctx, c)
                    dpm.setApplicationHidden(admin, p, hide)
                }
                if (hide) changed = c.hiddenByUs.add(p) or changed
                else changed = c.hiddenByUs.remove(p) or changed
            } catch (e: Exception) { Log.w(TAG, "hide $p", e) }
        }
        if (changed) Store.save(ctx, c)

        for (r in LOCK_RESTRICTIONS) setRestriction(ctx, r, c.locked)
        // USB debugging i instaliranje su dozvoljeni samo u prozoru otključavanja
        setRestriction(ctx, UserManager.DISALLOW_DEBUGGING_FEATURES, c.enforcing && c.blockDebugging)
        setRestriction(ctx, UserManager.DISALLOW_INSTALL_APPS, c.enforcing && c.strictInstalls)
        try {
            dpm.setPermittedInputMethods(admin, if (c.locked) systemImes(ctx) else null)
        } catch (e: Exception) { Log.w(TAG, "ime", e) }
        scheduleRelock(ctx, c)

        try {
            dpm.setAlwaysOnVpnPackage(admin, if (c.dnsFilter) ctx.packageName else null, false)
        } catch (e: Exception) { Log.w(TAG, "vpn", e) }
        if (c.dnsFilter && Build.VERSION.SDK_INT >= 29) {
            try { dpm.setGlobalPrivateDnsModeOpportunistic(admin) } catch (e: Exception) { Log.w(TAG, "pdns", e) }
        }
        try {
            val i = Intent(ctx, DnsVpnService::class.java)
            if (c.dnsFilter) ctx.startService(i) else ctx.startService(i.setAction(DnsVpnService.ACTION_STOP))
        } catch (e: Exception) { Log.w(TAG, "vpn start", e) }
    }

    /** Kad istekne prozor otključavanja, ponovo uključi stroga ograničenja (debugging, instalacije). */
    private fun scheduleRelock(ctx: Context, c: Config) {
        if (!c.locked || System.currentTimeMillis() >= c.unlockedUntil) return
        try {
            val am = ctx.getSystemService(android.app.AlarmManager::class.java)
            val pi = android.app.PendingIntent.getBroadcast(ctx, 1,
                Intent(ctx, BootReceiver::class.java).setAction("com.fokus.os.RELOCK"),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            am.set(android.app.AlarmManager.RTC_WAKEUP, c.unlockedUntil + 2000, pi)
        } catch (e: Exception) { Log.w(TAG, "relock alarm", e) }
    }

    /** True kad je YouTube dozvoljen, blokada Shortsa uključena, a accessibility servis nije aktivan. */
    fun youtubeNeedsGuard(ctx: Context, c: Config): Boolean =
        c.shortsGuard && ShortsGuardService.YT in c.allowedApps && !ShortsGuardService.isEnabled(ctx)

    private fun setRestriction(ctx: Context, r: String, on: Boolean) {
        try {
            if (on) dpm(ctx).addUserRestriction(admin(ctx), r) else dpm(ctx).clearUserRestriction(admin(ctx), r)
        } catch (e: Exception) { Log.w(TAG, "restr $r", e) }
    }

    /** Vraća telefon u potpuno normalno stanje i uklanja Fokus kao vlasnika uređaja. */
    fun deactivate(ctx: Context) {
        val c = Store.get(ctx)
        if (isOwner(ctx)) {
            val dpm = dpm(ctx); val admin = admin(ctx)
            for (p in c.hiddenByUs + browserPackages(ctx)) {
                try { dpm.setApplicationHidden(admin, p, false) } catch (_: Exception) {}
            }
            for (r in LOCK_RESTRICTIONS + UserManager.DISALLOW_DEBUGGING_FEATURES + UserManager.DISALLOW_INSTALL_APPS) setRestriction(ctx, r, false)
            try { dpm.setPermittedInputMethods(admin, null) } catch (_: Exception) {}
            try { dpm.setAlwaysOnVpnPackage(admin, null, false) } catch (_: Exception) {}
            try { dpm.clearPackagePersistentPreferredActivities(admin, ctx.packageName) } catch (_: Exception) {}
            try { ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP)) } catch (_: Exception) {}
            try { dpm.clearDeviceOwnerApp(ctx.packageName) } catch (e: Exception) { Log.w(TAG, "clear owner", e) }
        }
        Store.reset(ctx)
    }
}
