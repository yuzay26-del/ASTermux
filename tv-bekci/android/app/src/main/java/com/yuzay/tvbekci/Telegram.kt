package com.yuzay.tvbekci

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Telegram botu. Yalnızca izinli hesaplara yanıt verir; izinliler panelden eklenir. */
class Telegram(private val v: Vpn) {
    @Volatile var durum = "kapalı"; private set
    private val kilit = Object()
    @Volatile private var nesil = 0
    private val bekleyen = ConcurrentHashMap<Long, String>()
    private val menu = listOf(
        listOf("📺 TV" to "tv", "⏻ TV'yi kapat" to "tvkapat"), listOf("＋30 dk izin" to "izin", "İzni bitir" to "izinbitir"),
        listOf("🐞 Başlıklar" to "basliklar", "İzlenenler" to "izlenenler"),
        listOf("📊 VPN" to "durum", "🔗 Linkler" to "linkler", "🖥 Panel" to "panelurl"),
        listOf("👥 Kullanıcılar" to "kullanicilar", "➕ Ekle" to "ekle", "➖ Sil" to "sil"),
        listOf("▶️ Başlat" to "baslat", "⏹ Durdur" to "durdur", "🔄 Yeniden" to "yeniden"),
        listOf("🩺 Test" to "test", "🖥 Sistem" to "sistem", "📜 Kayıtlar" to "log"), listOf("❓ Yardım" to "yardim"))

    fun baslat() { val g = synchronized(kilit) { ++nesil }; Thread({ dongu(g) }, "telegram").apply { isDaemon = true }.start() }
    fun durdur() { synchronized(kilit) { nesil++; kilit.notifyAll() }; durum = "kapalı" }
    fun yenile() { durdur(); baslat() }
    private fun bekle(g: Int, ms: Long) = synchronized(kilit) { if (g == nesil) kilit.wait(ms) }

    private fun api(tok: String, metot: String, o: JSONObject = JSONObject(), sure: Int = 20_000) =
        Ag.iste("POST", "https://api.telegram.org/bot$tok/$metot", o.toString().toByteArray(), sure = sure)

    private fun tuslar(l: List<List<Pair<String, String>>>) = JSONObject().put("inline_keyboard", JSONArray().apply {
        l.forEach { s -> put(JSONArray().apply { s.forEach { (t, k) -> put(JSONObject().put("text", t).put("callback_data", k)) } }) } })

    fun gonder(sohbet: Long, metin: String, tus: JSONObject? = null) {
        val tok = v.d.s("tg_token"); if (tok.isEmpty()) return
        val p = metin.chunked(3900).ifEmpty { listOf("—") }
        p.forEachIndexed { i, m ->
            val o = JSONObject().put("chat_id", sohbet).put("text", m).put("disable_web_page_preview", true)
            if (tus != null && i == p.size - 1) o.put("reply_markup", tus)
            runCatching { api(tok, "sendMessage", o).kod }.onSuccess { if (it != 200) v.kayit("Telegram gönderilemedi: HTTP $it") }
                .onFailure { v.kayit("Telegram gönderilemedi: ${it.javaClass.simpleName}") }
        }
    }
    fun duyur(m: String) { if (v.d.s("tg_token").isNotEmpty()) v.d.izinliler().let { l -> v.arka { l.forEach { gonder(it, m) } } } }

