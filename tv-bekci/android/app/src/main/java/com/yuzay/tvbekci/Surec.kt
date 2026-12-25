package com.yuzay.tvbekci

import java.io.File

/** Çalıştırılacak program: komut satırı + ek ortam değişkenleri */
class Komut(val satir: List<String>, val ortam: Map<String, String> = emptyMap())

/**
 * Dış programı (sing-box, cloudflared) çalıştırır; çökerse artan aralıklarla yeniden başlatır.
 * Hataları içeride tutar: buradaki bir sorun bekçiyi etkilemez.
 */
class Surec(
    val ad: String, private val klasor: File, private val kayit: (String) -> Unit,
    private val kur: () -> Komut?, private val satirGeldi: (String) -> Unit = {},
    private val bekleme: List<Long> = listOf(5, 10, 30, 60, 120, 300),
) {
    private val kilit = Object()
    private var nesil = 0
    private var p: Process? = null
    private val satirlar = ArrayDeque<String>()

    @Volatile var istenen = false; private set
    @Volatile var basladi = 0L; private set
    @Volatile var yenidenSayisi = 0; private set

    val calisiyor get() = synchronized(kilit) { p?.isAlive == true }
    fun sonSatirlar(n: Int = 200): List<String> = synchronized(satirlar) { satirlar.toList().takeLast(n) }

    fun baslat() = synchronized(kilit) {
        if (istenen) return@synchronized
        istenen = true; yenidenSayisi = 0
        val g = ++nesil
        Thread({ dongu(g) }, "surec-$ad").apply { isDaemon = true }.start()
    }

    fun durdur() {
        val eski = synchronized(kilit) {
            istenen = false; nesil++; kilit.notifyAll()
            p.also { p = null }
        } ?: return
        eski.destroy()
        if (!eski.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) eski.destroyForcibly()
        kayit("$ad durduruldu")
    }

    fun yenidenBaslat() { durdur(); Thread.sleep(500); baslat() }

    private fun ekle(s: String) = synchronized(satirlar) {
        satirlar.addLast(s); while (satirlar.size > 400) satirlar.removeFirst()
    }

    private fun dongu(g: Int) {
        var seri = 0
        while (true) {
            val t0 = System.currentTimeMillis()
            var kod = "başlatılamadı"
            try {
                val k = kur() ?: throw IllegalStateException("program veya ayar eksik")
                val s = synchronized(kilit) {
                    if (g != nesil) return
                    ProcessBuilder(k.satir).directory(klasor).redirectErrorStream(true)
                        .apply { environment().putAll(k.ortam) }.start().also { p = it; basladi = t0 }
                }
                kayit("$ad başladı")
                runCatching { s.outputStream.close() }
                runCatching {
                    s.inputStream.bufferedReader().forEachLine { l ->
                        ekle(l); runCatching { satirGeldi(l) }
                    }
                }
                kod = "kod ${s.waitFor()}"
            } catch (e: Exception) { ekle("$ad: ${e.message}"); kod = e.message ?: e.javaClass.simpleName }
            val yasam = (System.currentTimeMillis() - t0) / 1000
            seri = if (yasam > 120) 1 else seri + 1
            val sn = bekleme[minOf(seri, bekleme.size) - 1]
            synchronized(kilit) {
                if (g != nesil) return
                kayit("$ad kapandı ($kod, $yasam sn çalıştı), $sn sn sonra yeniden başlıyor")
                val bitis = System.currentTimeMillis() + sn * 1000
                while (g == nesil) {
                    val kalan = bitis - System.currentTimeMillis()
                    if (kalan <= 0) break
                    kilit.wait(kalan)
                }
                if (g != nesil) return
                yenidenSayisi++
            }
        }
    }
}
