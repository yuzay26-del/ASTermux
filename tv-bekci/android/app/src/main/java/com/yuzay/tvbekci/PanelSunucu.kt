package com.yuzay.tvbekci

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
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

/**
 * Telefondan açılan panel. Ev ağı: http://<tv-ip>:8090, PIN ile.
 * Uzaktan: Cloudflare tüneli 127.0.0.1:8098'e bağlanır; orada PIN geçmez, panel parolası gerekir.
 */
class PanelSunucu(private val s: BekciServisi) {

    companion object {
        const val PORT = Vpn.PANEL_PORT
        private const val KILIT_MS = 10 * 60_000L
        fun ipAdresi(): String = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
        }.getOrNull() ?: "<tv-ip>"
        fun adres() = "http://${ipAdresi()}:$PORT"
    }

    private class Oturum(val bitis: Long, val uzak: Boolean)
    private class Deneme(var sayi: Int = 0, var kilit: Long = 0, var son: Long = 0)
    private val sunucular = java.util.concurrent.CopyOnWriteArrayList<ServerSocket>()
    // Uzaktan gelen istekler ev ağındaki paneli bekletemesin diye ayrı havuz
    private val havuzEv = Executors.newFixedThreadPool(4)
    private val havuzUzak = Executors.newFixedThreadPool(4)
    private val oturumlar = ConcurrentHashMap<String, Oturum>()
    private val denemeler = HashMap<String, Deneme>()
    @Volatile private var kapandi = false
    private val rastgele = SecureRandom()

    fun baslat() {
        dinle(false) { ServerSocket(PORT) }
        dinle(true) { ServerSocket(Vpn.UZAK_PORT, 50, InetAddress.getByName("127.0.0.1")) }
    }

    private fun dinle(uzak: Boolean, ac: () -> ServerSocket) {
        val havuz = if (uzak) havuzUzak else havuzEv
        Thread({
            try {
                val ss = ac().also { sunucular += it }
                if (kapandi) ss.close()
                while (!ss.isClosed) {
                    val k = runCatching { ss.accept() }.getOrNull() ?: break
                    havuz.execute { runCatching { k.use { isle(it, uzak) } } }
                }
            } catch (e: Exception) {
                Depo.log(s, "Panel başlatılamadı: ${e.message}")
            }
        }, "panel").apply { isDaemon = true }.start()
    }

    fun oturumlariKapat() = oturumlar.clear()

    fun durdur() { kapandi = true; sunucular.forEach { runCatching { it.close() } }; havuzEv.shutdownNow(); havuzUzak.shutdownNow() }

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

    private fun yanit(k: Socket, kod: Int, govde: String = "", konum: String? = null, cerez: String? = null, tur: String = "text/html") {
        val durum = mapOf(200 to "OK", 400 to "Bad Request", 401 to "Unauthorized", 303 to "See Other", 403 to "Forbidden", 404 to "Not Found", 429 to "Too Many Requests", 500 to "Internal Server Error")[kod] ?: "OK"
        val b = govde.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder("HTTP/1.1 $kod $durum\r\nContent-Type: $tur; charset=utf-8\r\nCache-Control: no-store\r\nX-Frame-Options: DENY\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n")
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

    private fun oturum(i: Istek, uzak: Boolean): Boolean {
        val c = i.basliklar["cookie"] ?: return false
        val t = c.split(";").map { it.trim() }.firstOrNull { it.startsWith("tvb=") }?.substring(4) ?: return false
        val o = oturumlar[t] ?: return false
        return o.uzak == uzak && o.bitis > System.currentTimeMillis()
    }

    private fun esit(a: String, b: String) =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /** Kilitliyse true. Beş yanlış denemede o adres 10 dakika bekler. */
    private fun kilitli(ip: String) = synchronized(denemeler) { (denemeler[ip]?.kilit ?: 0) > System.currentTimeMillis() }
    private fun yanlis(ip: String) = synchronized(denemeler) {
        val simdi = System.currentTimeMillis()
        if (denemeler.size > 500) denemeler.values.removeAll { simdi - it.son > KILIT_MS }
        val d = denemeler.getOrPut(ip) { Deneme() }
        d.son = simdi
        if (++d.sayi >= 5) { d.sayi = 0; d.kilit = simdi + KILIT_MS; true } else false
    }

    private fun api(k: Socket, i: Istek, uzak: Boolean) {
        fun json(kod: Int, o: org.json.JSONObject) = yanit(k, kod, o.toString(), tur = "application/json")
        fun hata(kod: Int, m: String) = json(kod, org.json.JSONObject().put("error", m))
        if (!oturum(i, uzak)) return hata(401, "Giriş gerekli")
        if (i.metot != "GET" && i.basliklar["x-tv"] != "1") return hata(403, "Geçersiz istek")
        val v = Vpn.calisan ?: return hata(400, "VPN bölümü başlatılamadı")
        val b = if (i.govde.isBlank()) org.json.JSONObject() else
            runCatching { org.json.JSONObject(i.govde) }.getOrNull() ?: return hata(400, "Geçersiz istek")
        val (kod, o) = VpnApi(v).isle(i.metot, i.yol.substringBefore("?"), form(i.yol.substringAfter("?", "")), b)
        json(kod, o)
    }

    /** TV saatleri, filtre, PIN ve hızlı işlemler. VPN bölümü çalışmasa da kullanılabilir. */
    private fun tvApi(k: Socket, i: Istek, uzak: Boolean) {
        fun json(kod: Int, o: org.json.JSONObject) = yanit(k, kod, o.toString(), tur = "application/json")
        fun hata(kod: Int, m: String) = json(kod, org.json.JSONObject().put("error", m))
        if (!oturum(i, uzak)) return hata(401, "Giriş gerekli")
        if (i.basliklar["x-tv"] != "1") return hata(403, "Geçersiz istek")
        try {
            val b = org.json.JSONObject(i.govde.ifBlank { "{}" })
            when ("${i.metot} ${i.yol}") {
                "GET /tv/api/durum" -> json(200, TvApi.durum(Depo.oku(s), LocalDateTime.now(), s.ekranAcik(), uzak))
                "POST /tv/api/ayar" -> {
                    val a = Depo.oku(s)
                    TvApi.uygula(a, b)
                    if (!Depo.yaz(s, a)) return hata(500, "Kaydedilemedi, tekrar dene")
                    Depo.log(s, if (b.has("pin")) "PIN panelden değiştirildi" else "Ayarlar panelden kaydedildi")
                    json(200, org.json.JSONObject().put("mesaj", "Kaydedildi"))
                }
                "POST /tv/api/hizli" -> {
                    val m = when (b.optString("islem")) {
                        "kapat" -> { s.kapat("Panelden"); "TV kapatılıyor" }
                        "ek30" -> s.ekSure(30, "Panelden")
                        "iptal" -> s.ekSureIptal("Panelden")
                        else -> return hata(400, "Geçersiz işlem")
                    }
                    json(200, org.json.JSONObject().put("mesaj", m))
                }
                else -> hata(404, "Bulunamadı")
            }
        } catch (e: IllegalArgumentException) { hata(400, e.message ?: "Geçersiz değer") }
        catch (e: org.json.JSONException) { hata(400, "Geçersiz istek") }
    }

    private fun isle(k: Socket, uzak: Boolean) {
        val i = oku(k) ?: return
        if (i.yol.startsWith("/ugur/api/")) {
            fun hata(kod: Int, mesaj: String) = yanit(k, kod, org.json.JSONObject().put("hata", mesaj).toString(), tur = "application/json")
            if (!oturum(i, uzak)) return hata(401, "TV oturumu sona erdi")
            if (i.basliklar["x-tv"] != "1") return hata(403, "Geçersiz istek")
            val path=i.yol.removePrefix("/ugur/api/")
            if(path=="aktar" && (uzak || !k.inetAddress.isLoopbackAddress))return hata(403,"Yalnızca TV üzerinden aktarılabilir")
            val result=runCatching {
                s.ugur.api(i.metot,path,org.json.JSONObject(i.govde.ifBlank { "{}" }))
            }.getOrElse { return hata(400,"İşlem yapılamadı. Değerleri ve telefon IP adresini kontrol et.") }
            return yanit(k,200,result,tur="application/json")
        }
        if (i.yol.startsWith("/tv/api/")) return tvApi(k, i, uzak)
        if (i.yol.startsWith("/api/")) return api(k, i, uzak)
        val yol = i.yol.substringBefore("#")
        if (i.metot == "GET") {
            if (yol == "/cikis") return yanit(k, 303, konum = "/", cerez = "tvb=; Max-Age=0; Path=/")
            val a = Depo.oku(s)
            if (a.pin.isEmpty()) return yanit(k, 200, PanelHtml.mesajSayfasi("Önce TV'de PIN belirle", "TV'de <b>TV Bekçi</b> uygulamasını aç ve ilk kurulumda PIN belirle."))
            if (!oturum(i, uzak)) return yanit(k, 200, PanelHtml.giris(uzak = uzak))
            // Eski sayfaların yer imleri tek sayfadaki bölümüne gitsin
            if (yol == "/ugur") return yanit(k, 303, konum = "/#basliklar")
            if (yol == "/vpn") return yanit(k, 303, konum = "/#vpn")
            return yanit(k, 200, s.assets.open("panel.html").use { it.readBytes().toString(Charsets.UTF_8) })
        }
        if (i.metot != "POST") return yanit(k, 404, "")
        val v = form(i.govde)
        val a = Depo.oku(s)

        if (yol == "/giris") {
            val simdi = System.currentTimeMillis()
            val ip = (if (uzak) i.basliklar["cf-connecting-ip"] else null) ?: k.inetAddress.hostAddress.orEmpty()
            if (kilitli(ip)) return yanit(k, 429, PanelHtml.giris("Çok fazla yanlış deneme. 10 dakika bekle.", uzak))
            val pin = v["pin"].orEmpty().trim()
            val dogru = if (uzak) Vpn.calisan?.d?.s("panel_password").orEmpty() else a.pin
            if (a.pin.isNotEmpty() && dogru.isNotEmpty() && esit(pin, dogru)) {
                synchronized(denemeler) { denemeler.remove(ip) }
                oturumlar.values.removeAll { it.bitis < simdi }
                if (uzak) Depo.log(s, "Panele internetten girildi")
                val t = ByteArray(24).also { rastgele.nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
                oturumlar[t] = Oturum(simdi + 12 * 3600_000L, uzak)
                return yanit(k, 303, konum = "/", cerez = "tvb=$t; Max-Age=43200; Path=/; HttpOnly; SameSite=Strict" + if (uzak) "; Secure" else "")
            }
            Depo.log(s, if (uzak) "Panelde internetten yanlış parola denemesi" else "Panelde yanlış PIN denemesi")
            if (yanlis(ip)) Vpn.calisan?.telegram?.duyur("⚠️ Panelde 5 yanlış giriş denemesi ($ip). 10 dakika engellendi.")
            return yanit(k, 403, PanelHtml.giris(if (uzak) "Parola yanlış." else "PIN yanlış.", uzak))
        }
        yanit(k, 303, konum = "/")
    }
}
