package com.fokus.os

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import kotlin.math.abs

/** Početni ekran: tražilica, stranice (swipe ili ‹ ›), dugi pritisak = uređivanje rasporeda. */
class LauncherActivity : Activity() {
    private data class Item(val key: String, val label: String, val open: () -> Unit)

    companion object {
        const val BROWSER_KEY = "@browser"
        const val EXTRA_EDIT = "edit"
    }

    private lateinit var area: FrameLayout
    private lateinit var search: EditText
    private lateinit var pager: TextView
    private lateinit var prev: TextView
    private lateinit var next: TextView
    private lateinit var warning: TextView
    private var page = 0
    private var query = ""
    private var editMode = false
    private var items: List<Item> = emptyList()
    private lateinit var gestures: GestureDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Col.BG)
            setPadding(dp(28), dp(48), dp(28), dp(16))
            isFocusableInTouchMode = true   // da tražilica ne dobije fokus sama od sebe
        }
        root.addView(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            textSize = 56f; setTextColor(Col.FG)
        })
        root.addView(TextClock(this).apply {
            val f = android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEdMMMM")
            format24Hour = f; format12Hour = f
            textSize = 16f; setTextColor(Col.MUTED)
        })
        search = EditText(this).apply {
            hint = getString(R.string.search_hint); setSingleLine()
            textSize = 18f; setTextColor(Col.FG); setHintTextColor(Col.MUTED)
            background = null; setPadding(0, dp(18), 0, dp(10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { query = s.toString().trim(); page = 0; render() }
            })
            setOnEditorActionListener { _, _, _ -> visible().firstOrNull()?.open?.invoke(); true }
        }
        root.addView(search)
        warning = label("", 15f, Col.RED).apply {
            visibility = View.GONE
            setOnClickListener {
                try { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
            }
        }
        root.addView(warning)
        area = FrameLayout(this)
        root.addView(area, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        prev = label("‹", 28f, Col.MUTED).apply { setPadding(dp(4), 0, dp(16), 0); setOnClickListener { flip(-1) } }
        pager = label("", 14f, Col.MUTED)
        next = label("›", 28f, Col.MUTED).apply { setPadding(dp(16), 0, dp(4), 0); setOnClickListener { flip(1) } }
        bottom.addView(prev); bottom.addView(pager); bottom.addView(next)
        bottom.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bottom.addView(label(getString(R.string.settings_link), 15f, Col.MUTED).apply {
            setOnClickListener { startActivity(Intent(this@LauncherActivity, SettingsActivity::class.java)) }
        })
        root.addView(bottom)
        setContentView(root)

        gestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (editMode || e1 == null) return false
                val dx = e2.x - e1.x
                if (abs(dx) > dp(80) && abs(dx) > abs(e2.y - e1.y) * 1.5f) { flip(if (dx < 0) 1 else -1); return true }
                return false
            }
        })
        area.addOnLayoutChangeListener { _, _, top, _, bottomY, _, oldTop, _, oldBottom ->
            if (bottomY - top != oldBottom - oldTop) area.post { render() }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (gestures.onTouchEvent(ev) && ev.action == MotionEvent.ACTION_UP) {
            // swipe je obrađen; poništi klik na aplikaciju ispod prsta
            ev.action = MotionEvent.ACTION_CANCEL
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        val c = Store.get(this)
        if (!c.setupDone) {
            startActivity(Intent(this, WizardActivity::class.java))
            return
        }
        loadItems(); render()
        Thread { Policy.apply(applicationContext); runOnUiThread { loadItems(); render() } }.start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_EDIT, false)) { editMode = true; render() }
    }

    override fun onPause() {
        super.onPause()
        // svaki povratak na početni ekran kreće ispočetka
        if (intent?.getBooleanExtra(EXTRA_EDIT, false) == true) intent.removeExtra(EXTRA_EDIT) else editMode = false
        if (search.text.isNotEmpty()) search.setText("")
        page = 0
        hideKeyboard()
    }

    private fun loadItems() {
        val c = Store.get(this)
        val apps = Policy.launchableApps(this)
            .filter { it.pkg in c.allowedApps && packageManager.getLaunchIntentForPackage(it.pkg) != null }
            .map { a -> Item(a.pkg, a.label) { launch(a.pkg) } }
        val all = apps + Item(BROWSER_KEY, getString(R.string.browser)) {
            startActivity(Intent(this, BrowserActivity::class.java))
        }
        val order = c.appOrder
        items = if (c.sortAlpha) all.sortedBy { it.label.lowercase() } else all.sortedWith(compareBy<Item>(
            { order.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } },
            { it.label.lowercase() },
        ))
        val ytHidden = Policy.youtubeNeedsGuard(this, c)
        warning.text = getString(R.string.guard_launcher_warning)
        warning.visibility = if (ytHidden) View.VISIBLE else View.GONE
    }

    private fun visible(): List<Item> =
        if (query.isEmpty()) items else items.filter { it.label.contains(query, ignoreCase = true) }

    private fun rowHeight(): Int {
        val t = TextView(this).apply { textSize = 26f }
        return t.lineHeight + dp(20)
    }

    /** Koliko aplikacija po stranici: iz postavki, ili automatski koliko stane uz normalnu veličinu slova. */
    private fun perPage(): Int {
        val fixed = Store.get(this).perPage
        return if (fixed > 0) fixed else (area.height / rowHeight()).coerceAtLeast(1)
    }

    /** Veličina slova: 26sp, ili manja ako izabrani broj po stranici inače ne bi stao. */
    private fun rowTextSp(): Float {
        val fixed = Store.get(this).perPage
        if (fixed <= 0 || area.height == 0) return 26f
        val rowPx = area.height / fixed - dp(20)
        val sp = rowPx / resources.displayMetrics.scaledDensity / 1.2f
        return sp.coerceIn(12f, 26f)
    }

    private fun flip(d: Int) {
        val pages = pageCount()
        if (pages <= 1) return
        page = (page + d).coerceIn(0, pages - 1)
        render()
    }

    private fun pageCount(): Int {
        val n = visible().size
        return if (n == 0) 1 else (n + perPage() - 1) / perPage()
    }

    private fun render() {
        area.removeAllViews()
        if (editMode) { renderEdit(); return }
        search.visibility = View.VISIBLE
        if (area.height == 0) return
        val list = visible()
        val per = perPage()
        val pages = pageCount()
        page = page.coerceIn(0, pages - 1)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (it in list.drop(page * per).take(per)) {
            col.addView(label(it.label, rowTextSp()).apply {
                setPadding(0, dp(10), 0, dp(10))
                maxLines = 1
                setOnClickListener { _ -> it.open() }
                setOnLongClickListener {
                if (Store.get(this@LauncherActivity).sortAlpha) toast(getString(R.string.home_alpha_hint))
                else { editMode = true; hideKeyboard(); render() }
                true
            }
            })
        }
        if (list.isEmpty() && query.isNotEmpty()) col.addView(label(getString(R.string.search_none), 16f, Col.MUTED))
        area.addView(col)
        val show = pages > 1
        pager.text = if (show) getString(R.string.page_of, page + 1, pages) else ""
        prev.visibility = if (show) View.VISIBLE else View.INVISIBLE
        next.visibility = if (show) View.VISIBLE else View.INVISIBLE
        prev.alpha = if (page > 0) 1f else 0.3f
        next.alpha = if (page < pages - 1) 1f else 0.3f
    }

    /** Uređivanje rasporeda: sve aplikacije u jednoj listi s ▲ ▼. */
    private fun renderEdit() {
        search.visibility = View.GONE
        pager.text = ""; prev.visibility = View.INVISIBLE; next.visibility = View.INVISIBLE
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(getString(R.string.edit_hint), 14f, Col.MUTED))
        items.forEachIndexed { i, it ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(label(it.label, 20f).apply { maxLines = 1 },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(label("▲", 22f, if (i > 0) Col.FG else Col.BG).apply {
                setPadding(dp(18), dp(8), dp(18), dp(8)); setOnClickListener { move(i, -1) }
            })
            row.addView(label("▼", 22f, if (i < items.size - 1) Col.FG else Col.BG).apply {
                setPadding(dp(18), dp(8), dp(8), dp(8)); setOnClickListener { move(i, 1) }
            })
            col.addView(row)
        }
        col.addView(button(getString(R.string.edit_done)) { editMode = false; render() })
        val sv = ScrollView(this).apply { addView(col) }
        area.addView(sv)
    }

    private fun move(i: Int, d: Int) {
        val j = i + d
        if (j < 0 || j >= items.size) return
        val m = items.toMutableList()
        val t = m[i]; m[i] = m[j]; m[j] = t
        items = m
        val c = Store.get(this)
        c.appOrder = m.map { it.key }.toMutableList()
        Store.save(this, c)
        val sv = area.getChildAt(0) as? ScrollView
        val y = sv?.scrollY ?: 0
        render()
        (area.getChildAt(0) as? ScrollView)?.let { s -> s.post { s.scrollTo(0, y) } }
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
    }

    private fun launch(pkg: String) {
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) toast(getString(R.string.app_unavailable)) else startActivity(i)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            editMode -> { editMode = false; render() }
            query.isNotEmpty() -> search.setText("")
            page > 0 -> { page = 0; render() }
        }
    }
}
