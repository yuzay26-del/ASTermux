package com.yuzay.tvbekci

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/** Bekçinin panel ve Telegram'dan kullanılan işlemleri */
interface Bekci {
    fun durum(): String
    fun kapat(kaynak: String)
    fun ekSure(dk: Int, kaynak: String): String
    fun ekSureIptal(kaynak: String): String
}

/** VPN (sing-box) + Cloudflare tünelleri + sabit adres (Worker) + Telegram */
class Vpn(private val klasor: File, private val lib: String, val bekci: Bekci, private val lanIp: () -> String,
          val surum: String = "") {
    companion object {
        @Volatile var calisan: Vpn? = null
        const val PANEL_PORT = 8090
        /** Yalnızca 127.0.0.1: Cloudflare tüneli buraya bağlanır; burada PIN geçmez, panel parolası gerekir */
        const val UZAK_PORT = 8098
        private const val CF_API = "https://api.cloudflare.com/client/v4"
        private val ADRES = Regex("https://([a-z0-9-]+\\.trycloudflare\\.com)")
        fun tunelAdresi(satir: String) = ADRES.find(satir)?.groupValues?.get(1)?.takeIf { it != "api.trycloudflare.com" }
        fun kodla(s: String): String = URLEncoder.encode(s, "UTF-8")
        fun sure(sn: Long): String = when {
            sn >= 86400 -> "${sn / 86400} gün ${sn % 86400 / 3600} sa"
            sn >= 3600 -> "${sn / 3600} sa ${sn % 3600 / 60} dk"
            else -> "${sn / 60} dk"
        }
        private const val WORKER = """// TV Bekçi: sabit workers.dev adresinden güncel Cloudflare tüneline aktarım
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname !== env.WS_PATH || !env.ORIGIN_HOST) return new Response("Not found", { status: 404 });
    url.protocol = "https:"; url.hostname = env.ORIGIN_HOST; url.port = "";
    const headers = new Headers(request.headers);
    headers.set("Host", env.ORIGIN_HOST);
    return fetch(url.toString(), { method: request.method, headers });
  },
};
"""
    }

    val d = VpnDepo(File(klasor, "tvvpn.json"))
    private val kayitlar = ArrayDeque<String>()
    @Volatile var adres = ""; private set
    @Volatile var adresZamani = 0L; private set
    @Volatile var panelAdres = ""; private set
    @Volatile var sonTest: JSONObject? = null; private set
    @Volatile var cfwMesaj = "kapalı"; private set
    @Volatile var cfwZaman = ""; private set
    @Volatile var cfwTamam: Boolean? = null; private set
    private val cfwKilit = Any()
    private val basladi = System.currentTimeMillis()

    fun kayit(m: String) { synchronized(kayitlar) { kayitlar.addLast("${VpnDepo.simdi()} $m"); while (kayitlar.size > 300) kayitlar.removeFirst() } }
    fun kayitlar(tur: String, n: Int = 200): List<String>? = when (tur) {
        "panel" -> synchronized(kayitlar) { kayitlar.toList().takeLast(n) }
        "vpn" -> vpn.sonSatirlar(n); "tunel" -> tunel.sonSatirlar(n); else -> null
    }

    // GODEBUG: DNS'i Android'in kendi çözücüsüne yaptır (Go'nun okuyacağı resolv.conf Android'de yok)
    private val ortam = mapOf("GODEBUG" to "netdns=cgo", "HOME" to klasor.path, "TMPDIR" to klasor.path)
    private fun program(ad: String) = File(lib, "lib$ad.so").takeIf { it.canExecute() }?.path
    val programlarVar get() = program("singbox") != null && program("cloudflared") != null

    val vpn = Surec("vpn", klasor, ::kayit, {
        program("singbox")?.let { b ->
            val f = File(klasor, "sing-box.json"); f.writeText(singboxAyar().toString(2))
            Komut(listOf(b, "run", "-c", f.path), ortam)
        }
    })
    val tunel = Surec("tunel", klasor, ::kayit, {
        program("cloudflared")?.let { b ->
            if (sabitTunel()) { adresYaz(d.s("cf_hostname")); Komut(listOf(b, "tunnel", "--no-autoupdate", "run"), ortam + ("TUNNEL_TOKEN" to d.s("cf_token"))) }
            else { adresYaz(""); Komut(listOf(b, "tunnel", "--no-autoupdate", "--url", "http://127.0.0.1:${d.n("vless_port")}"), ortam) }
        }
    }, { l -> if (!sabitTunel()) tunelAdresi(l)?.let { adresYaz(it) } })
    val panelTunel = Surec("panel-tunel", klasor, ::kayit, {
        panelAdres = ""
        program("cloudflared")?.let { Komut(listOf(it, "tunnel", "--no-autoupdate", "--url", "http://127.0.0.1:$UZAK_PORT"), ortam) }
    }, { l -> tunelAdresi(l)?.let { panelAdresYaz(it) } })
    val telegram = Telegram(this)

    private fun sabitTunel() = d.s("cf_mode") == "token" && d.s("cf_token").isNotEmpty()
    fun arka(is_: () -> Unit) { Thread { runCatching(is_).onFailure { kayit("Hata: ${it.javaClass.simpleName}") } }.apply { isDaemon = true }.start() }

    fun baslat() {
        kayit("VPN bölümü başladı")
        if (d.b("acik")) { vpn.baslat(); tunel.baslat() }
        if (d.b("panel_public")) panelTunel.baslat()
        telegram.baslat()
    }
    fun durdur() { telegram.durdur(); panelTunel.durdur(); tunel.durdur(); vpn.durdur() }

    fun ac() { d.koy("acik" to true); vpn.baslat(); tunel.baslat() }
    fun kapat() { d.koy("acik" to false); tunel.durdur(); vpn.durdur(); adresYaz("") }
    fun panelInternet(acik: Boolean) {
        d.koy("panel_public" to acik)
        if (acik) panelTunel.baslat() else { panelTunel.durdur(); panelAdres = "" }
    }
    /** Ayar içe aktarıldıktan sonra her şeyi yeni ayarla başlat */
    fun uygula() { tunel.durdur(); vpn.durdur(); if (d.b("acik")) { vpn.baslat(); tunel.baslat() }; telegram.yenile() }

    fun singboxAyar(): JSONObject {
        fun dizi(vararg x: Any) = JSONArray().apply { x.forEach { put(it) } }
        fun ob(vararg x: Pair<String, Any>) = JSONObject().apply { x.forEach { put(it.first, it.second) } }
        val k = JSONArray().apply { d.kullanicilar().forEach { put(ob("name" to it.ad, "uuid" to it.uuid)) } }
        return ob(
            "log" to ob("level" to "warn", "timestamp" to true),
            "inbounds" to dizi(ob("type" to "vless", "tag" to "vless-in", "listen" to "127.0.0.1", "listen_port" to d.n("vless_port"),
                "users" to k, "transport" to ob("type" to "ws", "path" to d.s("ws_path")))),
            "outbounds" to dizi(ob("type" to "direct", "tag" to "direct")),
            // AdGuard: VPN kullananlara reklam ve izleyici engeli; tünelden geçen DNS yakalanıp buraya sorulur
            "dns" to ob("servers" to dizi(ob("type" to "udp", "tag" to "adguard", "server" to "94.140.14.14"),
                ob("type" to "udp", "tag" to "cloudflare", "server" to "1.1.1.1")), "final" to "adguard"),
            "route" to ob("rules" to dizi(ob("action" to "sniff"), ob("protocol" to "dns", "action" to "hijack-dns"),
                ob("port" to 53, "action" to "hijack-dns")), "default_domain_resolver" to "adguard", "final" to "direct"),
        )
    }

    // ---------------------------------------------------------------- adres
    private fun adresYaz(h: String) {
        val eski = adres; adres = h
        if (h == eski) return
        adresZamani = if (h.isEmpty()) 0 else System.currentTimeMillis()
        if (h.isEmpty()) return
        kayit("Genel adres: $h")
        if (d.b("cfw_enabled") && d.s("cfw_token").isNotEmpty()) arka { workerYukle("tünel adresi değişti") }
        else if (d.b("tg_notify")) telegram.duyur("🌐 Yeni VPN adresi: $h\n\n${linkler()}")
    }
    private fun panelAdresYaz(h: String) {
        if (h == panelAdres) return
        panelAdres = h; kayit("Panel dış adresi hazır")
        if (d.b("tg_notify")) telegram.duyur("🖥 Yeni panel adresi: https://$h")
    }

    fun sabitAktif() = d.b("cfw_enabled") && d.s("cfw_token").isNotEmpty() && d.s("cfw_host").isNotEmpty()
    fun linkAdresi() = if (sabitAktif()) d.s("cfw_host") else adres
    fun link(k: Kullanici, h: String = linkAdresi()): String = if (h.isEmpty()) "" else
        "vless://${k.uuid}@$h:443?encryption=none&security=tls&sni=${kodla(h)}&fp=chrome&type=ws&host=${kodla(h)}&path=${kodla(d.s("ws_path"))}" +
            "#" + kodla("TV-" + k.ad).replace("+", "%20")
    fun linkler(): String = if (linkAdresi().isEmpty()) "Henüz genel adres yok (VPN kapalı veya tünel bağlanıyor)."
        else d.kullanicilar().joinToString("\n\n") { "${it.ad}:\n${link(it)}" }.ifEmpty { "Kullanıcı yok." }

    // ---------------------------------------------------------------- Worker
    private fun cf(metot: String, yol: String, govde: ByteArray? = null, tur: String = "application/json"): JSONObject {
        val c = Ag.iste(metot, CF_API + yol, govde, tur, mapOf("Authorization" to "Bearer " + d.s("cfw_token")), 60_000)
        if (c.kod !in 200..299) {
            val h = c.json().optJSONArray("errors")
            throw IllegalStateException("Cloudflare HTTP ${c.kod}: " + (if (h == null || h.length() == 0) "ayrıntı yok" else h.getJSONObject(0).optString("message")))
        }
        return c.json()
    }
    private fun cfwYaz(m: String, ok: Boolean?) { cfwMesaj = m; cfwZaman = VpnDepo.simdi(); cfwTamam = ok }

    fun workerYukle(neden: String): String {
        if (!d.b("cfw_enabled") || d.s("cfw_token").isEmpty()) return "Sabit adres kapalı veya token girilmemiş."
        return synchronized(cfwKilit) {
            val h = adres
            if (h.isEmpty()) return "Tünel adresi henüz yok; tünel bağlanınca kendiliğinden kurulur."
            try {
                val hesap = d.s("cfw_account").ifEmpty {
                    cf("GET", "/accounts").optJSONArray("result")?.optJSONObject(0)?.optString("id")
                        ?: throw IllegalStateException("Token hiçbir hesaba erişemiyor")
                }
                var alt = runCatching { cf("GET", "/accounts/$hesap/workers/subdomain").optJSONObject("result")?.optString("subdomain") }.getOrNull().orEmpty()
                if (alt.isEmpty()) {
                    alt = "tvvpn-" + VpnDepo.hex(3)
                    cf("PUT", "/accounts/$hesap/workers/subdomain", JSONObject().put("subdomain", alt).toString().toByteArray())
                }
                val ad = d.s("cfw_name").replace(Regex("[^a-z0-9-]"), "").ifEmpty { "tvvpn" }
                val sinir = "----tvbekci" + VpnDepo.hex(8)
                cf("PUT", "/accounts/$hesap/workers/scripts/$ad", workerGovde(sinir, h), "multipart/form-data; boundary=$sinir")
                cf("POST", "/accounts/$hesap/workers/scripts/$ad/subdomain", """{"enabled":true,"previews_enabled":false}""".toByteArray())
                val yeni = "$ad.$alt.workers.dev"; val ilk = d.s("cfw_host") != yeni
                d.koy("cfw_account" to hesap, "cfw_host" to yeni)
                cfwYaz("Worker güncel → $h ($neden)", true); kayit(cfwMesaj)
                if (ilk && d.b("tg_notify")) telegram.duyur("📌 Sabit VPN adresi hazır: $yeni\n\n${linkler()}")
                "Sabit adres: $yeni\n$cfwMesaj"
            } catch (e: Exception) {
                cfwYaz("Worker güncellenemedi: " + if (e is IllegalStateException) e.message else "ağ hatası (${e.javaClass.simpleName})", false)
                kayit(cfwMesaj); cfwMesaj
            }
        }
    }
    fun workerGovde(sinir: String, h: String): ByteArray {
        fun bag(ad: String, v: String) = JSONObject().put("type", "plain_text").put("name", ad).put("text", v)
        val meta = JSONObject().put("main_module", "worker.js").put("compatibility_date", "2024-09-23")
            .put("bindings", JSONArray().put(bag("ORIGIN_HOST", h)).put(bag("WS_PATH", d.s("ws_path"))))
        fun parca(ad: String, dosya: String, tur: String, ic: String) =
            "--$sinir\r\nContent-Disposition: form-data; name=\"$ad\"; filename=\"$dosya\"\r\nContent-Type: $tur\r\n\r\n$ic\r\n"
        return (parca("metadata", "blob", "application/json", meta.toString()) +
            parca("worker.js", "worker.js", "application/javascript+module", WORKER) + "--$sinir--\r\n").toByteArray()
    }

    // ---------------------------------------------------------------- kullanıcı, test, sistem
    fun kullaniciEkle(ad0: String): Kullanici {
        val ad = ad0.trim()
        require(VpnDepo.KULLANICI.matches(ad)) { "Geçersiz ad. Harf, rakam, nokta, tire; en fazla 24 karakter." }
        val k = Kullanici(ad, java.util.UUID.randomUUID().toString(), VpnDepo.simdi())
        synchronized(d) {
            require(d.kullanicilar().none { it.ad == ad }) { "Bu adda kullanıcı zaten var." }
            d.kullaniciYaz(d.kullanicilar() + k)
        }
        if (vpn.istenen) vpn.yenidenBaslat()
        kayit("Kullanıcı eklendi: $ad"); return k
    }
    fun kullaniciSil(ad: String): String {
        synchronized(d) {
            val l = d.kullanicilar()
            require(l.any { it.ad == ad }) { "Kullanıcı bulunamadı." }
            d.kullaniciYaz(l.filter { it.ad != ad })
        }
        if (vpn.istenen) vpn.yenidenBaslat()
        kayit("Kullanıcı silindi: $ad"); return "Silindi: $ad"
    }

    private fun hedefTest(h: String, ad: String): Pair<Boolean, String> {
        if (h.isEmpty()) return false to "$ad: adres yok."
        val t = System.currentTimeMillis()
        return try {
            // sing-box, WebSocket olmayan isteğe 400 döner = istek uca kadar ulaştı
            val kod = Ag.iste("GET", "https://$h${d.s("ws_path")}", sure = 12_000).kod
            val ok = kod !in listOf(403, 404, 502, 503, 504, 530)
            ok to "$ad ${if (ok) "çalışıyor" else "yanıt vermiyor"} (HTTP $kod, ${System.currentTimeMillis() - t} ms)"
        } catch (e: Exception) { false to "$ad: ulaşılamadı (${e.javaClass.simpleName})" }
    }
    fun test(): String {
        var (ok, m) = hedefTest(adres, "Tünel")
        if (sabitAktif()) { val (o2, m2) = hedefTest(d.s("cfw_host"), "Sabit adres"); ok = ok && o2; m += "\n$m2" }
        sonTest = JSONObject().put("ok", ok).put("at", VpnDepo.simdi()).put("msg", m)
        return m
    }
    fun adresBekle(sn: Int): Boolean { repeat(sn) { if (adres.isNotEmpty()) return true; Thread.sleep(1000) }; return adres.isNotEmpty() }
    fun lan() = lanIp()

    fun sistem(): JSONObject {
        val o = JSONObject().put("cores", Runtime.getRuntime().availableProcessors()).put("lan", lanIp())
            .put("disk_free_mb", klasor.usableSpace shr 20).put("disk_total_mb", klasor.totalSpace shr 20)
        runCatching {
            val m = File("/proc/meminfo").readLines().associate { it.substringBefore(":") to it.substringAfter(":").trim().substringBefore(" ").toLong() }
            o.put("mem_total_mb", m.getValue("MemTotal") / 1024).put("mem_free_mb", m.getValue("MemAvailable") / 1024)
        }
        runCatching { o.put("uptime", android.os.SystemClock.elapsedRealtime() / 1000) }
        return o
    }
    private fun bilgi(s: Surec) = JSONObject().put("running", s.calisiyor).put("wanted", s.istenen).put("restarts", s.yenidenSayisi)
        .put("uptime", if (s.calisiyor) (System.currentTimeMillis() - s.basladi) / 1000 else 0)

    fun durum(): JSONObject = JSONObject().put("version", surum).put("host", adres).put("url_since", adresZamani / 1000)
        .put("vpn", bilgi(vpn)).put("tunnel", bilgi(tunel)).put("panel_tunnel", bilgi(panelTunel))
        .put("tg", telegram.durum).put("tg_notify", d.b("tg_notify")).put("cf_mode", d.s("cf_mode"))
        .put("users", d.kullanicilar().size).put("sys", sistem()).put("last_test", sonTest ?: JSONObject.NULL)
        .put("panel_uptime", (System.currentTimeMillis() - basladi) / 1000)
        .put("panel_host", panelAdres).put("panel_public", d.b("panel_public")).put("link_host", linkAdresi())
        .put("cfw", JSONObject().put("active", sabitAktif()).put("host", d.s("cfw_host")).put("msg", cfwMesaj).put("ok", cfwTamam ?: JSONObject.NULL))
        .put("bins", JSONObject().put("sing-box", program("singbox") != null).put("cloudflared", program("cloudflared") != null))

    // ---------------------------------------------------------------- ortak komutlar (panel + Telegram)
    class Tanim(val ad: String, val aciklama: String, val deger: String = "")
    val komutlar = listOf(
        Tanim("mod","Evde, otomatik veya dışarıda","evde/otomatik/disarida"),
        Tanim("duraklat","Başlık denetimine ara ver, 0 ile devam et","dakika"),
        Tanim("basliklar","Başlıklar ve bölüm sınırları"),
        Tanim("izlenenler","Son yedi günün bölüm sayaçları"),
        Tanim("uyku","Uyku ekranını başlat veya bu geceyi atla","simdi/atla"),
        Tanim("tv", "TV Bekçi durumu"), Tanim("tvkapat", "TV'yi şimdi kapat"), Tanim("izin", "TV'ye ek süre ver (varsayılan 30)", "dakika"),
        Tanim("izinbitir", "Ek süreyi iptal et"),
        Tanim("durum", "VPN durumu"), Tanim("url", "Güncel VPN adresi"), Tanim("panelurl", "Panel adresleri"),
        Tanim("linkler", "Tüm bağlantı linkleri"), Tanim("kullanicilar", "Kullanıcı listesi"),
        Tanim("ekle", "Kullanıcı ekle", "ad"), Tanim("sil", "Kullanıcı sil", "ad"),
        Tanim("baslat", "VPN ve tüneli başlat"), Tanim("durdur", "VPN ve tüneli durdur"), Tanim("yeniden", "VPN ve tüneli yeniden başlat"),
        Tanim("yeniurl", "Yeni Cloudflare adresi al"), Tanim("sabitadres", "Sabit adresi güncelle"), Tanim("test", "Tünel erişim testi"),
        Tanim("sistem", "RAM ve disk"), Tanim("log", "Son kayıtlar: vpn, tunel, panel", "tür"),
        Tanim("bildirim", "Bildirimleri aç veya kapat", "ac/kapat"), Tanim("izinli", "İzinli Telegram hesapları"),
        Tanim("izinver", "Telegram hesabına izin ver", "id"), Tanim("izinkaldir", "Telegram iznini kaldır", "id"), Tanim("yardim", "Komut listesi"),
    )

    fun durumMetni(): String {
        fun st(s: Surec) = if (s.calisiyor) "çalışıyor (${sure((System.currentTimeMillis() - s.basladi) / 1000)})" else "durdu"
        return "VPN: ${st(vpn)}\nTünel: ${st(tunel)}\nAdres: ${adres.ifEmpty { "yok" }}\nSabit adres: ${if (sabitAktif()) d.s("cfw_host") else "kapalı"}\n" +
            "Kullanıcı: ${d.kullanicilar().size}\nTelegram: ${telegram.durum}"
    }

    fun komut(ad0: String, deger0: String = "", kaynak: String = "Panelden"): String {
        val ad = ad0.trim().lowercase(java.util.Locale.ROOT); val v = deger0.trim()
        if (komutlar.none { it.ad == ad }) return "Bilinmeyen komut. Liste için: yardim"
        kayit("Komut: $ad")
        return try {
            when (ad) {
                "mod","duraklat","basliklar","izlenenler","uyku" -> {
                    val panel=(bekci as? BekciServisi)?.ugur ?: return "Denetim servisi kapalı"
                    try {
                        when(ad){
                            "basliklar" -> JSONArray(panel.api("GET",ad,JSONObject())).items().joinToString("\n"){
                                it.getString("metin")+" · "+if(it.getBoolean("aktif"))it.getInt("limit").toString() else "kapalı"
                            }.ifEmpty{"Kural yok"}
                            "izlenenler" -> JSONObject(panel.api("GET",ad,JSONObject())).getJSONArray("liste").items().take(20).joinToString("\n"){
                                it.getString("baslik")+" · "+it.getInt("sayi")
                            }.ifEmpty{"Kayıt yok"}
                            else -> {
                                val path=if(ad=="uyku")"uyku/"+v else ad
                                panel.api("POST",path,JSONObject().put("mod",v).put("dk",v.toIntOrNull()?:-1))
                                "Uygulandı: $ad $v"
                            }
                        }
                    }catch(_:Exception){"Değeri veya telefon IP ayarını kontrol edin."}
                }
                "tv" -> bekci.durum()
                "tvkapat" -> { bekci.kapat(kaynak); "TV kapatılıyor." }
                "izin" -> {
                    val dk = if (v.isEmpty()) 30 else v.toIntOrNull() ?: 0
                    if (dk !in 1..240) "1 ile 240 arasında bir dakika yazın." else bekci.ekSure(dk, kaynak)
                }
                "izinbitir" -> bekci.ekSureIptal(kaynak)
                "durum" -> durumMetni()
                "url" -> if (adres.isEmpty()) "Genel adres yok." else "Adres: $adres\nŞu süredir: ${sure((System.currentTimeMillis() - adresZamani) / 1000)}"
                "panelurl" -> "Ev ağından: http://${lanIp()}:$PANEL_PORT\n" + when {
                    !d.b("panel_public") -> "Panel internete kapalı."; panelAdres.isEmpty() -> "Panel tüneli bağlanıyor."; else -> "Dışarıdan: https://$panelAdres" }
                "linkler" -> linkler()
                "kullanicilar" -> d.kullanicilar().joinToString("\n") { "• ${it.ad} (eklendi ${it.eklendi})" }.ifEmpty { "Kullanıcı yok." }
                "ekle" -> kullaniciEkle(v).let { "Eklendi: ${it.ad}\n\n" + link(it).ifEmpty { "Adres hazır olunca link oluşacak." } }
                "sil" -> kullaniciSil(v)
                "baslat" -> if (!programlarVar) "VPN programları bu cihazda yok (32 bit ARM gerekir)." else { ac(); adresBekle(25); durumMetni() }
                "durdur" -> { kapat(); "VPN ve tünel durduruldu." }
                "yeniden" -> { kapat(); ac(); adresBekle(30); durumMetni() }
                "yeniurl" -> when {
                    d.s("cf_mode") == "token" -> "Sabit adres modundasınız; adres değişmez."
                    !tunel.istenen -> "VPN kapalı; önce başlatın."
                    else -> { tunel.durdur(); adresYaz(""); tunel.baslat(); if (adresBekle(30)) "Yeni adres: $adres" else "Yeni adres henüz alınamadı, birazdan url komutunu deneyin." }
                }
                "sabitadres" -> workerYukle("elle")
                "test" -> test()
                "sistem" -> sistem().let { "Ev ağı IP: ${it.optString("lan")}\nRAM boş: ${it.opt("mem_free_mb")} / ${it.opt("mem_total_mb")} MB\nDisk boş: ${it.opt("disk_free_mb")} / ${it.opt("disk_total_mb")} MB" }
                "log" -> (kayitlar(v.ifEmpty { "panel" }, 25) ?: return "Tür: vpn, tunel veya panel").joinToString("\n").ifEmpty { "Kayıt yok." }
                "bildirim" -> { d.koy("tg_notify" to when (v) { "ac", "aç" -> true; "kapat" -> false; else -> !d.b("tg_notify") }); "Bildirimler " + if (d.b("tg_notify")) "açık" else "kapalı" }
                "izinli" -> d.izinliler().joinToString("\n").ifEmpty { "Liste boş. Panelden Telegram ID ekleyin." }
                "izinver" -> v.toLongOrNull()?.let { d.izinliYaz(d.izinliler() + it); "İzin verildi: $it" } ?: "Kullanım: izinver <sayısal Telegram ID>"
                "izinkaldir" -> v.toLongOrNull()?.let { d.izinliYaz(d.izinliler() - it); "İzin kaldırıldı: $it" } ?: "Kullanım: izinkaldir <ID>"
                else -> komutlar.joinToString("\n") { "/${it.ad}${if (it.deger.isEmpty()) "" else " <${it.deger}>"} — ${it.aciklama}" }
            }
        } catch (e: IllegalArgumentException) { e.message ?: "Geçersiz değer" }
    }
}
