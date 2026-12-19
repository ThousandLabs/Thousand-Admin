package com.thousandlabs.admin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/** Toutes les heures environ : nouveaux essais, activations et offres Examens qui se terminent. */
class Veille(c: Context, p: WorkerParameters) : Worker(c, p) {

    override fun doWork(): Result {
        Reglages.init(applicationContext)
        if (!Reglages.lire("notif", false)) return Result.success()
        runCatching { relances() }
        return try { stats(); Result.success() } catch (e: Exception) { if (runAttemptCount < 2) Result.retry() else Result.success() }
    }

    private fun stats() {
        val url = Reglages.texte("url"); val cle = Reglages.texte("cle")
        if (!url.startsWith("https://script.google") || cle.isEmpty()) return
        val c = URL(url + (if ('?' in url) "&" else "?") + "cle=" + Uri.encode(cle) + "&jours=7").openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 30000
        val txt = try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
        nouveautes(JSONObject(txt).optJSONArray("brut") ?: return, Reglages.liste("vus"))?.let { (vus, texte) ->
            Reglages.liste("vus", vus)
            if (texte.isNotEmpty()) notifier(applicationContext, 1, "activite", "Du nouveau dans vos applis", texte)
        }
    }

    private fun relances() {
        val l = JSONArray(Reglages.texte("relances").ifEmpty { "[]" })
        val faits = Reglages.liste("relances_vues") ?: emptySet()
        val textes = mutableListOf<String>(); val neufs = faits.toMutableSet()
        for (i in 0 until l.length()) {
            val o = l.getJSONObject(i)
            val fin = runCatching { LocalDate.parse(o.getString("d"), DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull() ?: continue
            val j = ChronoUnit.DAYS.between(LocalDate.now(), fin)
            if (j in 0..2 && neufs.add(o.getString("k"))) textes += o.getString("t") + when (j) { 0L -> " se termine aujourd'hui"; 1L -> " se termine demain"; else -> " se termine dans 2 jours" }
        }
        if (textes.isNotEmpty()) {
            Reglages.liste("relances_vues", neufs.toList().takeLast(300).toSet())
            notifier(applicationContext, 2, "relances", "À relancer", textes.joinToString("\n"))
        }
    }

    companion object {
        private val NOMS = mapOf("scoreup" to "ScoreUp", "grandline" to "Grand Line", "budgetflow" to "Budget Flow", "nexustrack" to "Nexus Track", "powerlog" to "Power Log", "tonedial" to "Tone Dial", "newworld" to "New World")

        /** Compare aux événements déjà vus. Au premier passage, rien n'est annoncé. */
        fun nouveautes(brut: JSONArray, avant: Set<String>?): Pair<Set<String>, String>? {
            val vus = mutableSetOf<String>(); val n = sortedMapOf<String, Int>()
            for (i in 0 until brut.length()) {
                val l = brut.getJSONArray(i); val v = l.optString(3)
                if (v != "essai" && v != "activation") continue
                val k = l.optString(2) + "|" + v + "|" + l.optString(4)
                if (vus.add(k) && avant != null && k !in avant) n.merge(l.optString(2) + "|" + v, 1, Int::plus)
            }
            val t = n.entries.joinToString("\n") { (k, x) ->
                val (a, v) = k.split("|")
                (NOMS[a] ?: a) + " : " + x + (if (v == "essai") (if (x > 1) " nouveaux essais" else " nouvel essai") else if (x > 1) " activations" else " activation")
            }
            return vus to t
        }

        fun notifier(c: Context, id: Int, canal: String, titre: String, texte: String) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(canal, if (canal == "activite") "Essais et activations" else "Relances", NotificationManager.IMPORTANCE_DEFAULT))
            val pi = PendingIntent.getActivity(c, id, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // écran verrouillé : seul le titre est visible
            val pub = Notification.Builder(c, canal).setSmallIcon(R.drawable.ic_notif).setContentTitle(titre).build()
            nm.notify(id, Notification.Builder(c, canal).setSmallIcon(R.drawable.ic_notif).setContentTitle(titre).setContentText(texte.lineSequence().first())
                .setStyle(Notification.BigTextStyle().bigText(texte)).setContentIntent(pi).setAutoCancel(true).setColor(0xFF2F66E8.toInt())
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(pub).build())
        }

        fun programmer(c: Context) {
            Reglages.init(c)
            val w = WorkManager.getInstance(c)
            if (!Reglages.lire("notif", false)) { w.cancelUniqueWork("veille"); return }
            w.enqueueUniquePeriodicWork("veille", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequest.Builder(Veille::class.java, 1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        }
    }
}
