package com.yuzay.tvbekci

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Cevap(val kod: Int, val govde: String) {
    fun json(): JSONObject = runCatching { JSONObject(govde) }.getOrDefault(JSONObject())
}

object Ag {
    /** Hata iletileri adresi (dolayısıyla token'ı) içermesin diye yalnızca kod ve gövde döner. */
    fun iste(metot: String, adres: String, govde: ByteArray? = null, tur: String = "application/json",
             baslik: Map<String, String> = emptyMap(), sure: Int = 30_000): Cevap {
        val c = URL(adres).openConnection() as HttpURLConnection
        try {
            c.requestMethod = metot; c.connectTimeout = minOf(sure, 15_000); c.readTimeout = sure
            c.instanceFollowRedirects = false; c.setRequestProperty("User-Agent", "curl/8.10.1")
            baslik.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (govde != null) { c.doOutput = true; c.setRequestProperty("Content-Type", tur); c.outputStream.use { it.write(govde) } }
            val kod = c.responseCode
            val a = if (kod >= 400) c.errorStream else c.inputStream
            return Cevap(kod, a?.use { it.readBytes().toString(Charsets.UTF_8) } ?: "")
        } finally { c.disconnect() }
    }
}
