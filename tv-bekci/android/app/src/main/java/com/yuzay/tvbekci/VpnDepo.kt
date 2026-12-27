package com.yuzay.tvbekci

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID

class Kullanici(val ad: String, val uuid: String, val eklendi: String)

/** VPN / tünel / Telegram ayarları: uygulamanın özel klasöründe tvvpn.json */
class VpnDepo(private val dosya: File) {
    companion object {
        private val rast = SecureRandom()
        fun hex(bayt: Int) = ByteArray(bayt).also { rast.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        fun parola() = ByteArray(12).also { rast.nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        fun simdi(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        const val PAROLA_EN_AZ = 10
        val TOKEN_TG = Regex("^\\d{5,}:[\\w-]{20,}$")
        val TOKEN_CF = Regex("^[\\w-]{30,}$")
        val HESAP_CF = Regex("^[0-9a-f]{32}$")
        val KULLANICI = Regex("^[\\p{L}\\p{N}_.-]{1,24}$")
        private val YOL = Regex("^/[A-Za-z0-9_-]{1,64}$")
    }

    private val o: JSONObject = (if (dosya.exists()) runCatching { JSONObject(dosya.readText()) }.getOrNull() else null) ?: JSONObject()

    init {
        fun vars(k: String, v: Any) { if (!o.has(k)) o.put(k, v) }
        vars("acik", false)              // VPN + tünel: kullanıcı açana kadar kapalı
        vars("panel_public", false)      // panel internete kapalı başlar
        vars("panel_password", parola())
        vars("vless_port", 10809)        // Termux'taki eski tvvpn 10808 kullanır; çakışmasın
        vars("ws_path", "/" + hex(8))
        vars("users", JSONArray()); vars("cf_mode", "quick"); vars("cf_token", ""); vars("cf_hostname", "")
        vars("tg_token", ""); vars("tg_allowed", JSONArray()); vars("tg_notify", true)
        vars("cfw_enabled", false); vars("cfw_token", ""); vars("cfw_account", ""); vars("cfw_name", "tvvpn"); vars("cfw_host", "")
        if (kullanicilar().isEmpty()) kullaniciYaz(listOf(Kullanici("telefon", UUID.randomUUID().toString(), simdi())))
        else kaydet()
    }

    @Synchronized fun s(k: String): String = o.optString(k, "")
    @Synchronized fun b(k: String): Boolean = o.optBoolean(k, false)
    @Synchronized fun n(k: String): Int = o.optInt(k, 0)
    @Synchronized fun koy(vararg c: Pair<String, Any>) { c.forEach { o.put(it.first, it.second) }; kaydet() }

    @Synchronized private fun kaydet() {
        val g = File(dosya.path + ".tmp")
        g.writeText(o.toString(2))
        if (!g.renameTo(dosya)) { dosya.writeText(g.readText()); g.delete() }
    }

    @Synchronized fun kullanicilar(): List<Kullanici> = o.getJSONArray("users").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { Kullanici(it.getString("name"), it.getString("uuid"), it.optString("created", "?")) }
    }
    @Synchronized fun kullaniciYaz(l: List<Kullanici>) = koy("users" to JSONArray().apply {
        l.forEach { put(JSONObject().put("name", it.ad).put("uuid", it.uuid).put("created", it.eklendi)) }
    })

    @Synchronized fun izinliler(): List<Long> = o.getJSONArray("tg_allowed").let { a -> (0 until a.length()).map { a.getLong(it) } }
    @Synchronized fun izinliYaz(l: Collection<Long>) = koy("tg_allowed" to JSONArray().apply { l.distinct().sorted().forEach { put(it) } })

    /**
     * Termux'taki tvvpn'in config.json dosyasını alır; telefonlardaki linkler çalışmaya devam eder.
     * Panel parolası bilerek alınmaz. Önce her şey doğrulanır, sonra yazılır.
     */
    fun iceAktar(j: JSONObject): String {
        val yol = j.optString("ws_path")
        require(YOL.matches(yol)) { "ws_path eksik veya geçersiz" }
        val ka = j.optJSONArray("users") ?: throw IllegalArgumentException("users eksik")
        val k = (0 until ka.length()).map { ka.getJSONObject(it) }.map {
            val ad = it.optString("name"); require(KULLANICI.matches(ad)) { "geçersiz kullanıcı adı" }
            Kullanici(ad, UUID.fromString(it.optString("uuid")).toString(), it.optString("created", "?"))
        }
        require(k.isNotEmpty() && k.map { it.ad }.distinct().size == k.size) { "kullanıcı listesi boş veya tekrarlı" }
        val tg = j.optString("tg_token"); require(tg.isEmpty() || TOKEN_TG.matches(tg)) { "Telegram token'ı geçersiz" }
        val cfw = j.optString("cfw_token"); require(cfw.isEmpty() || TOKEN_CF.matches(cfw)) { "Cloudflare token'ı geçersiz" }
        val izin = j.optJSONArray("tg_allowed")?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()
        val hesap = j.optString("cfw_account").takeIf { HESAP_CF.matches(it) } ?: ""
        val sabit = j.optString("cf_mode") == "token" && j.optString("cf_token").isNotEmpty()
        synchronized(this) {
            kullaniciYaz(k); izinliYaz(izin)
            koy("ws_path" to yol, "tg_token" to tg, "tg_notify" to j.optBoolean("tg_notify", true),
                "cf_mode" to (if (sabit) "token" else "quick"), "cf_token" to j.optString("cf_token"), "cf_hostname" to j.optString("cf_hostname"),
                "cfw_enabled" to (j.optBoolean("cfw_enabled") && cfw.isNotEmpty()), "cfw_token" to cfw, "cfw_account" to hesap,
                "cfw_name" to j.optString("cfw_name", "tvvpn"), "cfw_host" to j.optString("cfw_host"))
            // Kendi Cloudflare tünelinde port Cloudflare tarafında kayıtlıdır; aynı kalmalı
            if (sabit) koy("vless_port" to j.optInt("vless_port", 10808).coerceIn(1024, 65535))
        }
        return "${k.size} kullanıcı alındı" + (if (tg.isNotEmpty()) ", Telegram botu" else "") + (if (cfw.isNotEmpty()) ", sabit adres" else "")
    }
}
