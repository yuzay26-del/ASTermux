package com.yuzay.tvbekci

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

class VpnTest {
    @get:Rule val gecici = TemporaryFolder()

    private val olay = mutableListOf<String>()
    private val bekci = object : Bekci {
        override fun durum() = "TV: açık"
        override fun kapat(kaynak: String) { olay += "kapat $kaynak" }
        override fun ekSure(dk: Int, kaynak: String) = "ek $dk"
        override fun ekSureIptal(kaynak: String) = "iptal"
    }
    private fun vpn(k: File = gecici.root) = Vpn(k, "/yok", bekci, { "10.0.0.2" }, "test")
    private val uuid = "11111111-2222-3333-4444-555555555555"
    private fun eski() = JSONObject().put("ws_path", "/abc123").put("panel_password", "eskiparola").put("vless_port", 10808)
        .put("users", JSONArray().put(JSONObject().put("name", "telefon").put("uuid", uuid)))
        .put("tg_allowed", JSONArray().put(42))

    @Test fun varsayilanlarKapali() {
        val d = vpn().d
        assertFalse(d.b("acik")); assertFalse(d.b("panel_public")); assertTrue(d.s("panel_password").length >= 16)
    }

    @Test fun ayarKalici() {
        vpn().d.koy("tg_notify" to false); val p = vpn().d.s("panel_password")
        assertFalse(vpn().d.b("tg_notify")); assertEquals(p, vpn().d.s("panel_password"))
    }

    @Test fun iceAktarLinkiKorur() {
        val v = vpn(); val parola = v.d.s("panel_password"); v.d.iceAktar(eski())
        assertEquals("vless://$uuid@a.workers.dev:443?encryption=none&security=tls&sni=a.workers.dev&fp=chrome&type=ws&host=a.workers.dev&path=%2Fabc123#TV-telefon",
            v.link(v.d.kullanicilar()[0], "a.workers.dev"))
        assertEquals(listOf(42L), v.d.izinliler())
        assertEquals("eski parola alınmamalı", parola, v.d.s("panel_password"))
        assertEquals("port çakışmamalı", 10809, v.d.n("vless_port"))
    }

    @Test fun bozukIceAktarHicbirSeyiDegistirmez() {
        val v = vpn(); val once = v.d.s("ws_path")
        val (kod, _) = VpnApi(v).isle("POST", "/api/ice-aktar", emptyMap(), JSONObject().put("config", eski().put("tg_token", "bozuk")))
        assertEquals(400, kod); assertEquals(once, v.d.s("ws_path")); assertTrue(v.d.izinliler().isEmpty())
    }

    @Test fun singboxAyariEskisiyleAyni() {
        val v = vpn(); v.d.iceAktar(eski()); val o = v.singboxAyar()
        val g = o.getJSONArray("inbounds").getJSONObject(0)
        assertEquals("127.0.0.1", g.getString("listen")); assertEquals("/abc123", g.getJSONObject("transport").getString("path"))
        assertEquals(uuid, g.getJSONArray("users").getJSONObject(0).getString("uuid"))
        assertEquals("hijack-dns", o.getJSONObject("route").getJSONArray("rules").getJSONObject(1).getString("action"))
    }

    @Test fun kullaniciVeKomutlar() {
        val v = vpn()
        assertTrue(v.komut("ekle", "annem").startsWith("Eklendi: annem")); assertEquals("Bu adda kullanıcı zaten var.", v.komut("ekle", "annem"))
        assertTrue(v.komut("ekle", "a b").startsWith("Geçersiz ad")); assertEquals("Silindi: annem", v.komut("sil", "annem"))
        assertEquals("ek 30", v.komut("izin")); assertEquals("ek 45", v.komut("izin", "45")); assertTrue(v.komut("izin", "999").startsWith("1 ile"))
        v.komut("tvkapat", "", "Telegram'dan"); assertEquals(listOf("kapat Telegram'dan"), olay)
        assertTrue(v.komut("rm -rf").startsWith("Bilinmeyen"))
    }

    @Test fun apiSirlariGostermez() {
        val v = vpn(); val tok = "123456:" + "A".repeat(30); v.d.koy("tg_token" to tok)
        val api = VpnApi(v)
        listOf("/api/settings", "/api/status", "/api/logs").forEach {
            val c = api.isle("GET", it, emptyMap(), JSONObject()).second.toString()
            assertFalse(it, c.contains(tok)); assertFalse(it, c.contains(v.d.s("panel_password")))
        }
        assertEquals(400, api.isle("POST", "/api/settings", emptyMap(), JSONObject().put("panel_password", "kisa")).first)
    }

    @Test fun tunelAdresiAyiklanir() {
        assertEquals("a-b-c.trycloudflare.com", Vpn.tunelAdresi("INF |  https://a-b-c.trycloudflare.com   |"))
        assertNull(Vpn.tunelAdresi("https://api.trycloudflare.com/tunnel"))
    }

    @Test fun surecCokunceYenidenBaslarVeDurur() {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val satir = CopyOnWriteArrayList<String>(); val kayit = CopyOnWriteArrayList<String>()
        val s = Surec("deneme", gecici.root, { kayit += it }, { Komut(listOf(java, "-version")) }, { satir += it }, listOf(0L))
        s.baslat()
        val son = System.currentTimeMillis() + 20_000
        while (s.yenidenSayisi < 2 && System.currentTimeMillis() < son) Thread.sleep(50)
        s.durdur(); assertTrue(s.yenidenSayisi >= 2); assertTrue(satir.isNotEmpty())
        Thread.sleep(500); val n = kayit.count { it == "deneme başladı" }; Thread.sleep(1500)
        assertEquals("durdurulan süreç yeniden başlamamalı", n, kayit.count { it == "deneme başladı" }); assertFalse(s.calisiyor)
    }
}
