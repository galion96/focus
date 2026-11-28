package com.fokus.os

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

object Col {
    const val BG = 0xFF101010.toInt()
    const val FG = 0xFFEDEDED.toInt()
    const val MUTED = 0xFF8A8A8A.toInt()
    const val ACCENT = 0xFF8FC79A.toInt()
    const val RED = 0xFFE07070.toInt()
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(s: CharSequence, sp: Float = 16f, color: Int = Col.FG, bold: Boolean = false) =
    TextView(this).apply {
        text = s; textSize = sp; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(6), 0, dp(6))
    }

fun Context.button(s: String, onClick: () -> Unit) = Button(this).apply {
    text = s; isAllCaps = false; setOnClickListener { onClick() }
}

fun Context.check(s: String, checked: Boolean, onChange: (CheckBox, Boolean) -> Unit) = CheckBox(this).apply {
    text = s; textSize = 16f; setTextColor(Col.FG); isChecked = checked
    buttonTintList = ColorStateList.valueOf(Col.ACCENT)
    setPadding(dp(4), dp(6), 0, dp(6))
    setOnCheckedChangeListener { b, v -> onChange(b as CheckBox, v) }
}

fun Context.vbox(pad: Int = 20) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}

fun Context.hbox() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

/** Postavlja sadržaj u ScrollView; ako je ekran već prikazan, zadrži poziciju skrolanja. */
fun Activity.screen(content: View, keepScroll: Boolean = false) {
    val old = (findViewById<View>(android.R.id.content) as? android.view.ViewGroup)?.getChildAt(0) as? ScrollView
    val y = if (keepScroll) old?.scrollY ?: 0 else 0
    val sv = ScrollView(this)
    sv.setBackgroundColor(Col.BG)
    sv.addView(content)
    setContentView(sv)
    if (y > 0) sv.post { sv.scrollTo(0, y) }
}

fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

/** Checkboxovi za grupe pozadinskih aplikacija; prikazuje koliko ih je instalirano. */
fun Context.bloatChecks(v: android.widget.LinearLayout, c: Config, onChange: () -> Unit) {
    for (g in Bloat.GROUPS) {
        val n = Bloat.installed(this, g).size
        v.addView(check(getString(g.nameRes) + "  (" + n + ")", g.id in c.bloatGroups) { _, on ->
            if (on) c.bloatGroups.add(g.id) else c.bloatGroups.remove(g.id)
            onChange()
        })
        v.addView(label(getString(g.descRes), 13f, Col.MUTED).apply { setPadding(dp(40), 0, 0, dp(6)) })
    }
}

fun Context.formatDelay(min: Int): String = when {
    min == 0 -> getString(R.string.delay_none)
    min < 60 -> getString(R.string.delay_min, min)
    min % 1440 == 0 -> getString(R.string.delay_days, min / 1440)
    else -> getString(R.string.delay_hours, min / 60)
}
