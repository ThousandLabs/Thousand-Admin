package com.thousandlabs.admin

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Mises à jour depuis les versions publiées sur GitHub. Android refuse tout fichier signé par une autre clé. */
object MiseAJour {
    private const val API = "https://api.github.com/repos/ThousandLabs/Thousand-Admin/releases/latest"
    private var ecran = WeakReference<MainActivity>(null)
    @Volatile private var occupe = false
    private var version = 0
    private var lien = ""

    private fun dire(etat: String, f: JSONObject.() -> Unit = {}) { ecran.get()?.dire("maj", JSONObject().put("etat", etat).put("version", "3.$version").apply(f)) }

    /** Au retour dans l'appli : vérification silencieuse, au plus une fois par demi-heure. */
    fun reprise(a: MainActivity) {
        ecran = WeakReference(a)
        if (System.currentTimeMillis() - Reglages.nombre("maj") > 30 * 60_000) verifier(a, true)
    }

    /** La page vient de se charger : une réponse arrivée avant elle était perdue, on la redonne ou on vérifie. */
    fun page(a: MainActivity) {
        ecran = WeakReference(a)
        if (lien.isNotEmpty() && version > BuildConfig.VERSION_CODE) dire("dispo") else verifier(a, true)
    }

    fun verifier(a: MainActivity, discret: Boolean) {
        ecran = WeakReference(a)
        if (occupe) return
        occupe = true
        if (!discret) dire("verif")
        thread {
            try {
                val c = ouvrir(API)
                val o = try { if (c.responseCode == 404) null else JSONObject(c.inputStream.bufferedReader().readText()) } finally { c.disconnect() }
                Reglages.nombre("maj", System.currentTimeMillis())
                val n = o?.optString("tag_name")?.substringAfterLast('.')?.toIntOrNull() ?: 0
                val l = o?.optJSONArray("assets")?.let { t -> (0 until t.length()).map { t.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url") }
                if (n > BuildConfig.VERSION_CODE && l != null) { version = n; lien = l; dire("dispo") } else if (!discret) dire("ajour")
            } catch (e: Exception) { if (!discret) dire("erreur") { put("msg", "Pas de connexion. Réessayez plus tard.") } }
            occupe = false
        }
    }

    fun installer(a: MainActivity) {
        ecran = WeakReference(a)
        if (lien.isEmpty() || occupe) return
        if (!a.packageManager.canRequestPackageInstalls()) {
            dire("erreur") { put("msg", "Autorisez Thousand Admin à installer des applications, puis touchez à nouveau Mettre à jour.") }
            a.runOnUiThread { runCatching { a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName))) } }
            dire("dispo")
            return
        }
        occupe = true
        val app = a.applicationContext
        thread {
            val f = File(app.cacheDir, "maj.apk")
            try {
                val c = ouvrir(lien)
                try {
                    val total = c.contentLengthLong; var fait = 0L; var dit = -1
                    f.outputStream().use { s -> c.inputStream.use { e ->
                        val b = ByteArray(65536)
                        while (true) { val n = e.read(b); if (n < 0) break; s.write(b, 0, n); fait += n
                            val p = if (total > 0) (fait * 100 / total).toInt() else 0
                            if (p / 5 != dit) { dit = p / 5; dire("charge") { put("p", p) } } }
                    } }
                    check(total <= 0 || fait == total)
                } finally { c.disconnect() }
                dire("installe")
                poser(app, f)
            } catch (e: Exception) { dire("erreur") { put("msg", "Le téléchargement a échoué. Vérifiez la connexion.") } }
            f.delete()
            occupe = false
        }
    }

    private fun ouvrir(u: String) = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 30000; setRequestProperty("User-Agent", "Thousand-Admin") }

    private fun poser(c: Context, f: File) {
        val i = c.packageManager.packageInstaller
        i.mySessions.forEach { runCatching { i.abandonSession(it.sessionId) } }
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(c.packageName) }
        val id = i.createSession(p)
        i.openSession(id).use { s ->
            s.openWrite("maj.apk", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            val fl = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(c, id, Intent(c, InstallReceiver::class.java), fl).intentSender)
        }
    }

    fun echec(m: String) = dire("erreur") { put("msg", m) }
}

/** Réponse d'Android à l'installation : affiche sa fenêtre de confirmation. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val v = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra(Intent.EXTRA_INTENT)
                v?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { c.startActivity(it) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> MiseAJour.echec("Mise à jour annulée.")
            else -> MiseAJour.echec("L'installation a échoué.")
        }
    }
}
