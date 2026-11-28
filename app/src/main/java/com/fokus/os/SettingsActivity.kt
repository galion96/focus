package com.fokus.os

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout

/** Pravilo: postrožiti se može uvijek, popustiti samo kad je otključano. */
class SettingsActivity : Activity() {
    private val delays = listOf(0, 60, 1440, 4320, 10080)
    private val lengths = listOf(1, 3, 6, 10, 15)

    override fun onResume() { super.onResume(); render() }

    private fun c() = Store.get(this)

    private fun save(c: Config) {
        Store.save(this, c)
        Thread { Policy.apply(applicationContext, force = true) }.start()
        render()
    }

    /** Vraća true ako je radnja dozvoljena; inače objasni korisniku. */
    private fun loosen(): Boolean {
        if (c().isUnlocked) return true
        toast(getString(R.string.need_unlock))
        return false
    }

    private fun render() {
        val c = c()
        val v = vbox(20)
        v.addView(label(getString(R.string.set_title), 26f, bold = true))
        if (c.isUnlocked) {
            val min = ((c.unlockedUntil - System.currentTimeMillis()) / 60000).coerceAtLeast(0) + 1
            v.addView(label(if (c.locked) getString(R.string.set_unlocked, min.toInt()) else getString(R.string.set_not_locked), 15f, Col.ACCENT))
        } else {
            v.addView(label(getString(R.string.set_locked), 15f, Col.MUTED))
            v.addView(button(getString(R.string.set_unlock_btn)) { startActivity(Intent(this, UnlockActivity::class.java)) })
        }
        if (!Policy.isOwner(this)) v.addView(label(getString(R.string.set_not_owner), 14f, Col.RED))

        section(v, getString(R.string.sec_apps))
        for (a in Policy.launchableApps(this)) {
            v.addView(check(a.label, a.pkg in c.allowedApps) { box, on ->
                if (on && !loosen()) { box.isChecked = false; return@check }
                if (on) c.allowedApps.add(a.pkg) else c.allowedApps.remove(a.pkg)
                save(c)
            })
        }

        section(v, getString(R.string.sec_home))
        val perOpts = listOf(0, 4, 5, 6, 7, 8, 10, 12)
        v.addView(stepper(getString(R.string.home_per_page,
            if (c.perPage == 0) getString(R.string.home_auto) else c.perPage.toString()), perOpts, c.perPage) { nv, _ ->
            c.perPage = nv; save(c)
        })
        v.addView(check(getString(R.string.home_sort_alpha), c.sortAlpha) { _, on -> c.sortAlpha = on; save(c) })
        if (!c.sortAlpha) v.addView(button(getString(R.string.home_edit_order)) {
            startActivity(Intent(this, LauncherActivity::class.java)
                .putExtra(LauncherActivity.EXTRA_EDIT, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        })

        section(v, getString(R.string.browser))
        v.addView(check(getString(R.string.set_whitelist), c.whitelistMode) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.whitelistMode = on; save(c)
        })

        v.addView(check(getString(R.string.guard_check), c.shortsGuard) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.shortsGuard = on; save(c)
        })
        if (c.shortsGuard) {
            val ok = ShortsGuardService.isEnabled(this)
            v.addView(label(getString(if (ok) R.string.guard_status_on else R.string.guard_status_off), 13f,
                if (ok) Col.ACCENT else Col.RED).apply { setPadding(dp(40), 0, 0, dp(4)) })
            if (!ok) v.addView(button(getString(R.string.guard_enable_btn)) { openAccessibility() })
        }

        section(v, getString(R.string.sec_blocked, c.blockRules.size))
        for (p in Rules.PRESETS) {
            if (!c.blockRules.containsAll(p.rules)) v.addView(button(getString(R.string.set_block_pack, getString(p.nameRes))) {
                p.rules.forEach { if (it !in c.blockRules) c.blockRules.add(it) }; save(c)
            })
        }
        ruleList(v, c.blockRules, removeIsLoosening = true, c)
        addRow(v, getString(R.string.hint_add_block)) { r ->
            if (r !in c.blockRules) c.blockRules.add(r); save(c)
        }

        section(v, getString(R.string.sec_allowed, c.allowRules.size))
        ruleList(v, c.allowRules, removeIsLoosening = false, c)
        addRow(v, getString(R.string.hint_add_allow)) { r ->
            if (!c.whitelistMode || loosen()) { if (r !in c.allowRules) c.allowRules.add(r); save(c) }
        }

        section(v, getString(R.string.sec_dns))
        v.addView(check(getString(R.string.set_dns), c.dnsFilter) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.dnsFilter = on; save(c)
        })

