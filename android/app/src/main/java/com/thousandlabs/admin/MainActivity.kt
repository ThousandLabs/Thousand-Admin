package com.thousandlabs.admin

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject

/**
 * Affiche la page de Thousand Admin, embarquée dans l'appli (aucune page distante n'est ouverte ici),
 * et lui donne accès aux fonctions du téléphone par [Pont].
 */
class MainActivity : Activity() {

    lateinit var web: WebView
        private set
    private lateinit var cadre: FrameLayout
    @Volatile private var partage: String? = null
    private var choixFichier: ValueCallback<Array<Uri>>? = null
    private var demandeCamera: PermissionRequest? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Reglages.init(this)
        appliquerCaptures()
        lirePartage(intent)

        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        cadre = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#0A1122")) }
        web = WebView(this)
        cadre.addView(web, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        cadre.setOnApplyWindowInsetsListener { v, i ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                WindowInsets.CONSUMED
            } else v.onApplyWindowInsets(i)
        }
        setContentView(cadre)

        val pages = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        web.setBackgroundColor(Color.TRANSPARENT)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
            textZoom = 100
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = pages.shouldInterceptRequest(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.host == HOTE) return false
                ouvrir(r.url.toString())
                return true
            }
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                recreate()
                return true
            }
        }
        web.webChromeClient = Chrome()
        web.addJavascriptInterface(Pont(this), "TAN")
        web.loadUrl(ACCUEIL)
        Veille.programmer(this)
    }

    private inner class Chrome : WebChromeClient() {
        override fun onJsAlert(v: WebView, u: String?, m: String?, r: JsResult) = boite(m, r, false)
        override fun onJsConfirm(v: WebView, u: String?, m: String?, r: JsResult) = boite(m, r, true)
        private fun boite(m: String?, r: JsResult, choix: Boolean): Boolean {
            if (isFinishing) { r.cancel(); return true }
            AlertDialog.Builder(this@MainActivity).setMessage(m)
                .setPositiveButton(if (choix) "Confirmer" else "OK") { _, _ -> r.confirm() }
                .apply { if (choix) setNegativeButton("Annuler") { _, _ -> r.cancel() } }
                .setOnCancelListener { r.cancel() }.show()
            return true
        }
        override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            choixFichier?.onReceiveValue(null)
            choixFichier = cb
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            try { @Suppress("DEPRECATION") startActivityForResult(i, FICHIER) } catch (e: ActivityNotFoundException) { choixFichier = null; return false }
            return true
        }
        override fun onPermissionRequest(r: PermissionRequest) = runOnUiThread {
            val video = r.origin.host == HOTE && PermissionRequest.RESOURCE_VIDEO_CAPTURE in r.resources
            when {
                !video -> r.deny()
                checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> r.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                else -> { demandeCamera = r; requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA) }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, res: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(code, res, data)
        if (code == FICHIER) {
            choixFichier?.onReceiveValue(if (res == RESULT_OK) data?.data?.let { arrayOf(it) } else null)
            choixFichier = null
        }
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(code, p, g)
        val ok = g.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (code) {
            CAMERA -> { demandeCamera?.let { if (ok) it.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) else it.deny() }; demandeCamera = null }
            NOTIF -> { Reglages.mettre("notif", ok); Veille.programmer(this); dire("rendu") }
        }
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        lirePartage(i)
        if (partage != null) dire("partage")
    }

    private fun lirePartage(i: Intent?) {
        if (i == null || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val t = when (i.action) {
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        }
        if (!t.isNullOrBlank()) partage = t.take(20_000)
    }

    /** Texte partagé en attente : rendu une seule fois. */
    @Synchronized fun prendrePartage(): String { val t = partage ?: ""; partage = null; return t }

    override fun onResume() {
        super.onResume()
        dire("reprise")
        MiseAJour.reprise(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.taRetour?taRetour():false") { if (it != "true") moveTaskToBack(true) }
    }

    override fun onDestroy() {
        cadre.removeAllViews()
        web.destroy()
        super.onDestroy()
    }

    /** Envoie un événement à la page. */
    fun dire(type: String, o: JSONObject = JSONObject()) = runOnUiThread {
        if (!isDestroyed) web.evaluateJavascript("window.taNative&&taNative(" + JSONObject.quote(type) + "," + o + ")", null)
    }

    fun appliquerCaptures() {
        if (Reglages.lire("captures", true)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun ouvrir(url: String) = runOnUiThread {
        val u = Uri.parse(url)
        if (u.scheme !in listOf("https", "tel")) return@runOnUiThread
        try { startActivity(Intent(if (u.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, u)) }
        catch (e: ActivityNotFoundException) { dire("bio", JSONObject().put("msg", "Aucune application ne peut ouvrir ce lien.")) }
    }

    fun barres(fond: String, clair: Boolean) = runOnUiThread {
        runCatching { cadre.setBackgroundColor(Color.parseColor(fond)) }
        if (Build.VERSION.SDK_INT >= 30) {
            val m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (clair) m else 0, m)
        } else @Suppress("DEPRECATION") {
            window.decorView.systemUiVisibility = if (clair) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        }
    }

    companion object {
        const val HOTE = "appassets.androidplatform.net"
        const val ACCUEIL = "https://$HOTE/assets/index.html"
        const val FICHIER = 1
        const val CAMERA = 2
        const val NOTIF = 3
    }
}
