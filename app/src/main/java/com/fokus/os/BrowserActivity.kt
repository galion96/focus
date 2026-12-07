package com.fokus.os

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout

class BrowserActivity : Activity() {
    companion object { const val HOME = "https://duckduckgo.com/" }

    private lateinit var web: WebView
    private lateinit var bar: EditText
    private var fileCb: ValueCallback<Array<Uri>>? = null
    /** URL-ovi koji su se odmah preusmjerili dalje; "Natrag" ih preskače da ne vrate korisnika naprijed. */
    private val redirects = HashSet<String>()
    private var lastUrl: String? = null
    private var lastAt = 0L

    private val cfg get() = Store.get(this)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Col.BG) }
        bar = EditText(this).apply {
            setSingleLine(); setTextColor(Col.FG); setHintTextColor(Col.MUTED); hint = getString(R.string.br_hint)
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setOnEditorActionListener { _, _, _ -> go(text.toString()); true }
        }
        web = WebView(this)
        root.addView(bar)
        root.addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(false)
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val url = req.url.toString()
                val scheme = req.url.scheme?.lowercase() ?: return true
                if (scheme == "http" || scheme == "https") {
                    if (!Rules.isAllowed(cfg, url)) { showBlocked(url); return true }
                    return false
                }
                return handleExternal(req.url)
            }

            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                val url = req.url.toString()
                if (req.isForMainFrame) {
                    if (!Rules.isAllowed(cfg, url)) return html(blockedHtml(url))
                } else {
                    // iframe/frame se provjerava punim pravilima (whitelist i putanje), ne samo po domeni
                    val dest = req.requestHeaders?.entries?.firstOrNull { it.key.equals("Sec-Fetch-Dest", true) }?.value
                    if ((dest == "iframe" || dest == "frame") && !Rules.isAllowed(cfg, url)) return html(blockedHtml(url))
                    val host = req.url.host ?: return null
                    if (Rules.hostBlocked(cfg, host)) return WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
                }
                return null
            }

            // SPA navigacija (npr. YouTube → Shorts) ne učitava novu stranicu, pa provjeravamo i ovdje
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                val now = System.currentTimeMillis()
                val prev = lastUrl
                if (!isReload && prev != null && prev != url && now - lastAt < 1200) redirects += prev
                lastUrl = url; lastAt = now
                if (url.startsWith("http") && !Rules.isAllowed(cfg, url)) showBlocked(url)
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (url.startsWith("http")) bar.setText(url)
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                return try { startActivityForResult(params.createIntent(), 7); true }
                catch (e: ActivityNotFoundException) { fileCb = null; false }
            }
        }
        web.setDownloadListener { url, ua, cd, mime, _ ->
            try {
                val name = URLUtil.guessFileName(url, cd, mime)
                val r = DownloadManager.Request(Uri.parse(url))
                    .addRequestHeader("User-Agent", ua)
                    .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                getSystemService(DownloadManager::class.java).enqueue(r)
                toast(getString(R.string.br_downloading, name))
            } catch (e: Exception) { toast(getString(R.string.br_download_failed)) }
        }

        val start = intent?.dataString
        if (savedInstanceState != null) web.restoreState(savedInstanceState) else go(start ?: HOME)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { go(it) }
    }

    private fun go(input: String) {
        val s = input.trim()
        if (s.isEmpty()) return
        val url = when {
            s.startsWith("http://") || s.startsWith("https://") -> s
            !s.contains(' ') && s.contains('.') -> "https://$s"
            else -> "https://duckduckgo.com/?q=" + Uri.encode(s)
        }
        if (Rules.isAllowed(cfg, url)) web.loadUrl(url) else showBlocked(url)
        web.requestFocus()
    }

    /** tel:, mailto:, whatsapp: i slično šaljemo aplikacijama; trgovine i intent:// linkove blokiramo. */
    private fun handleExternal(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return true
        if (scheme == "intent") {
            try {
                val i = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                val fb = i.getStringExtra("browser_fallback_url")
                if (fb != null) go(fb)
            } catch (_: Exception) {}
            return true
        }
        if (scheme == "market") return true
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) { toast(getString(R.string.br_no_app)) }
        return true
    }

    private fun showBlocked(url: String) {
        runOnUiThread {
            web.stopLoading()
            web.loadDataWithBaseURL(null, blockedHtml(url), "text/html", "utf-8", null)
            bar.setText(url)
        }
    }

    private fun html(s: String) = WebResourceResponse("text/html", "utf-8", s.byteInputStream())

    private fun blockedHtml(url: String): String {
        val safe = url.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>body{background:#101010;color:#ededed;font-family:sans-serif;padding:48px 24px}
            h1{font-size:26px}p{color:#8a8a8a;word-break:break-all}</style></head>
            <body><h1>${getString(R.string.br_blocked_title)}</h1><p>$safe</p>
            <p>${getString(R.string.br_blocked_body)}</p></body></html>"""
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 7) {
            fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCb = null
        }
    }

    /**
     * "Natrag" preskače stavke povijesti koje bi odmah opet otišle naprijed ili na blokadu:
     * stranicu "Blokirano", blokirane URL-ove (npr. Shorts na YouTubeu, inače petlja),
     * preusmjeravanja i duplikate trenutne stranice.
     */
    private fun backSteps(): Int {
        val list = web.copyBackForwardList()
        val cur = list.currentIndex
        val curUrl = list.currentItem?.url
        var i = cur - 1
        while (i >= 0) {
            val u = list.getItemAtIndex(i)?.url ?: ""
            val skip = !u.startsWith("http") || u == curUrl || u in redirects ||
                u.startsWith("https://duckduckgo.com/l/") || !Rules.isAllowed(cfg, u)
            if (!skip) return cur - i
            i--
        }
        return 0
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val n = backSteps()
        if (n > 0) { lastUrl = null; web.goBackOrForward(-n) } else super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