        section(v, getString(R.string.bloat_title))
        v.addView(label(getString(R.string.bloat_body), 14f, Col.MUTED))
        bloatChecks(v, c) { save(c) }

        section(v, getString(R.string.sec_unlock))
        v.addView(stepper(getString(R.string.set_len, c.unlockSentences), lengths, c.unlockSentences) { nv, harder ->
            if (!harder && !loosen()) return@stepper
            c.unlockSentences = nv; save(c)
        })
        v.addView(stepper(getString(R.string.set_wait, formatDelay(c.unlockDelayMin)), delays, c.unlockDelayMin) { nv, harder ->
            if (!harder && !loosen()) return@stepper
            c.unlockDelayMin = nv; save(c)
        })

        section(v, getString(R.string.sec_protect))
        v.addView(check(getString(R.string.set_block_debug), c.blockDebugging) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.blockDebugging = on; save(c)
        })
        v.addView(check(getString(R.string.set_strict_installs), c.strictInstalls) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.strictInstalls = on; save(c)
        })

        section(v, getString(R.string.sec_danger))
        v.addView(button(getString(R.string.set_deactivate)) {
            if (!loosen()) return@button
            AlertDialog.Builder(this)
                .setTitle(R.string.deact_title)
                .setMessage(R.string.deact_msg)
                .setPositiveButton(R.string.deact_ok) { _, _ ->
                    val app = applicationContext
                    Thread {
                        Policy.deactivate(app)
                        runOnUiThread { toast(getString(R.string.deact_done)); finish() }
                    }.start()
                }
                .setNegativeButton(R.string.cancel, null).show()
        })
        screen(v, keepScroll = true)
    }

    private fun openAccessibility() {
        try { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
    }

    private fun section(v: LinearLayout, title: String) {
        v.addView(label(title, 18f, Col.ACCENT, bold = true).apply { setPadding(0, dp(22), 0, dp(4)) })
    }

    private fun ruleList(v: LinearLayout, rules: MutableList<String>, removeIsLoosening: Boolean, c: Config) {
        for (r in rules.toList()) {
            val row = hbox()
            row.addView(label(r, 15f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(button("✕") {
                if (removeIsLoosening && !loosen()) return@button
                rules.remove(r); save(c)
            })
            v.addView(row)
        }
    }

    private fun addRow(v: LinearLayout, hint: String, onAdd: (String) -> Unit) {
        val row = hbox()
        val e = EditText(this).apply {
            this.hint = hint; setTextColor(Col.FG); setHintTextColor(Col.MUTED)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        row.addView(e, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(button(getString(R.string.add)) {
            val r = Rules.normalize(e.text.toString())
            if (r == null) toast(getString(R.string.invalid_address)) else onAdd(r)
        })
        v.addView(row)
    }

    /** [−] i [+] kroz listu vrijednosti; "harder" = veća vrijednost. */
    private fun stepper(text: String, values: List<Int>, current: Int, set: (Int, Boolean) -> Unit): LinearLayout {
        val row = hbox()
        row.addView(label(text, 15f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val idx = values.indexOf(current).let { if (it < 0) 0 else it }
        row.addView(button("−") { if (idx > 0) set(values[idx - 1], false) })
        row.addView(button("+") { if (idx < values.size - 1) set(values[idx + 1], true) })
        return row
    }
}
