package com.yuzay.tvbekci

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Ayarlar (SharedPreferences, commit ile kalıcı) ve olay günlüğü */
object Depo {
    private const val DOSYA = "tvbekci"
    private val kilit = Any()

    fun oku(c: Context): Ayar = synchronized(kilit) {
        val a = Ayar()
        val js = c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE).getString("ayar", null) ?: return a
        runCatching {
            val o = JSONObject(js)
            a.pin = o.optString("pin", "")
            a.saatAktif = o.optBoolean("saat_aktif", true)
            a.filtreAktif = o.optBoolean("filtre_aktif", true)
            a.aralik = o.optInt("aralik", 60).coerceIn(30, 3600)
            a.ekSureBitis = o.optString("ek_sure_bitis", "")
            o.optJSONArray("anahtarlar")?.let { arr ->
                a.anahtarlar = MutableList(arr.length()) { arr.getString(it) }
            }
            o.optJSONArray("gunler")?.let { arr ->
                for (i in 0 until minOf(7, arr.length())) {
                    val g = arr.getJSONObject(i)
                    a.gunler[i].ac = g.optString("ac", "")
                    a.gunler[i].kapat = g.optString("kapat", "")
                }
            }
        }
        a
    }

    fun yaz(c: Context, a: Ayar): Boolean = synchronized(kilit) {
        val o = JSONObject()
            .put("pin", a.pin)
            .put("saat_aktif", a.saatAktif)
            .put("filtre_aktif", a.filtreAktif)
            .put("aralik", a.aralik)
            .put("ek_sure_bitis", a.ekSureBitis)
            .put("anahtarlar", JSONArray(a.anahtarlar))
            .put("gunler", JSONArray(a.gunler.map { JSONObject().put("ac", it.ac).put("kapat", it.kapat) }))
        // commit(): diske yazılana kadar bekler -> "kaydetmiyor" sorunu olmaz
        c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE).edit().putString("ayar", o.toString()).commit()
    }

    // ---------------- günlük
    private fun logDosya(c: Context) = File(c.filesDir, "bekci.log")
    private val ZAMAN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun log(c: Context, m: String) = synchronized(kilit) {
        runCatching {
            val f = logDosya(c)
            f.appendText("${LocalDateTime.now().format(ZAMAN)} $m\n")
            if (f.length() > 64_000) f.writeText(f.readLines().takeLast(300).joinToString("\n", postfix = "\n"))
        }
        Unit
    }

    fun sonKayitlar(c: Context, n: Int = 8): List<String> = synchronized(kilit) {
        runCatching { logDosya(c).readLines().takeLast(n).reversed() }.getOrDefault(emptyList())
    }
}
