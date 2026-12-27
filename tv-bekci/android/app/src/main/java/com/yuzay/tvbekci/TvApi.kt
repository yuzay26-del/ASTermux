package com.yuzay.tvbekci

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime

/** Paneldeki TV ayarlarının JSON arayüzü. Oturum ve X-TV denetimi PanelSunucu'da yapılır. */
object TvApi {
    fun durum(a: Ayar, simdi: LocalDateTime, tvAcik: Boolean, uzak: Boolean): JSONObject = JSONObject()
        .put("surum", BuildConfigSurum.AD).put("uzak", uzak).put("tv_acik", tvAcik)
        .put("engelli", Kurallar.engelliMi(a, simdi)).put("degisim", Kurallar.sonrakiDegisim(a, simdi))
        .put("ek_sure", Kurallar.ekSure(a, simdi)?.let { Kurallar.hhmm(it) } ?: "")
        .put("bugun", simdi.dayOfWeek.value - 1)
        .put("saat_aktif", a.saatAktif).put("filtre_aktif", a.filtreAktif).put("aralik", a.aralik)
        .put("araliklar", JSONArray(Kurallar.ARALIKLAR.map { JSONObject().put("sn", it.first).put("ad", it.second) }))
        .put("anahtarlar", JSONArray(a.anahtarlar))
        .put("gunler", JSONArray(a.gunler.map { JSONObject().put("ac", it.ac).put("kapat", it.kapat) }))

    /** Yalnızca gönderilen alanları değiştirir. Önce hepsini doğrular: hata varsa hiçbir şey değişmez. */
    fun uygula(a: Ayar, b: JSONObject) {
        val gunler = b.optJSONArray("gunler")?.let { l ->
            require(l.length() == 7) { "Yedi günün hepsi gerekli" }
            val g = (0 until 7).map { i -> l.getJSONObject(i).let { Gun(it.getString("ac").trim(), it.getString("kapat").trim()) } }
            val hatalar = g.mapIndexedNotNull { i, x -> Kurallar.gunHatasi(x.ac, x.kapat)?.let { "${Kurallar.GUNLER[i]}: $it" } }
            require(hatalar.isEmpty()) { hatalar.joinToString(", ") }
            g
        }
        val saat = if (b.has("saat_aktif")) b.getBoolean("saat_aktif") else a.saatAktif
        val filtre = if (b.has("filtre_aktif")) b.getBoolean("filtre_aktif") else a.filtreAktif
        val aralik = if (b.has("aralik")) b.getInt("aralik").coerceIn(30, 3600) else a.aralik
        val kelimeler = b.optJSONArray("anahtarlar")?.let { l ->
            (0 until l.length()).map { l.getString(it).trim() }.filter { it.isNotEmpty() }.distinct().take(50).toMutableList()
        }
        val pin = if (b.has("pin")) b.getString("pin").trim() else null
        pin?.let { p -> Kurallar.pinHatasi(p)?.let { throw IllegalArgumentException(it) } }

        gunler?.forEachIndexed { i, g -> a.gunler[i].ac = g.ac; a.gunler[i].kapat = g.kapat }
        a.saatAktif = saat; a.filtreAktif = filtre; a.aralik = aralik
        kelimeler?.let { a.anahtarlar = it }
        pin?.let { a.pin = it }
    }
}