    private fun dongu(g: Int) {
        var tok = ""; var ad = ""; var son = 0L; var hata = 0; var sonHata = ""
        fun sorun(m: String) {
            hata++; durum = "sorun: $m"
            if (m != sonHata) { v.kayit("Telegram $durum"); sonHata = m }
            bekle(g, listOf(5L, 10L, 30L, 60L)[minOf(hata, 4) - 1] * 1000)
        }
        while (g == nesil) {
            val t = v.d.s("tg_token")
            if (t.isEmpty()) { durum = "kapalı (token yok)"; bekle(g, 60_000); continue }
            try {
                if (t != tok) {
                    val c = api(t, "getMe")
                    if (c.kod != 200) { sorun(if (c.kod == 401 || c.kod == 404) "token geçersiz" else "HTTP ${c.kod}"); continue }
                    ad = c.json().getJSONObject("result").optString("username")
                    val k = JSONArray().put(JSONObject().put("command", "menu").put("description", "Butonlu menü"))
                    v.komutlar.forEach { k.put(JSONObject().put("command", it.ad).put("description", it.aciklama)) }
                    api(t, "setMyCommands", JSONObject().put("commands", k))
                    tok = t; son = 0
                }
                val c = api(t, "getUpdates", JSONObject().put("offset", son).put("timeout", 25)
                    .put("allowed_updates", JSONArray().put("message").put("callback_query")), 40_000)
                if (g != nesil) return
                if (c.kod != 200) {
                    if (c.kod == 401) tok = ""
                    sorun(if (c.kod == 409) "çakışma: bu bot başka bir programda da çalışıyor" else "HTTP ${c.kod}"); continue
                }
                hata = 0; sonHata = ""; durum = "bağlı: @$ad"
                val r = c.json().optJSONArray("result") ?: continue
                for (i in 0 until r.length()) {
                    val u = r.getJSONObject(i); son = u.getLong("update_id") + 1
                    runCatching { isle(u) }.onFailure { v.kayit("Telegram işleme hatası: ${it.javaClass.simpleName}") }
                }
            } catch (e: Exception) { if (g == nesil) sorun("ağ hatası (${e.javaClass.simpleName})") }
        }
    }

    private fun izinli(kim: Long, sohbet: Long): Boolean {
        if (kim in v.d.izinliler()) return true
        gonder(sohbet, "Bu botu kullanma izniniz yok. Telegram kimliğiniz: $kim\nPanel → Telegram → İzinli hesaplar bölümünden eklenebilir.")
        return false
    }
    private fun don(sohbet: Long, m: String) = gonder(sohbet, m, tuslar(listOf(listOf("☰ Menü" to "c:menu"))))

    private fun isle(u: JSONObject) {
        u.optJSONObject("callback_query")?.let { q ->
            runCatching { api(v.d.s("tg_token"), "answerCallbackQuery", JSONObject().put("callback_query_id", q.getString("id"))) }
            val s = q.getJSONObject("message").getJSONObject("chat").getLong("id")
            if (!izinli(q.getJSONObject("from").getLong("id"), s)) return
            val veri = q.optString("data"); val deger = veri.substringAfter(":")
            when (veri.substringBefore(":")) {
                "c" -> komut(s, deger, ""); "s" -> don(s, v.komut("sil", deger, "Telegram'dan")); "l" -> don(s, v.komut("log", deger, "Telegram'dan"))
            }
            return
        }
        val m = u.optJSONObject("message") ?: return
        val metin = m.optString("text").trim(); if (metin.isEmpty()) return
        val s = m.getJSONObject("chat").getLong("id")
        if (!izinli(m.optJSONObject("from")?.optLong("id") ?: return, s)) return
        if (metin.startsWith("/")) {
            bekleyen.remove(s)
            komut(s, metin.drop(1).substringBefore(" ").substringBefore("@").lowercase(java.util.Locale.ROOT), metin.substringAfter(" ", "").trim())
        } else bekleyen.remove(s)?.let { don(s, v.komut(it, metin, "Telegram'dan")) } ?: menuGonder(s)
    }
    private fun menuGonder(s: Long) = gonder(s, "TV Bekçi menüsü", tuslar(menu.map { r -> r.map { it.first to "c:" + it.second } }))

    private fun komut(s: Long, ad: String, deger: String) {
        when {
            ad == "menu" || ad == "start" -> menuGonder(s)
            ad == "ekle" && deger.isEmpty() -> { bekleyen[s] = "ekle"; gonder(s, "Yeni kullanıcının adını yazın:") }
            ad == "sil" && deger.isEmpty() -> gonder(s, "Silinecek kullanıcıyı seçin:", tuslar(v.d.kullanicilar().map { listOf("🗑 " + it.ad to "s:" + it.ad) }))
            ad == "log" && deger.isEmpty() -> gonder(s, "Hangi kayıt?", tuslar(listOf(listOf("VPN" to "l:vpn", "Tünel" to "l:tunel", "Panel" to "l:panel"))))
            else -> don(s, v.komut(ad, deger, "Telegram'dan"))
        }
    }
}
