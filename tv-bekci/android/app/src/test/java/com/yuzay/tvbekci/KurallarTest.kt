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

    @Test fun sonrakiDegisimDakikaDakikaAramaylaAyni() {
        val r = java.util.Random(7)
        repeat(60) {
            val a = Ayar(); a.gunler.forEach { g ->
                val x = r.nextInt(1380); fun s(m: Int) = "%02d:%02d".format(m / 60, m % 60)
                if (r.nextInt(3) > 0) g.ac = s(x); if (r.nextInt(3) > 0) g.kapat = s(x + 1 + r.nextInt(1439 - x))
            }
            val t = LocalDateTime.of(2026, 12, 7, 0, 0).plusMinutes(r.nextInt(10080).toLong()); val su = Kurallar.engelliMi(a, t)
            val b = (1L..10080L).map { t.plusMinutes(it) }.firstOrNull { Kurallar.engelliMi(a, it) != su }
            val m = Kurallar.sonrakiDegisim(a, t)
            if (b == null) assertTrue(m, m.startsWith("Bütün hafta")) else assertTrue("$m / $b", m.endsWith(Kurallar.hhmm(b)))
        }
    }

    @Test fun pinDenemeleri() {
        var t = 0L; val d = PinDenetim { t }
        repeat(20) { assertTrue(d.dene("", "1234")!!.startsWith("Önce PIN")) }   // boş onay yanlış sayılmaz
        repeat(4) { assertTrue(d.dene("9999", "1234")!!.startsWith("PIN yanlış")) }
        assertTrue(d.dene("9999", "1234")!!.contains("60 sn"))
        assertNotNull("kilitliyken doğru PIN de beklemeli", d.dene("1234", "1234"))
        t = 60_001; assertNull(d.dene("1234", "1234"))
        assertNull(Kurallar.pinHatasi("12345678")); listOf("123", "123456789", "12a4", "١٢٣٤").forEach { assertNotNull(it, Kurallar.pinHatasi(it)) }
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
