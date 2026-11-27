package com.fokus.os

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup

class WizardActivity : Activity() {
    private var step = 0
    private val draft: Config by lazy {
        Config().also { it.allowedApps.addAll(Policy.suggested(this)) }
    }
    private val presetOn = mutableSetOf(0, 1)   // društvene mreže + Shorts po defaultu
    private var customBlock = ""
    private var customAllow = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        val v = vbox(24)
        v.addView(label("Fokus · korak ${step + 1} / 6", 13f, Col.MUTED))
        when (step) {
            0 -> welcome(v)
            1 -> apps(v)
            2 -> browser(v)
            3 -> dns(v)
            4 -> unlock(v)
            5 -> summary(v)
        }
        val nav = hbox()
        if (step > 0) nav.addView(button("← Nazad") { collect(); step--; render() })
        if (step < 5) nav.addView(button("Dalje →") { collect(); step++; render() })
        v.addView(nav)
        screen(v)
    }

    // čuva unos iz tekstualnih polja prije prelaska na drugi korak
    private var collect: () -> Unit = {}

    private fun welcome(v: LinearLayout) {
        collect = {}
        v.addView(label("Dobrodošao u Fokus", 28f, bold = true))
        v.addView(label("Sada biraš šta tvoj telefon smije. Nakon zaključavanja možeš sve postrožiti kad hoćeš, " +
            "ali za popuštanje moraš prepisati dugi tekst (i po želji pričekati)."))
        if (Policy.isOwner(this)) {
            v.addView(label("✅ Fokus upravlja uređajem, pravila će se provoditi.", 15f, Col.ACCENT))
        } else {
            v.addView(label("⚠️ Fokus još nije vlasnik uređaja, pa pravila neće raditi. Na računaru pokreni:", 15f, Col.RED))
            v.addView(label("adb shell dpm set-device-owner com.fokus.os/.FokusAdmin", 14f, Col.FG).apply {
                typeface = android.graphics.Typeface.MONOSPACE
            })
            v.addView(label("Prije toga ukloni sve račune (Google, Samsung) u Postavke → Računi. Poslije ih možeš vratiti.", 14f, Col.MUTED))
        }
    }

    private fun apps(v: LinearLayout) {
        collect = {}
        v.addView(label("Koje aplikacije smiju biti na telefonu?", 22f, bold = true))
        v.addView(label("Sve što nije označeno se sakrije. Browseri (Chrome, Samsung Internet…) se uvijek sakriju, " +
            "umjesto njih je Fokus browser s tvojim pravilima.", 14f, Col.MUTED))
        for (a in Policy.launchableApps(this)) {
            v.addView(check(a.label, a.pkg in draft.allowedApps) { _, on ->
                if (on) draft.allowedApps.add(a.pkg) else draft.allowedApps.remove(a.pkg)
            })
        }
    }

    private fun browser(v: LinearLayout) {
        v.addView(label("Browser", 22f, bold = true))
        val rg = RadioGroup(this)
        val bl = RadioButton(this).apply { text = "Blacklista: sve je dozvoljeno osim zabranjenog"; setTextColor(Col.FG); id = View.generateViewId() }
        val wl = RadioButton(this).apply { text = "Whitelista (napredno): dozvoljene SAMO stranice s liste"; setTextColor(Col.FG); id = View.generateViewId() }
        rg.addView(bl); rg.addView(wl)
        rg.check(if (draft.whitelistMode) wl.id else bl.id)
        rg.setOnCheckedChangeListener { _, id -> draft.whitelistMode = id == wl.id }
        v.addView(rg)

        v.addView(label("Zabrani pakete:", 17f, bold = true))
        Rules.PRESETS.forEachIndexed { i, p ->
            v.addView(check(p.name, i in presetOn) { _, on -> if (on) presetOn.add(i) else presetOn.remove(i) })
        }
        v.addView(label("Dodatne zabranjene stranice (jedna po redu, može i putanja npr. youtube.com/shorts):", 14f, Col.MUTED))
        val eb = multi(customBlock); v.addView(eb)
        v.addView(label("Dozvoljene stranice (vrijedi samo u whitelist modu):", 14f, Col.MUTED))
        val ea = multi(customAllow.ifEmpty { draft.allowRules.joinToString("\n") }); v.addView(ea)
        collect = { customBlock = eb.text.toString(); customAllow = ea.text.toString() }
    }

    private fun multi(initial: String) = EditText(this).apply {
        setText(initial); setTextColor(Col.FG); setHintTextColor(Col.MUTED)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_URI
        minLines = 3; hint = "npr. primjer.com"
    }

    private fun dns(v: LinearLayout) {
        collect = {}
        v.addView(label("Filter i za aplikacije", 22f, bold = true))
        v.addView(label("Zabranjene domene se blokiraju u cijelom telefonu, ne samo u browseru. " +
            "Npr. ako zabraniš facebook.com, ni neka aplikacija neće moći do njega. " +
            "Pravila s putanjom (youtube.com/shorts) rade samo u browseru.", 14f, Col.MUTED))
        v.addView(check("Uključi filter za cijeli telefon (preporučeno)", draft.dnsFilter) { _, on -> draft.dnsFilter = on })
    }

    private fun unlock(v: LinearLayout) {
        collect = {}
        v.addView(label("Kako se otključava?", 22f, bold = true))
        v.addView(label("Za svako popuštanje pravila moraš ručno prepisati tekst (lijepljenje je zabranjeno).", 14f, Col.MUTED))
        v.addView(label("Dužina teksta:", 17f, bold = true))
        v.addView(radios(listOf(1 to "Kratko (1 rečenica)", 3 to "Srednje (3 rečenice)", 6 to "Dugo (6 rečenica)", 10 to "Jako dugo (10 rečenica)"),
            draft.unlockSentences) { draft.unlockSentences = it })
        v.addView(label("Čekanje nakon prepisivanja:", 17f, bold = true))
        v.addView(radios(listOf(0 to "Bez čekanja", 60 to "1 sat", 1440 to "24 sata", 4320 to "3 dana"),
            draft.unlockDelayMin) { draft.unlockDelayMin = it })
    }

    private fun radios(opts: List<Pair<Int, String>>, current: Int, set: (Int) -> Unit): RadioGroup {
        val rg = RadioGroup(this)
        for ((value, text) in opts) {
            val rb = RadioButton(this).apply { this.text = text; setTextColor(Col.FG); id = View.generateViewId() }
            rg.addView(rb)
            if (value == current) rg.check(rb.id)
            rb.setOnCheckedChangeListener { _, on -> if (on) set(value) }
        }
        return rg
    }

    private fun buildRules() {
        val block = linkedSetOf<String>()
        presetOn.sorted().forEach { block.addAll(Rules.PRESETS[it].rules) }
        customBlock.lines().mapNotNull { Rules.normalize(it) }.forEach { block.add(it) }
        draft.blockRules = block.toMutableList()
        draft.allowRules = customAllow.lines().mapNotNull { Rules.normalize(it) }.distinct().toMutableList()
    }

    private fun summary(v: LinearLayout) {
        collect = {}
        buildRules()
        val names = Policy.launchableApps(this).filter { it.pkg in draft.allowedApps }.joinToString(", ") { it.label }
        v.addView(label("Pregled", 22f, bold = true))
        v.addView(label("Aplikacije: $names, Browser"))
        v.addView(label("Browser: " + if (draft.whitelistMode) "whitelista (${draft.allowRules.size} dozvoljenih)" else "blacklista"))
        v.addView(label("Zabranjeno: ${draft.blockRules.size} pravila"))
        v.addView(label("Filter za cijeli telefon: " + if (draft.dnsFilter) "da" else "ne"))
        v.addView(label("Otključavanje: ${draft.unlockSentences} rečenica + ${formatDelay(draft.unlockDelayMin)}"))
        v.addView(button("🔒 Zaključaj i počni") { finishSetup() }.apply { setPadding(0, dp(16), 0, dp(16)) })
    }

    private fun finishSetup() {
        buildRules()
        draft.setupDone = true
        draft.locked = true
        Store.save(this, draft)
        if (draft.dnsFilter && !Policy.isOwner(this)) {
            VpnService.prepare(this)?.let { startActivityForResult(it, 1); return }
        }
        done()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) { done() }

    private fun done() {
        Thread { Policy.apply(applicationContext) }.start()
        toast("Fokus je zaključan")
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (step > 0) { collect(); step--; render() } }
}
