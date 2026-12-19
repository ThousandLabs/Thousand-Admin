package com.thousandlabs.admin

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Ouverture par empreinte : le mot de passe est chiffré par une clé gardée dans la puce du téléphone,
 * utilisable seulement après une empreinte reconnue. Ajouter une nouvelle empreinte au téléphone annule cette clé.
 */
class Empreinte(private val a: MainActivity) {

    fun etat(): String {
        val bm = a.getSystemService(BiometricManager::class.java) ?: return "none"
        val ok = if (Build.VERSION.SDK_INT >= 30) bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        else @Suppress("DEPRECATION") (bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS)
        return if (!ok) "none" else if (Reglages.texte("bio").isEmpty()) "ready" else "on"
    }

    fun activer(mot: String) = essayer {
        val c = Cipher.getInstance(ALGO).apply { init(Cipher.ENCRYPT_MODE, creer()) }
        demander("Activer l'empreinte", c) {
            Reglages.texte("bio", b64(it.iv) + "." + b64(it.doFinal(mot.toByteArray())))
            a.dire("bio", JSONObject().put("actif", true))
        }
    }

    fun ouvrir() = essayer {
        val (iv, ct) = Reglages.texte("bio").split(".").map { Base64.decode(it, Base64.NO_WRAP) }
        val k = KeyStore.getInstance(COFFRE).apply { load(null) }.getKey(NOM, null) as SecretKey
        val c = Cipher.getInstance(ALGO).apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv)) }
        demander("Ouvrir Thousand Admin", c) { a.dire("bio", JSONObject().put("pass", String(it.doFinal(ct)))) }
    }

    fun desactiver() {
        Reglages.retirer("bio")
        runCatching { KeyStore.getInstance(COFFRE).apply { load(null) }.deleteEntry(NOM) }
    }

    private fun essayer(f: () -> Unit) {
        try { f() } catch (e: KeyPermanentlyInvalidatedException) {
            desactiver()
            dire("Les empreintes du téléphone ont changé. Entrez votre mot de passe, puis réactivez l'empreinte.")
        } catch (e: Exception) { dire("Empreinte indisponible : utilisez votre mot de passe.") }
    }

    private fun creer(): SecretKey {
        val s = KeyGenParameterSpec.Builder(NOM, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
            .setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) s.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, COFFRE).apply { init(s.build()) }.generateKey()
    }

    private fun demander(titre: String, c: Cipher, ok: (Cipher) -> Unit) {
        if (a.isFinishing) return
        BiometricPrompt.Builder(a).setTitle(titre).setSubtitle("Posez votre doigt sur le capteur")
            .setNegativeButton("Mot de passe", a.mainExecutor) { _, _ -> }.build()
            .authenticate(BiometricPrompt.CryptoObject(c), CancellationSignal(), a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = essayer { ok(r.cryptoObject!!.cipher!!) }
                override fun onAuthenticationError(code: Int, m: CharSequence?) {
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT || code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT) dire("Trop d'essais : utilisez votre mot de passe.")
                }
            })
    }

    private fun dire(m: String) = a.dire("bio", JSONObject().put("msg", m))
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    private companion object {
        const val COFFRE = "AndroidKeyStore"
        const val NOM = "thousand-admin-empreinte"
        const val ALGO = "AES/GCM/NoPadding"
    }
}
