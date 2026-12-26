package com.yuzay.tvbekci

/** Giriş ve bilgi sayfaları. Panelin kendisi: assets/panel.html */
object PanelHtml {
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    private const val CSS = """
:root{color-scheme:dark;--bg:#0f1115;--kart:#191c23;--cizgi:#2a2f3a;--yazi:#e8eaf0;--soluk:#8b93a5;--ana:#5b8cff;--iyi:#2fbf71;--kotu:#ef4f4f;--uyari:#f0a830}
*{box-sizing:border-box}body{margin:0;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:var(--bg);color:var(--yazi);font-size:16px}
main{max-width:520px;margin:auto;padding:16px 14px}
h1{font-size:1.25rem;margin:4px 0 14px;display:flex;align-items:center}
.soluk{color:var(--soluk);font-size:.88rem}
button{font:inherit;border:0;border-radius:12px;padding:13px 10px;font-weight:600;cursor:pointer;color:#fff}
.ana{background:var(--ana)}
.mesaj{border-radius:12px;padding:12px;margin-bottom:12px;font-weight:500;overflow-wrap:anywhere}.hata{background:#4a1d1d}
.giris{max-width:340px;margin:18vh auto;text-align:center}.giris input{text-align:center;font-size:1.6rem;letter-spacing:.4em;margin:14px 0;width:100%;background:#0f1115;color:var(--yazi);border:1px solid var(--cizgi);border-radius:10px;padding:9px}
"""

    private fun iskelet(govde: String) =
        """<!doctype html><html lang="tr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="theme-color" content="#0f1115"><title>TV Bekçi</title><style>$CSS</style></head><body><main>$govde</main></body></html>"""

    fun mesajSayfasi(baslik: String, metin: String) =
        iskelet("""<div class="giris"><div style="font-size:3rem">📺</div><h1 style="justify-content:center">$baslik</h1><p class="soluk">$metin</p></div>""")

    fun giris(hata: String = "", uzak: Boolean = false): String {
        val h = if (hata.isNotEmpty()) """<div class="mesaj hata">${esc(hata)}</div>""" else ""
        return iskelet("""<div class="giris"><div style="font-size:3rem">📺</div><h1 style="justify-content:center">TV Bekçi</h1>
$h<form method="post" action="/giris"><input type="password" name="pin" ${if (uzak) "style='letter-spacing:normal;font-size:1.1rem' placeholder='Panel parolası' autocomplete='current-password'" else "inputmode='numeric' placeholder='PIN' autocomplete='one-time-code'"} autofocus required><button class="ana" style="width:100%">Giriş</button></form>
<p class="soluk">${if (uzak) "Parola TV'de: TV Bekçi → Ayarlar → VPN ve uzak erişim." else "PIN'i TV'deki TV Bekçi uygulamasından değiştirebilirsin."}</p></div>""")
    }
}

object BuildConfigSurum { const val AD = "1.1.3" }
