package com.thousandlabs.admin

import android.Manifest
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface

/** Fonctions du téléphone appelées par la page (objet « TAN » en JavaScript). */
class Pont(private val a: MainActivity) {

    private val empreinte = Empreinte(a)

    @JavascriptInterface fun version(): String = BuildConfig.VERSION_NAME
    @JavascriptInterface fun open(url: String) = a.ouvrir(url)
    @JavascriptInterface fun bars(fond: String, clair: Boolean) = a.barres(fond, clair)
    @JavascriptInterface fun shared(): String = a.prendrePartage()

    @JavascriptInterface fun clip(): String {
        val c = a.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return ""
        return if (c.itemCount > 0) c.getItemAt(0).coerceToText(a).toString().take(20_000) else ""
    }

    /** Enregistre dans Téléchargements ; avec [partager], propose ensuite de l'envoyer. */
    @JavascriptInterface fun save(nom: String, mime: String, b64: String, partager: Boolean): String = try {
        val r = a.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, nom.replace(Regex("[^\\w.\\- ]"), "_"))
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
        r.openOutputStream(uri)!!.use { it.write(Base64.decode(b64, Base64.DEFAULT)) }
        if (partager) a.runOnUiThread {
            val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = android.content.ClipData.newRawUri(nom, uri)
            runCatching { a.startActivity(Intent.createChooser(i, "Garder une copie hors du téléphone")) }
        }
        "ok"
    } catch (e: Exception) { "erreur" }

    @JavascriptInterface fun bioState(): String = empreinte.etat()
    @JavascriptInterface fun bioOn(mot: String) = a.runOnUiThread { empreinte.activer(mot) }
    @JavascriptInterface fun bioOpen() = a.runOnUiThread { empreinte.ouvrir() }
    @JavascriptInterface fun bioOff() = empreinte.desactiver()

    @JavascriptInterface fun secure(): Boolean = Reglages.lire("captures", true)
    @JavascriptInterface fun setSecure(v: Boolean) { Reglages.mettre("captures", v); a.runOnUiThread { a.appliquerCaptures() } }

    @JavascriptInterface fun notifOn(): Boolean = Reglages.lire("notif", false)
    @JavascriptInterface fun setNotif(v: Boolean) = a.runOnUiThread {
        if (v && Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), MainActivity.NOTIF)
        else { Reglages.mettre("notif", v); Veille.programmer(a); a.dire("rendu") }
    }
    @JavascriptInterface fun setStats(url: String, cle: String) { Reglages.texte("url", url); Reglages.texte("cle", cle) }
    @JavascriptInterface fun setRelances(json: String) = Reglages.texte("relances", json)

    @JavascriptInterface fun updCheck() = MiseAJour.verifier(a, false)
    @JavascriptInterface fun updAuto() = MiseAJour.page(a)
    @JavascriptInterface fun updGo() = MiseAJour.installer(a)
}
