package com.thousandlabs.admin

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Essai complet sur un téléphone virtuel : coffre, partage d'un message, création du code, sauvegarde. */
@RunWith(AndroidJUnit4::class)
class EssaiTest {

    private fun ActivityScenario<MainActivity>.js(s: String): String {
        var r = ""; val l = CountDownLatch(1)
        onActivity { a -> a.web.evaluateJavascript(s) { r = it; l.countDown() } }
        l.await(20, TimeUnit.SECONDS)
        return r
    }
    private fun ActivityScenario<MainActivity>.attendre(s: String) {
        val fin = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < fin) { if (js("String(!!($s))") == "\"true\"") return; Thread.sleep(300) }
        throw AssertionError("Jamais vrai : $s ; écran = " + js("document.body.innerText.slice(0,600)"))
    }

    @Test fun parcours() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.attendre("document.querySelector('form[data-form=setup]')")
            s.js("(async()=>{KEYS={};PASS='motdepasse-essai';for(const k of Object.keys(APPS))KEYS[k]=await newKey();await saveKeys();KEYS=null;render()})()")
            s.attendre("document.querySelector('#pw')")
            s.js("tryOpen('motdepasse-essai')")
            s.attendre("document.querySelector('.nav')")
            // message partagé par une autre appli
            s.onActivity { a -> a.startActivity(Intent(a, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Bonjour, voici mon code appareil : PL-AAAA-BBBB")) }
            s.attendre("document.querySelector('#idIn')&&document.querySelector('#idIn').value.includes('PL-AAAA')")
            s.js("document.querySelector('form[data-form=gen] button.pri').click()")
            s.attendre("document.querySelector('.codebox')")
            assertEquals("\"1\"", s.js("String(history_().length)"))
            assertEquals("\"ok\"", s.js("TAN.save('essai.json','application/json',btoa('{}'),false)"))
            assertTrue(s.js("TAN.version()").startsWith("\"3."))
            assertTrue(s.js("TAN.bioState()").length > 3)
            s.js("ACT.theme({dataset:{k:'clair'}});ACT.view({dataset:{k:'reglages'}})")
            s.attendre("document.body.innerText.includes('Bloquer les captures')")
            assertEquals("true", s.js("taRetour()"))
        }
        assertEquals("com.thousandlabs.admin", ApplicationProvider.getApplicationContext<android.content.Context>().packageName)
    }

    @Test fun notifications() {
        val b = JSONArray("[[\"2026-12-19\",\"10:00\",\"scoreup\",\"essai\",\"a1\"],[\"2026-12-19\",\"10:05\",\"scoreup\",\"essai\",\"a2\"],[\"2026-12-19\",\"10:06\",\"powerlog\",\"activation\",\"a3\"],[\"2026-12-19\",\"10:06\",\"powerlog\",\"visite\",\"a3\"]]")
        val (vus, premier) = Veille.nouveautes(b, null)!!
        assertEquals(3, vus.size); assertEquals("", premier)
        assertEquals("Power Log : 1 activation\nScoreUp : 2 nouveaux essais", Veille.nouveautes(b, emptySet())!!.second)
    }
}
