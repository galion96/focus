package com.fokus.os

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class UnlockActivity : Activity() {
    companion object {
        const val WINDOW_MS = 15 * 60 * 1000L          // koliko dugo traje otključano stanje
        const val CLAIM_MS = 24 * 60 * 60 * 1000L      // koliko dugo nakon čekanja možeš preuzeti otključavanje

        private val SENTENCES = listOf(
            "Svjesno odlučujem da popuštam pravila koja sam sam postavio kad sam bio miran i odmoran.",
            "Ako ovo radim iz dosade, umora ili navike, bolje je da odložim telefon i odem prošetati.",
            "Moje vrijeme je ograničeno i svaka minuta koju dam beskonačnom skrolanju ne vraća se nazad.",
            "Pravila nisu kazna nego dogovor sa samim sobom koji me štiti od trenutnih poriva.",
            "Prije nego nastavim pitam se hoću li za sat vremena biti zadovoljan ovom odlukom.",
            "Ljudi oko mene zaslužuju moju pažnju više nego ekran koji je napravljen da je krade.",
            "Dobar dan se sastoji od malih odluka, a ova odluka je jedna od njih.",
            "Ako mi ova promjena zaista treba za posao ili obavezu, slobodno je napravim i vratim pravila poslije.",
            "Nijedna aplikacija nije napravljena da bih ja bio sretniji, nego da bih ostao što duže u njoj.",
            "Dosada nije neprijatelj, iz dosade nastaju ideje, odmor i razgovori.",
            "Kad sam postavljao ova pravila znao sam tačno zašto to radim i zašto mi je to važno.",
            "Večer je za odmor i porodicu, a ne za vijesti, komentare i kratke videe.",
            "Mogu se vratiti ovome sutra ujutro kad budem odmoran i kad budem jasnije razmišljao.",
            "Telefon je alat koji koristim ja, a ne nešto što koristi mene.",
            "Svaki put kad izdržim poriv, sljedeći put je lakše.",
        )
    }

    private lateinit var target: String
    private var guard = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        val c = Store.get(this)
        val now = System.currentTimeMillis()
        val v = vbox(24)
        v.addView(label("Otključavanje", 26f, bold = true))

        when {
            c.isUnlocked -> {
                val min = ((c.unlockedUntil - now) / 60000).coerceAtLeast(0) + 1
                v.addView(label("🔓 Otključano još ~$min min. Sad možeš popuštati pravila u postavkama.", 16f, Col.ACCENT))
                v.addView(button("Otvori postavke") { openSettings() })
                v.addView(button("🔒 Zaključaj odmah") {
                    c.unlockedUntil = 0; Store.save(this, c); render()
                })
            }
            c.unlockReadyAt > 0 && now < c.unlockReadyAt -> {
                val at = SimpleDateFormat("EEE HH:mm", Locale("hr")).format(Date(c.unlockReadyAt))
                v.addView(label("⏳ Tekst je prepisan. Otključavanje je dostupno od: $at", 17f))
                v.addView(label("Ako se predomisliš, otkaži. Za ponovni zahtjev ćeš opet morati prepisati tekst.", 14f, Col.MUTED))
                v.addView(button("Otkaži zahtjev") {
                    c.unlockReadyAt = 0; Store.save(this, c); render()
                })
            }
            c.unlockReadyAt > 0 && now < c.unlockReadyAt + CLAIM_MS -> {
                c.unlockReadyAt = 0
                c.unlockedUntil = now + WINDOW_MS
                Store.save(this, c)
                openSettings(); return
            }
            else -> {
                if (c.unlockReadyAt > 0) { c.unlockReadyAt = 0; Store.save(this, c) }
                typing(v, c)
            }
        }
        screen(v)
    }

    private fun typing(v: android.widget.LinearLayout, c: Config) {
        target = SENTENCES.shuffled().take(c.unlockSentences.coerceIn(1, SENTENCES.size)).joinToString(" ")
        v.addView(label("Ručno prepiši tekst ispod, slovo po slovo (lijepljenje i swipe nisu dozvoljeni, kvačice nisu bitne)." +
            (if (c.unlockDelayMin > 0) " Nakon toga čekaš ${formatDelay(c.unlockDelayMin)}." else ""), 14f, Col.MUTED))
        v.addView(label(target, 18f).apply { setTextIsSelectable(false); setPadding(0, dp(12), 0, dp(12)) })
        val status = label("0 / ${target.length}", 14f, Col.MUTED)
        val input = EditText(this).apply {
            setTextColor(Col.FG)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            isLongClickable = false
            setTextIsSelectable(false)
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            val noMenu = object : ActionMode.Callback {
                override fun onCreateActionMode(m: ActionMode?, menu: Menu?) = false
                override fun onPrepareActionMode(m: ActionMode?, menu: Menu?) = false
                override fun onActionItemClicked(m: ActionMode?, item: MenuItem?) = false
                override fun onDestroyActionMode(m: ActionMode?) {}
            }
            customSelectionActionModeCallback = noMenu
            customInsertionActionModeCallback = noMenu
            minLines = 4
        }
        input.addTextChangedListener(object : TextWatcher {
            var pasted = false
            override fun beforeTextChanged(s: CharSequence?, st: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, before: Int, count: Int) {
                if (!guard && count - before > 2) pasted = true
            }
            override fun afterTextChanged(s: Editable?) {
                if (guard) return
                if (pasted) {
                    pasted = false; guard = true; input.setText(""); guard = false
                    toast("Lijepljenje nije dozvoljeno, kreni ispočetka.")
                    return
                }
                check(s.toString(), status, c)
            }
        })
        v.addView(input)
        v.addView(status)
    }

    // kvačice se ignoriraju jer neke tipkovnice u ovom modu nemaju č/ć/š/ž/đ
    private fun norm(s: String) = s.lowercase()
        .replace('č', 'c').replace('ć', 'c').replace('š', 's').replace('ž', 'z').replace("đ", "dj")
        .replace(Regex("\\s+"), " ").trimStart()

    private fun check(typed: String, status: TextView, c: Config) {
        val t = norm(typed); val goal = norm(target)
        if (t.trimEnd() == goal.trimEnd()) { success(c); return }
        if (goal.startsWith(t)) {
            status.text = "${t.length} / ${goal.length}"; status.setTextColor(Col.MUTED)
        } else {
            status.text = "Greška, ispravi zadnje slovo (${t.length} / ${goal.length})"; status.setTextColor(Col.RED)
        }
    }

    private fun success(c: Config) {
        val now = System.currentTimeMillis()
        if (c.unlockDelayMin <= 0) {
            c.unlockedUntil = now + WINDOW_MS
            Store.save(this, c)
            openSettings()
        } else {
            c.unlockReadyAt = now + c.unlockDelayMin * 60_000L
            Store.save(this, c)
            render()
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }
}
