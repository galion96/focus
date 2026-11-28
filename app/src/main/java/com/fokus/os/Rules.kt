package com.fokus.os

import android.net.Uri

data class Rule(val host: String, val path: String)

data class Preset(val nameRes: Int, val rules: List<String>)

object Rules {
    val PRESETS = listOf(
        Preset(R.string.preset_social, listOf(
            "facebook.com", "fb.com", "fb.watch", "messenger.com", "instagram.com", "cdninstagram.com",
            "threads.net", "tiktok.com", "tiktokv.com", "tiktokcdn.com", "twitter.com", "x.com",
            "snapchat.com", "reddit.com", "pinterest.com", "9gag.com",
        )),
        Preset(R.string.preset_shorts, listOf("youtube.com/shorts")),
        Preset(R.string.preset_youtube, listOf("youtube.com", "youtu.be", "googlevideo.com", "youtube-nocookie.com")),
        Preset(R.string.preset_news, listOf(
            "index.hr", "jutarnji.hr", "vecernji.hr", "24sata.hr", "net.hr", "dnevnik.hr", "rtl.hr",
            "klix.ba", "avaz.ba", "n1info.ba", "n1info.hr", "bljesak.info", "dnevno.hr", "telegram.hr",
        )),
        Preset(R.string.preset_betting, listOf(
            "mozzartbet.com", "mozzartbet.ba", "meridianbet.ba", "meridianbet.com", "admiralbet.ba",
            "wwin.com", "premier-kladionica.com", "germaniasport.hr", "supersport.hr", "bet365.com",
            "pinnacle.com", "1xbet.com", "stake.com",
        )),
        Preset(R.string.preset_adult, listOf(
            "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com", "youporn.com",
            "onlyfans.com", "chaturbate.com", "stripchat.com", "spankbang.com",
        )),
        Preset(R.string.preset_shopping, listOf(
            "temu.com", "aliexpress.com", "shein.com", "wish.com", "olx.ba", "njuskalo.hr",
        )),
    )

    fun parse(raw: String): Rule? {
        var s = raw.trim().lowercase()
        if (s.isEmpty()) return null
        s = s.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        val slash = s.indexOf('/')
        val host = (if (slash >= 0) s.substring(0, slash) else s).trimEnd('.').substringBefore(':')
        var path = if (slash >= 0) s.substring(slash) else ""
        if (path == "/") path = ""
        if (host.isEmpty() || !host.contains('.')) return null
        return Rule(host, path)
    }

    fun normalize(raw: String): String? = parse(raw)?.let { it.host + it.path }

    private fun hostMatches(rule: Rule, host: String): Boolean {
        val h = host.lowercase().removePrefix("www.")
        return h == rule.host || h.endsWith("." + rule.host)
    }

    private fun matches(rule: Rule, uri: Uri): Boolean {
        val host = uri.host ?: return false
        if (!hostMatches(rule, host)) return false
        if (rule.path.isEmpty()) return true
        val p = (uri.path ?: "").lowercase()
        return p == rule.path || p.startsWith(rule.path.trimEnd('/') + "/") || p.startsWith(rule.path)
    }

    /** Proxy/prevodilac/arhiva stranice preko kojih se otvara bilo šta; blokirane čim postoji ijedno pravilo. */
    private val PROXIES = listOf(
        "translate.goog", "translate.google.com", "web.archive.org", "archive.ph", "archive.today", "archive.is",
        "12ft.io", "proxysite.com", "croxyproxy.com", "hidester.com", "kproxy.com", "piped.video", "yewtu.be",
        "invidious.io", "inv.nadeko.net", "invidious.nerdvpn.de", "cachedview.nl",
    ).map { Rule(it, "") }

    private val IP_LITERAL = Regex("^(\\d{1,3}(\\.\\d{1,3}){3}|\\[?[0-9a-f:]+]?)$")

    /** Smije li se stranica (ili okvir/iframe) otvoriti. */
    fun isAllowed(c: Config, url: String): Boolean {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme == "about" || scheme == "data" || scheme == "blob") return true
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        val anyRules = c.whitelistMode || c.blockRules.isNotEmpty()
        // golu IP adresu i proxy stranice ne možemo provjeriti po imenu → blokiraj
        if (anyRules && (IP_LITERAL.matches(host) && host.contains('.') || host.contains(':'))) return false
        if (anyRules && !c.whitelistMode && PROXIES.any { matches(it, uri) }) return false
        if (c.blockRules.mapNotNull { parse(it) }.any { matches(it, uri) }) return false
        if (c.whitelistMode && c.allowRules.mapNotNull { parse(it) }.none { matches(it, uri) }) return false
        return true
    }

    /** Za resurse unutar stranice (slike, skripte) i za DNS: samo pravila bez putanje. */
    fun hostBlocked(c: Config, host: String): Boolean =
        c.blockRules.mapNotNull { parse(it) }.any { it.path.isEmpty() && hostMatches(it, host) }

    fun dnsBlocked(c: Config, host: String): Boolean = c.dnsFilter && hostBlocked(c, host)

    /**
     * Ako je uključen paket "Sadržaj za odrasle", DNS ide preko Cloudflare for Families (1.1.1.3),
     * koji blokira milione adult i malware domena, a ne samo ovih nekoliko s liste.
     * Isključuje se samo uklanjanjem tih pravila, a to traži otključavanje.
     */
    fun familyDns(c: Config): Boolean =
        PRESETS.first { it.nameRes == R.string.preset_adult }.rules.any { it in c.blockRules }
}
