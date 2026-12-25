package com.yuzay.tvbekci

import org.json.JSONArray
import org.json.JSONObject

/** VPN panelinin JSON arayüzü. Oturum ve X-TV denetimi PanelSunucu'da yapılır. */
class VpnApi(private val v: Vpn) {
    private fun hata(m: String, kod: Int = 400) = kod to JSONObject().put("error", m)
    private fun ok() = 200 to JSONObject().put("ok", true)
    private fun maske(t: String) = if (t.length > 10) t.take(4) + "…" + t.takeLast(4) else if (t.isEmpty()) "" else "…"

    fun isle(metot: String, yol: String, sorgu: Map<String, String>, b: JSONObject): Pair<Int, JSONObject> = try {
        when ("$metot $yol") {
            "GET /api/me" -> 200 to JSONObject().put("auth", true).put("version", v.surum)
            "GET /api/status" -> 200 to v.durum()
            "GET /api/users" -> 200 to JSONObject().put("host", v.linkAdresi()).put("fixed", v.sabitAktif()).put("users", JSONArray().apply {
                v.d.kullanicilar().forEach { put(JSONObject().put("name", it.ad).put("created", it.eklendi).put("link", v.link(it))) } })
            "GET /api/logs" -> 200 to JSONObject().put("lines", JSONArray(v.kayitlar(sorgu["t"] ?: "panel") ?: emptyList<String>()))
            "GET /api/settings" -> 200 to ayarlar()
            "GET /api/commands" -> 200 to JSONObject().put("commands", JSONArray().apply {
                v.komutlar.forEach { put(JSONObject().put("name", it.ad).put("desc", it.aciklama).put("arg", it.deger)) } })
            "POST /api/cmd" -> 200 to JSONObject().put("ok", true).put("text", v.komut(b.optString("cmd"), b.optString("arg")))
            "POST /api/users" -> { v.kullaniciEkle(b.optString("name")); ok() }
            "DELETE /api/users" -> { v.kullaniciSil(sorgu["name"].orEmpty()); ok() }
            "POST /api/settings" -> kaydet(b)
            "POST /api/ice-aktar" -> {
                val m = v.d.iceAktar(b.optJSONObject("config") ?: throw IllegalArgumentException("Ayar metni geçerli değil"))
                v.arka { v.uygula() }; v.kayit("Eski tvvpn ayarları alındı"); 200 to JSONObject().put("ok", true).put("text", m)
            }
            "POST /api/tg/test" -> when {
                v.d.s("tg_token").isEmpty() -> hata("Önce token girin")
                v.d.izinliler().isEmpty() -> hata("İzinli hesap yok. Telegram ID ekleyin.")
                else -> { v.telegram.duyur("✅ TV Bekçi test mesajı\n\n" + v.durumMetni()); ok() }
            }
            else -> hata("Bulunamadı", 404)
        }
    } catch (e: IllegalArgumentException) { hata(e.message ?: "Geçersiz değer") }
    catch (e: org.json.JSONException) { hata("Ayar metni eksik veya bozuk") }

    private fun ayarlar(): JSONObject = v.d.let { d -> JSONObject()
        .put("tg_token_mask", maske(d.s("tg_token"))).put("tg_set", d.s("tg_token").isNotEmpty()).put("tg_allowed", JSONArray(d.izinliler()))
        .put("tg_notify", d.b("tg_notify")).put("tg_state", v.telegram.durum).put("cf_mode", d.s("cf_mode")).put("cf_token_set", d.s("cf_token").isNotEmpty())
        .put("cf_hostname", d.s("cf_hostname")).put("ws_path", d.s("ws_path")).put("vless_port", d.n("vless_port")).put("panel_port", Vpn.PANEL_PORT)
        .put("panel_public", d.b("panel_public")).put("panel_host", v.panelAdres).put("cfw_enabled", d.b("cfw_enabled"))
        .put("cfw_token_set", d.s("cfw_token").isNotEmpty()).put("cfw_token_mask", maske(d.s("cfw_token"))).put("cfw_host", d.s("cfw_host"))
        .put("cfw_msg", v.cfwMesaj).put("cfw_at", v.cfwZaman).put("cfw_ok", v.cfwTamam ?: JSONObject.NULL) }

    private fun kaydet(b: JSONObject): Pair<Int, JSONObject> {
        val d = v.d
        // Önce doğrula, sonra yaz: yarım kayıt kalmasın
        val tg = b.optString("tg_token").trim(); if (tg.isNotEmpty()) require(VpnDepo.TOKEN_TG.matches(tg)) { "Token biçimi geçersiz (123456:ABC… olmalı)" }
        val cfw = b.optString("cfw_token").trim(); if (cfw.isNotEmpty()) require(VpnDepo.TOKEN_CF.matches(cfw)) { "Cloudflare API token biçimi geçersiz" }
        val parola = b.optString("panel_password")
        if (parola.isNotEmpty()) require(parola.length >= VpnDepo.PAROLA_EN_AZ) { "Parola en az ${VpnDepo.PAROLA_EN_AZ} karakter olmalı" }
        val izin = b.optJSONArray("tg_allowed")?.let { a -> (0 until a.length()).mapNotNull { a.get(it).toString().trim().toLongOrNull() } }

        if (b.optBoolean("tg_token_clear")) { d.koy("tg_token" to ""); v.telegram.yenile() }
        else if (tg.isNotEmpty()) { d.koy("tg_token" to tg); v.telegram.yenile() }
        izin?.let { d.izinliYaz(it) }
        if (b.has("tg_notify")) d.koy("tg_notify" to b.optBoolean("tg_notify"))

        var tunelYeni = false
        if (b.optBoolean("cf_token_clear")) { d.koy("cf_token" to "", "cf_mode" to "quick"); tunelYeni = true }
        else {
            b.optString("cf_token").trim().takeIf { it.isNotEmpty() }?.let { d.koy("cf_token" to it); tunelYeni = true }
            if (b.has("cf_hostname")) d.koy("cf_hostname" to b.optString("cf_hostname").trim().lowercase().removePrefix("https://").trim('/'))
            val mod = b.optString("cf_mode")
            if (mod in listOf("quick", "token")) { d.koy("cf_mode" to if (mod == "token" && d.s("cf_token").isNotEmpty()) "token" else "quick"); tunelYeni = true }
        }
        if (tunelYeni && v.tunel.istenen) v.arka { v.tunel.yenidenBaslat() }

        if (b.optBoolean("cfw_token_clear")) d.koy("cfw_token" to "", "cfw_enabled" to false, "cfw_host" to "", "cfw_account" to "")
        else {
            if (cfw.isNotEmpty()) d.koy("cfw_token" to cfw, "cfw_account" to "")
            if (b.has("cfw_enabled")) d.koy("cfw_enabled" to b.optBoolean("cfw_enabled"))
            if ((cfw.isNotEmpty() || b.has("cfw_enabled")) && d.b("cfw_enabled")) v.arka { v.workerYukle("ayarlar") }
        }
        if (b.has("panel_public")) v.arka { v.panelInternet(b.optBoolean("panel_public")) }
        if (parola.isNotEmpty()) d.koy("panel_password" to parola)
        v.kayit("Ayarlar güncellendi")
        return ok()
    }
}
