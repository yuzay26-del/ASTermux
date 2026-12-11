package com.yuzay.tvbekci

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class KurallarTest {
    private fun t(g: Int, s: Int, d: Int) = LocalDateTime.of(2026, 12, g, s, d) // 11 Aralık 2026 = Cuma

    private fun ayar() = Ayar().apply {
        gunler[4].ac = "08:00"; gunler[4].kapat = "21:00"   // Cuma
        gunler[5].ac = "09:00"; gunler[5].kapat = "22:30"   // Cumartesi
    }

    @Test fun saatSiniri() {
        val a = ayar()
        assertFalse(Kurallar.engelliMi(a, t(11, 20, 59)))
        assertTrue(Kurallar.engelliMi(a, t(11, 21, 0)))
        assertTrue(Kurallar.engelliMi(a, t(12, 1, 0)))     // Cmt gece -> Cmt açılışından önce
        assertTrue(Kurallar.engelliMi(a, t(12, 8, 59)))
        assertFalse(Kurallar.engelliMi(a, t(12, 9, 0)))
        assertTrue(Kurallar.engelliMi(a, t(12, 22, 30)))
        assertFalse(Kurallar.engelliMi(a, t(14, 23, 0)))   // Pazartesi sınırsız
        a.saatAktif = false
        assertFalse(Kurallar.engelliMi(a, t(11, 23, 0)))
    }

    @Test fun ekSure() {
        val a = ayar(); a.ekSureBitis = t(11, 21, 30).toString()
        assertFalse(Kurallar.engelliMi(a, t(11, 21, 10)))
        assertTrue(Kurallar.engelliMi(a, t(11, 21, 31)))
        assertEquals("Ek süre: 21:30 saatine kadar", Kurallar.sonrakiDegisim(a, t(11, 21, 10)))
    }

    @Test fun sonrakiDegisim() {
        val a = ayar()
        assertEquals("Kapanacak: bugün 21:00", Kurallar.sonrakiDegisim(a, t(11, 20, 0)))
        assertEquals("Açılabilir: yarın 09:00", Kurallar.sonrakiDegisim(a, t(11, 23, 0)))
        assertEquals("Bütün hafta sınırsız", Kurallar.sonrakiDegisim(Ayar(), t(11, 12, 0)))
    }

    @Test fun gunHatasi() {
        assertNull(Kurallar.gunHatasi("", ""))
        assertNull(Kurallar.gunHatasi("07:00", "19:30"))
        assertNotNull(Kurallar.gunHatasi("21:00", "20:00"))
        assertNotNull(Kurallar.gunHatasi("25:00", ""))
    }

    @Test fun icerikFiltresi() {
        val k = Ayar.VARSAYILAN_ANAHTARLAR
        assertNotNull(Kurallar.eslesme(listOf("MİRACULOUS: UĞUR BÖCEĞİ"), k))
        assertNotNull(Kurallar.eslesme(listOf("Mucize: ugur bocegi ve kara kedi"), k))
        assertNotNull(Kurallar.eslesme(listOf("LADYBUG & CAT NOIR"), k))
        assertNotNull(Kurallar.eslesme(listOf("Miraculous   Ladybug"), listOf("miraculous ladybug")))
        assertNull(Kurallar.eslesme(listOf("Peppa Pig"), k))
        assertNull(Kurallar.eslesme(listOf("Bluey"), listOf("", "  ")))
    }
}
