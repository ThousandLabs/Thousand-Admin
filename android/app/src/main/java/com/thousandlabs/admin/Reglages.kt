package com.thousandlabs.admin

import android.content.Context
import android.content.SharedPreferences

/** Petits réglages privés de l'appli. Le mot de passe et les clés n'y sont jamais en clair. */
object Reglages {
    private lateinit var p: SharedPreferences
    fun init(c: Context) { if (!::p.isInitialized) p = c.applicationContext.getSharedPreferences("admin", Context.MODE_PRIVATE) }
    fun lire(k: String, d: Boolean) = p.getBoolean(k, d)
    fun mettre(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    fun texte(k: String): String = p.getString(k, "") ?: ""
    fun texte(k: String, v: String) = p.edit().putString(k, v).apply()
    fun liste(k: String): Set<String>? = p.getStringSet(k, null)?.toSet()
    fun liste(k: String, v: Set<String>) = p.edit().putStringSet(k, v).apply()
    fun nombre(k: String): Long = p.getLong(k, 0)
    fun nombre(k: String, v: Long) = p.edit().putLong(k, v).apply()
    fun retirer(vararg k: String) = p.edit().apply { k.forEach { remove(it) } }.apply()
}
