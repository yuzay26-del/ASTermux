package com.yuzay.tvbekci

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDateTime
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Telefondan açılan ayar paneli: http://<tv-ip>:8090 */
class PanelSunucu(private val s: BekciServisi) {

    companion object {
        const val PORT = 8090
        fun ipAdresi(): String = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
        }.getOrNull() ?: "<tv-ip>"
        fun adres() = "http://${ipAdresi()}:$PORT"
    }

    private var sunucu: ServerSocket? = null
    private val havuz = Executors.newFixedThreadPool(4)
    private val oturumlar = ConcurrentHashMap<String, Long>()
    private var hataSayisi = 0
    private var kilitBitis = 0L
    private val rastgele = SecureRandom()

    fun baslat() {
        Thread({
            try {
                val ss = ServerSocket(PORT).also { sunucu = it }
                while (!ss.isClosed) {
                    val k = runCatching { ss.accept() }.getOrNull() ?: break
                    havuz.execute { runCatching { k.use { isle(it) } } }
                }
            } catch (e: Exception) {
                Depo.log(s, "Panel başlatılamadı: ${e.message}")
            }
        }, "panel").apply { isDaemon = true }.start()
    }

    fun durdur() { runCatching { sunucu?.close() }; havuz.shutdownNow() }

    // ------------------------------------------------------------ HTTP
    private class Istek(val metot: String, val yol: String, val basliklar: Map<String, String>, val govde: String)

    private fun oku(k: Socket): Istek? {
        k.soTimeout = 10_000
        val g = BufferedInputStream(k.getInputStream())
        val bas = ByteArrayOutputStream()
        var son = 0
        while (true) {
            val b = g.read(); if (b < 0) return null
            bas.write(b); son = (son shl 8) or b
            if (son == 0x0D0A0D0A) break
            if (bas.size() > 16_384) return null
        }
        val satirlar = bas.toString("UTF-8").split("\r\n")
        val ilk = satirlar[0].split(" ")
        if (ilk.size < 2) return null
        val bl = satirlar.drop(1).mapNotNull { l ->
            val i = l.indexOf(':'); if (i > 0) l.substring(0, i).trim().lowercase() to l.substring(i + 1).trim() else null
        }.toMap()
        val n = (bl["content-length"]?.toIntOrNull() ?: 0).coerceIn(0, 65_536)
        val govde = ByteArray(n); var o = 0
        while (o < n) { val r = g.read(govde, o, n - o); if (r < 0) break; o += r }
        return Istek(ilk[0], ilk[1], bl, String(govde, 0, o, Charsets.UTF_8))
    }

    private fun yanit(k: Socket, kod: Int, govde: String = "", konum: String? = null, cerez: String? = null) {
        val durum = mapOf(200 to "OK", 303 to "See Other", 403 to "Forbidden", 404 to "Not Found", 429 to "Too Many Requests")[kod] ?: "OK"
        val b = govde.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder("HTTP/1.1 $kod $durum\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\n")
        konum?.let { sb.append("Location: $it\r\n") }
        cerez?.let { sb.append("Set-Cookie: $it\r\n") }
        sb.append("Content-Length: ${b.size}\r\nConnection: close\r\n\r\n")
        k.getOutputStream().apply { write(sb.toString().toByteArray()); write(b); flush() }
    }

    private fun form(g: String): Map<String, String> = g.split("&").filter { it.isNotEmpty() }.associate {
        val i = it.indexOf('=')
        val ad = URLDecoder.decode(if (i < 0) it else it.substring(0, i), "UTF-8")
        val d = if (i < 0) "" else URLDecoder.decode(it.substring(i + 1), "UTF-8")
        ad to d
    }

    private fun oturum(i: Istek): Boolean {
        val c = i.basliklar["cookie"] ?: return false
        val t = c.split(";").map { it.trim() }.firstOrNull { it.startsWith("tvb=") }?.substring(4) ?: return false
        val bitis = oturumlar[t] ?: return false
        return bitis > System.currentTimeMillis()
    }

    private fun esit(a: String, b: String) =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun isle(k: Socket) {
        val i = oku(k) ?: return
        val yol = i.yol.substringBefore("#")
        if (i.metot == "GET") {
            if (yol == "/cikis") return yanit(k, 303, konum = "/", cerez = "tvb=; Max-Age=0; Path=/")
            val a = Depo.oku(s)
            if (a.pin.isEmpty()) return yanit(k, 200, PanelHtml.mesajSayfasi("Önce TV'de PIN belirle", "TV'de <b>TV Bekçi</b> uygulamasını aç ve ilk kurulumda PIN belirle."))
            if (!oturum(i)) return yanit(k, 200, PanelHtml.giris())
            val m = when (yol) {
                "/?k=1" -> "✔ Kaydedildi." to "ok"; "/?e=1" -> "＋30 dakika izin verildi." to "ok"
                "/?x=1" -> "TV kapatıldı." to "ok"; "/?i=1" -> "Ek süre iptal edildi." to "ok"
                else -> "" to "ok"
            }
            return yanit(k, 200, PanelHtml.ana(a, s.ekranAcik(), Depo.sonKayitlar(s), m.first, m.second))
        }
        if (i.metot != "POST") return yanit(k, 404, "")
        val v = form(i.govde)
        val a = Depo.oku(s)

        if (yol == "/giris") {
            val simdi = System.currentTimeMillis()
            if (kilitBitis > simdi) return yanit(k, 429, PanelHtml.giris("Çok fazla yanlış deneme. 1 dakika bekle."))
            val pin = v["pin"].orEmpty()
            if (a.pin.isNotEmpty() && pin.isNotEmpty() && esit(pin, a.pin)) {
                hataSayisi = 0
                val t = ByteArray(24).also { rastgele.nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
                oturumlar[t] = simdi + 12 * 3600_000L
                return yanit(k, 303, konum = "/", cerez = "tvb=$t; Max-Age=43200; Path=/; HttpOnly; SameSite=Strict")
            }
            Depo.log(s, "Panelde yanlış PIN denemesi")
            if (++hataSayisi >= 5) { hataSayisi = 0; kilitBitis = simdi + 60_000 }
            return yanit(k, 403, PanelHtml.giris("PIN yanlış."))
        }
        if (!oturum(i)) return yanit(k, 303, konum = "/")

        when (yol) {
            "/hizli", "/ek-iptal" -> {
                val islem = if (yol == "/ek-iptal") "iptal" else v["islem"]
                val simdi = LocalDateTime.now()
                when (islem) {
                    "kapat" -> { s.kapat("Panelden elle kapatma"); return yanit(k, 303, konum = "/?x=1") }
                    "ek30" -> {
                        val taban = Kurallar.ekSure(a, simdi) ?: simdi
                        a.ekSureBitis = taban.plusMinutes(30).withSecond(0).withNano(0).toString()
                        Depo.yaz(s, a); Depo.log(s, "Panelden ek süre: ${a.ekSureBitis.substring(11, 16)} saatine kadar")
                        return yanit(k, 303, konum = "/?e=1")
                    }
                    "iptal" -> { a.ekSureBitis = ""; Depo.yaz(s, a); return yanit(k, 303, konum = "/?i=1") }
                }
                return yanit(k, 303, konum = "/")
            }
            "/kaydet" -> {
                val hatalar = mutableListOf<String>()
                for (g in 0 until 7) {
                    val ac = v["ac${g + 1}"].orEmpty().trim(); val kp = v["kapat${g + 1}"].orEmpty().trim()
                    val h = Kurallar.gunHatasi(ac, kp)
                    if (h != null) hatalar += "${Kurallar.GUNLER[g]} ($h)" else { a.gunler[g].ac = ac; a.gunler[g].kapat = kp }
                }
                a.saatAktif = "saat_aktif" in v
                a.filtreAktif = "filtre_aktif" in v
                a.anahtarlar = v["anahtarlar"].orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.take(50).toMutableList()
                v["aralik"]?.toIntOrNull()?.let { a.aralik = it.coerceIn(30, 3600) }
                val yp = v["yeni_pin"].orEmpty().trim()
                if (yp.isNotEmpty()) { if (yp.length >= 4 && yp.all { it.isDigit() }) a.pin = yp else hatalar += "PIN en az 4 rakam olmalı" }
                Depo.yaz(s, a)
                Depo.log(s, "Ayarlar panelden kaydedildi")
                if (hatalar.isNotEmpty())
                    return yanit(k, 200, PanelHtml.ana(Depo.oku(s), s.ekranAcik(), Depo.sonKayitlar(s), "Kaydedildi, ama şunlar hatalı: " + PanelHtml.esc(hatalar.joinToString(", ")), "hata"))
                return yanit(k, 303, konum = "/?k=1")
            }
        }
        yanit(k, 303, konum = "/")
    }
}
