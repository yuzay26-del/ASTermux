package com.yuzay.tvbekci

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class TvApiTest {
    private fun hafta(ac: String, kapat: String) = JSONArray((0 until 7).map { JSONObject().put("ac", ac).put("kapat", kapat) })

    @Test fun yalnizGonderilenAlanDegisir() {
        val a = Ayar(pin = "1234", aralik = 120)
        val kelime = a.anahtarlar.toList()
        TvApi.uygula(a, JSONObject().put("saat_aktif", false))
        assertFalse(a.saatAktif); assertTrue(a.filtreAktif)
        assertEquals("1234", a.pin); assertEquals(120, a.aralik); assertEquals(kelime, a.anahtarlar)
    }

    @Test fun hataliGunHicbirSeyiDegistirmez() {
        val a = Ayar()
        val e = assertThrows(IllegalArgumentException::class.java) {
            TvApi.uygula(a, JSONObject().put("saat_aktif", false).put("gunler", hafta("21:00", "08:00")))
        }
        assertTrue(e.message!!.contains("Pazartesi")); assertTrue(a.saatAktif); assertEquals("", a.gunler[0].ac)
    }

    @Test fun hataliPinReddedilir() {
        val a = Ayar(pin = "1234")
        for (p in listOf("", "12", "abcd")) assertThrows(IllegalArgumentException::class.java) { TvApi.uygula(a, JSONObject().put("pin", p)) }
        assertEquals("1234", a.pin)
    }

    @Test fun kelimelerTemizlenirVeBosaltilabilir() {
        val a = Ayar()
        TvApi.uygula(a, JSONObject().put("anahtarlar", JSONArray(listOf(" Pepe ", "", "Pepe"))))
        assertEquals(listOf("Pepe"), a.anahtarlar)
        TvApi.uygula(a, JSONObject().put("anahtarlar", JSONArray()))
        assertTrue(a.anahtarlar.isEmpty())
    }

    @Test fun durumPiniSizdirmaz() {
        val a = Ayar(pin = "7391"); TvApi.uygula(a, JSONObject().put("gunler", hafta("08:00", "20:30")))
        val o = TvApi.durum(a, LocalDateTime.parse("2026-12-26T21:00"), true, false)
        assertTrue(o.getBoolean("engelli")); assertEquals(5, o.getInt("bugun")); assertFalse(o.toString().contains("7391"))
    }
}
