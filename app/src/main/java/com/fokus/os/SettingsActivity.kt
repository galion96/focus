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
        Thread { Policy.apply(applicationContext) }.start()
        render()
    }

    /** Vraća true ako je radnja dozvoljena; inače objasni korisniku. */
    private fun loosen(): Boolean {
        if (c().isUnlocked) return true
        toast("Ovo popušta pravila: prvo otključaj.")
        return false
    }

    private fun render() {
        val c = c()
        val v = vbox(20)
        v.addView(label("Fokus postavke", 26f, bold = true))
        if (c.isUnlocked) {
            val min = ((c.unlockedUntil - System.currentTimeMillis()) / 60000).coerceAtLeast(0) + 1
            v.addView(label(if (c.locked) "🔓 Otključano još ~$min min" else "🔓 Nije zaključano", 15f, Col.ACCENT))
        } else {
            v.addView(label("🔒 Zaključano. Strože možeš uvijek, blaže tek nakon otključavanja.", 15f, Col.MUTED))
            v.addView(button("Otključaj…") { startActivity(Intent(this, UnlockActivity::class.java)) })
        }
        if (!Policy.isOwner(this)) v.addView(label("⚠️ Fokus nije vlasnik uređaja, pravila se ne provode.", 14f, Col.RED))

        section(v, "Aplikacije")
        for (a in Policy.launchableApps(this)) {
            v.addView(check(a.label, a.pkg in c.allowedApps) { box, on ->
                if (on && !loosen()) { box.isChecked = false; return@check }
                if (on) c.allowedApps.add(a.pkg) else c.allowedApps.remove(a.pkg)
                save(c)
            })
        }

        section(v, "Browser")
        v.addView(check("Whitelist mod (dozvoljene samo stranice s liste)", c.whitelistMode) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.whitelistMode = on; save(c)
        })

        section(v, "Zabranjeno (${c.blockRules.size})")
        for (p in Rules.PRESETS) {
            if (!c.blockRules.containsAll(p.rules)) v.addView(button("+ Zabrani: ${p.name}") {
                p.rules.forEach { if (it !in c.blockRules) c.blockRules.add(it) }; save(c)
            })
        }
        ruleList(v, c.blockRules, removeIsLoosening = true, c)
        addRow(v, "dodaj zabranu, npr. youtube.com/shorts") { r ->
            if (r !in c.blockRules) c.blockRules.add(r); save(c)
        }

        section(v, "Dozvoljeno u whitelist modu (${c.allowRules.size})")
        ruleList(v, c.allowRules, removeIsLoosening = false, c)
        addRow(v, "dodaj dozvoljenu stranicu") { r ->
            if (!c.whitelistMode || loosen()) { if (r !in c.allowRules) c.allowRules.add(r); save(c) }
        }

        section(v, "Filter za cijeli telefon")
        v.addView(check("Blokiraj zabranjene domene i u aplikacijama", c.dnsFilter) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.dnsFilter = on; save(c)
        })

        section(v, "Otključavanje")
        v.addView(stepper("Dužina teksta: ${c.unlockSentences} rečenica", lengths, c.unlockSentences) { nv, harder ->
            if (!harder && !loosen()) return@stepper
            c.unlockSentences = nv; save(c)
        })
        v.addView(stepper("Čekanje: ${formatDelay(c.unlockDelayMin)}", delays, c.unlockDelayMin) { nv, harder ->
            if (!harder && !loosen()) return@stepper
            c.unlockDelayMin = nv; save(c)
        })

        section(v, "Zaštita")
        v.addView(check("Blokiraj USB debugging (uključi tek kad je sve namješteno)", c.blockDebugging) { box, on ->
            if (!on && !loosen()) { box.isChecked = true; return@check }
            c.blockDebugging = on; save(c)
        })

        section(v, "Opasna zona")
        v.addView(button("Deaktiviraj Fokus i vrati telefon u normalu") {
            if (!loosen()) return@button
            AlertDialog.Builder(this)
                .setTitle("Deaktivirati Fokus?")
                .setMessage("Sve aplikacije se vraćaju, ograničenja se brišu i Fokus prestaje biti vlasnik uređaja.")
                .setPositiveButton("Deaktiviraj") { _, _ ->
                    Policy.deactivate(applicationContext); toast("Fokus je deaktiviran"); finish()
                }
                .setNegativeButton("Odustani", null).show()
        })
        screen(v)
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
        row.addView(button("Dodaj") {
            val r = Rules.normalize(e.text.toString())
            if (r == null) toast("Neispravna adresa") else onAdd(r)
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
