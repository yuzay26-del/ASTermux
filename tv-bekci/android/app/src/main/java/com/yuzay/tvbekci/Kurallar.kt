package com.yuzay.tvbekci

import java.time.LocalDateTime
import java.util.Locale

class Gun(var ac: String = "", var kapat: String = "")

class Ayar(
    var pin: String = "",
    var saatAktif: Boolean = true,
    var filtreAktif: Boolean = true,
    var aralik: Int = 60,
    /** ISO yerel zaman ("2026-12-11T20:49"), boş = ek süre yok */
    var ekSureBitis: String = "",
    var anahtarlar: MutableList<String> = VARSAYILAN_ANAHTARLAR.toMutableList(),
    /** 0 = Pazartesi … 6 = Pazar */
    val gunler: Array<Gun> = Array(7) { Gun() },
) {
    companion object {
        val VARSAYILAN_ANAHTARLAR = listOf("Miraculous", "Ladybug", "Uğur Böceği", "Cat Noir", "Chat Noir", "Kara Kedi")
    }
}

object Kurallar {
    val GUNLER = listOf("Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar")
    val KISA = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
    val ARALIKLAR = listOf(30 to "30 saniye", 60 to "1 dakika", 120 to "2 dakika", 300 to "5 dakika", 600 to "10 dakika")
    private val SAAT = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    fun saatGecerli(s: String) = s.isEmpty() || SAAT.matches(s)

    fun hhmm(t: LocalDateTime) = String.format(Locale.ROOT, "%02d:%02d", t.hour, t.minute)

    fun ekSure(a: Ayar, simdi: LocalDateTime): LocalDateTime? =
        runCatching { LocalDateTime.parse(a.ekSureBitis) }.getOrNull()?.takeIf { it.isAfter(simdi) }

    /** Şu an TV kapalı olmalı mı? */
    fun engelliMi(a: Ayar, simdi: LocalDateTime): Boolean {
        if (!a.saatAktif || ekSure(a, simdi) != null) return false
        val g = a.gunler[simdi.dayOfWeek.value - 1]
        val t = hhmm(simdi)
        return (g.ac.isNotEmpty() && t < g.ac) || (g.kapat.isNotEmpty() && t >= g.kapat)
    }

    /** Gün için hata metni, geçerliyse null */
    fun gunHatasi(ac: String, kapat: String): String? = when {
        !saatGecerli(ac) || !saatGecerli(kapat) -> "geçersiz saat"
        ac.isNotEmpty() && kapat.isNotEmpty() && ac >= kapat -> "açılış, kapanıştan önce olmalı"
        else -> null
    }

    fun sonrakiDegisim(a: Ayar, simdi: LocalDateTime): String {
        if (!a.saatAktif) return "Saat sınırı kapalı"
        ekSure(a, simdi)?.let { return "Ek süre: ${hhmm(it)} saatine kadar" }
        val su = engelliMi(a, simdi)
        val bas = simdi.withSecond(0).withNano(0)
        for (dk in 1L..7L * 24 * 60) {
            val t = bas.plusMinutes(dk)
            if (engelliMi(a, t) != su) {
                val gun = when (t.toLocalDate()) {
                    simdi.toLocalDate() -> "bugün"
                    simdi.toLocalDate().plusDays(1) -> "yarın"
                    else -> GUNLER[t.dayOfWeek.value - 1]
                }
                return (if (su) "Açılabilir: " else "Kapanacak: ") + "$gun ${hhmm(t)}"
            }
        }
        return if (su) "Bütün hafta kapalı" else "Bütün hafta sınırsız"
    }

    private val TR = mapOf('ğ' to 'g', 'ü' to 'u', 'ş' to 's', 'ı' to 'i', 'ö' to 'o', 'ç' to 'c', 'â' to 'a', 'î' to 'i', 'û' to 'u')

    /** Büyük/küçük harf ve Türkçe karakter farkını yok sayan katlama */
    fun katla(s: String): String {
        val k = s.replace("İ", "i").replace("I", "ı").lowercase(Locale.ROOT)
            .map { TR[it] ?: it }.joinToString("")
        return k.trim().split(Regex("\\s+")).joinToString(" ")
    }

    /** Oynayan başlıklardan yasaklı olan ilkini döndürür */
    fun eslesme(basliklar: List<String>, anahtarlar: List<String>): String? {
        val ks = anahtarlar.map { katla(it) }.filter { it.isNotEmpty() }
        return basliklar.firstOrNull { b -> val kb = katla(b); ks.any { kb.contains(it) } }
    }
}
