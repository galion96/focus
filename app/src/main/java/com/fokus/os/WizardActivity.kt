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
        Config().also { it.allowedApps.addAll(Policy.suggested(this)); it.bloatGroups.addAll(Bloat.DEFAULT_ON) }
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
        v.addView(label(getString(R.string.wiz_step, step + 1), 13f, Col.MUTED))
        when (step) {
            0 -> welcome(v)
            1 -> apps(v)
            2 -> browser(v)
            3 -> dns(v)
            4 -> unlock(v)
            5 -> summary(v)
        }
        val nav = hbox()
        if (step > 0) nav.addView(button(getString(R.string.back)) { collect(); step--; render() })
        if (step < 5) nav.addView(button(getString(R.string.next)) { collect(); step++; render() })
        v.addView(nav)
        screen(v)
    }

    // čuva unos iz tekstualnih polja prije prelaska na drugi korak
    private var collect: () -> Unit = {}

    private fun welcome(v: LinearLayout) {
        collect = {}
        v.addView(label(getString(R.string.wiz_welcome_title), 28f, bold = true))
        v.addView(label(getString(R.string.wiz_welcome_body)))
        if (Policy.isOwner(this)) {
            v.addView(label(getString(R.string.wiz_owner_ok), 15f, Col.ACCENT))
        } else {
            v.addView(label(getString(R.string.wiz_owner_missing), 15f, Col.RED))
            v.addView(label("adb shell dpm set-device-owner com.fokus.os/.FokusAdmin", 14f, Col.FG).apply {
                typeface = android.graphics.Typeface.MONOSPACE
            })
            v.addView(label(getString(R.string.wiz_owner_accounts), 14f, Col.MUTED))
        }
    }

    private fun apps(v: LinearLayout) {
        collect = {}
        v.addView(label(getString(R.string.wiz_apps_title), 22f, bold = true))
        v.addView(label(getString(R.string.wiz_apps_body), 14f, Col.MUTED))
        for (a in Policy.launchableApps(this)) {
            v.addView(check(a.label, a.pkg in draft.allowedApps) { _, on ->
                if (on) draft.allowedApps.add(a.pkg) else draft.allowedApps.remove(a.pkg)
            })
        }
    }

    private fun browser(v: LinearLayout) {
        v.addView(label(getString(R.string.browser), 22f, bold = true))
        val rg = RadioGroup(this)
        val bl = RadioButton(this).apply { text = getString(R.string.mode_blacklist); setTextColor(Col.FG); id = View.generateViewId() }
        val wl = RadioButton(this).apply { text = getString(R.string.mode_whitelist); setTextColor(Col.FG); id = View.generateViewId() }
        rg.addView(bl); rg.addView(wl)
        rg.check(if (draft.whitelistMode) wl.id else bl.id)
        rg.setOnCheckedChangeListener { _, id -> draft.whitelistMode = id == wl.id }
        v.addView(rg)

        v.addView(label(getString(R.string.wiz_block_packs), 17f, bold = true))
        Rules.PRESETS.forEachIndexed { i, p ->
            v.addView(check(getString(p.nameRes), i in presetOn) { _, on -> if (on) presetOn.add(i) else presetOn.remove(i) })
        }
        v.addView(check(getString(R.string.guard_check), draft.shortsGuard) { _, on -> draft.shortsGuard = on })
        v.addView(label(getString(R.string.guard_body), 13f, Col.MUTED).apply { setPadding(dp(40), 0, 0, dp(10)) })
        v.addView(label(getString(R.string.wiz_custom_block), 14f, Col.MUTED))
        val eb = multi(customBlock); v.addView(eb)
        v.addView(label(getString(R.string.wiz_custom_allow), 14f, Col.MUTED))
        val ea = multi(customAllow.ifEmpty { draft.allowRules.joinToString("\n") }); v.addView(ea)
        collect = { customBlock = eb.text.toString(); customAllow = ea.text.toString() }
    }

    private fun multi(initial: String) = EditText(this).apply {
        setText(initial); setTextColor(Col.FG); setHintTextColor(Col.MUTED)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_URI
        minLines = 3; hint = getString(R.string.hint_example)
    }

    private fun dns(v: LinearLayout) {
        collect = {}
        v.addView(label(getString(R.string.wiz_dns_title), 22f, bold = true))
        v.addView(label(getString(R.string.wiz_dns_body), 14f, Col.MUTED))
        v.addView(check(getString(R.string.wiz_dns_check), draft.dnsFilter) { _, on -> draft.dnsFilter = on })
        v.addView(label(getString(R.string.bloat_title), 22f, bold = true).apply { setPadding(0, dp(24), 0, dp(4)) })
        v.addView(label(getString(R.string.bloat_body), 14f, Col.MUTED))
        bloatChecks(v, draft) { }
        v.addView(label(getString(R.string.sec_protect), 22f, bold = true).apply { setPadding(0, dp(24), 0, dp(4)) })
        v.addView(check(getString(R.string.set_block_debug), draft.blockDebugging) { _, on -> draft.blockDebugging = on })
        v.addView(check(getString(R.string.set_strict_installs), draft.strictInstalls) { _, on -> draft.strictInstalls = on })
    }

    private fun unlock(v: LinearLayout) {
        collect = {}
        v.addView(label(getString(R.string.wiz_unlock_title), 22f, bold = true))
        v.addView(label(getString(R.string.wiz_unlock_body), 14f, Col.MUTED))
        v.addView(label(getString(R.string.wiz_text_length), 17f, bold = true))
        v.addView(radios(listOf(1 to getString(R.string.len_1), 3 to getString(R.string.len_3), 6 to getString(R.string.len_6), 10 to getString(R.string.len_10)),
            draft.unlockSentences) { draft.unlockSentences = it })
        v.addView(label(getString(R.string.wiz_wait), 17f, bold = true))
        v.addView(radios(listOf(0 to getString(R.string.wait_0), 60 to getString(R.string.wait_60), 1440 to getString(R.string.wait_1440), 4320 to getString(R.string.wait_4320)),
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
        v.addView(label(getString(R.string.wiz_summary), 22f, bold = true))
        v.addView(label(getString(R.string.sum_apps, names)))
        v.addView(label(if (draft.whitelistMode) getString(R.string.sum_browser_wl, draft.allowRules.size) else getString(R.string.sum_browser_bl)))
        v.addView(label(getString(R.string.sum_blocked, draft.blockRules.size)))
        v.addView(label(getString(R.string.sum_dns, getString(if (draft.dnsFilter) R.string.yes else R.string.no))))
        v.addView(label(getString(R.string.sum_unlock, draft.unlockSentences, formatDelay(draft.unlockDelayMin))))
        v.addView(button(getString(R.string.wiz_lock)) { finishSetup() }.apply { setPadding(0, dp(16), 0, dp(16)) })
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
        toast(getString(R.string.locked_toast))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (step > 0) { collect(); step--; render() } }
}
