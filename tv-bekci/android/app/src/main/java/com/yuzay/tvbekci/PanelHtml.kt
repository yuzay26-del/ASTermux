package com.yuzay.tvbekci

import java.time.LocalDateTime

object PanelHtml {
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    private const val CSS = """
:root{color-scheme:dark;--bg:#0f1115;--kart:#191c23;--cizgi:#2a2f3a;--yazi:#e8eaf0;--soluk:#8b93a5;--ana:#5b8cff;--iyi:#2fbf71;--kotu:#ef4f4f;--uyari:#f0a830}
*{box-sizing:border-box}body{margin:0;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:var(--bg);color:var(--yazi);font-size:16px}
main{max-width:520px;margin:auto;padding:16px 14px calc(120px + env(safe-area-inset-bottom))}
h1{font-size:1.25rem;margin:4px 0 14px;display:flex;justify-content:space-between;align-items:center}
h2{font-size:.8rem;text-transform:uppercase;letter-spacing:.08em;color:var(--soluk);margin:22px 0 8px}
.kart{background:var(--kart);border:1px solid var(--cizgi);border-radius:14px;padding:14px}
.durum{display:flex;gap:12px;align-items:center}.nokta{width:14px;height:14px;border-radius:50%;flex:none}
.durum>div:last-child,.anahtar>div{min-width:0;overflow-wrap:anywhere}
.buyuk{font-size:1.15rem;font-weight:600}.soluk{color:var(--soluk);font-size:.88rem}
.btnler{display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:12px}
button,.btn{font:inherit;border:0;border-radius:12px;padding:13px 10px;font-weight:600;cursor:pointer;color:#fff;background:var(--cizgi);text-align:center;text-decoration:none}
.ana{background:var(--ana)}.kotu{background:var(--kotu)}.ince{background:transparent;border:1px solid var(--cizgi);color:var(--yazi);padding:8px 10px;font-weight:500;font-size:.85rem}
.anahtar{display:flex;justify-content:space-between;align-items:center;gap:10px;padding:12px 0;border-bottom:1px solid var(--cizgi)}.anahtar:last-child{border:0}
.sw{position:relative;width:50px;height:30px;flex:none}.sw input{opacity:0;width:0;height:0}
.sw span{position:absolute;inset:0;background:var(--cizgi);border-radius:30px;transition:.2s}
.sw span:before{content:"";position:absolute;width:24px;height:24px;left:3px;top:3px;background:#fff;border-radius:50%;transition:.2s}
.sw input:checked+span{background:var(--iyi)}.sw input:checked+span:before{transform:translateX(20px)}
.gun{display:grid;grid-template-columns:38px minmax(0,1fr) minmax(0,1fr) 40px;gap:6px;align-items:center;padding:7px 0}
.gun.bugun{background:#1f2a44;margin:0 -8px;padding:7px 8px;border-radius:10px}
.gun b{font-size:.9rem}.hs b{color:var(--uyari)}
input[type=time],input[type=password],textarea,select{width:100%;font:inherit;background:#0f1115;color:var(--yazi);border:1px solid var(--cizgi);border-radius:10px;padding:9px}
input[type=time]{padding:8px 6px}.sil{background:none;color:var(--soluk);padding:0;height:44px;font-size:1.1rem}
.kopya{display:flex;gap:8px;margin-top:10px;flex-wrap:wrap}
textarea{min-height:90px;resize:vertical}
.alt{position:fixed;left:0;right:0;bottom:0;background:var(--bg);border-top:1px solid var(--cizgi);padding:10px 14px calc(12px + env(safe-area-inset-bottom))}
.alt button{width:100%;max-width:520px;display:block;margin:auto;padding:16px;font-size:1.05rem}
.mesaj{border-radius:12px;padding:12px;margin-bottom:12px;font-weight:500;overflow-wrap:anywhere}.ok{background:#173d2a}.hata{background:#4a1d1d}
.log{font-family:ui-monospace,monospace;font-size:.78rem;color:var(--soluk);white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.5}
label.blok{display:block;margin:10px 0 4px;font-size:.9rem}
.giris{max-width:340px;margin:18vh auto;text-align:center}.giris input{text-align:center;font-size:1.6rem;letter-spacing:.4em;margin:14px 0;width:100%;background:#0f1115;color:var(--yazi);border:1px solid var(--cizgi);border-radius:10px;padding:9px}
@media(max-width:350px){input[type=time]::-webkit-calendar-picker-indicator{display:none}}
"""

    private fun iskelet(govde: String) =
        """<!doctype html><html lang="tr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="theme-color" content="#0f1115"><title>TV Bekçi</title><style>$CSS</style></head><body><main>$govde</main></body></html>"""

    fun mesajSayfasi(baslik: String, metin: String) =
        iskelet("""<div class="giris"><div style="font-size:3rem">📺</div><h1 style="justify-content:center">$baslik</h1><p class="soluk">$metin</p></div>""")

    fun giris(hata: String = "", uzak: Boolean = false): String {
        val h = if (hata.isNotEmpty()) """<div class="mesaj hata">${esc(hata)}</div>""" else ""
        return iskelet("""<div class="giris"><div style="font-size:3rem">📺</div><h1 style="justify-content:center">TV Bekçi</h1>
$h<form method="post" action="/giris"><input type="password" name="pin" ${if (uzak) "style='letter-spacing:normal;font-size:1.1rem' placeholder='Panel parolası'" else "inputmode='numeric' placeholder='PIN'"} autocomplete="current-password" autofocus required><button class="ana" style="width:100%">Giriş</button></form>
<p class="soluk">${if (uzak) "Parola TV'de: TV Bekçi → Ayarlar → VPN ve uzak erişim." else "PIN'i TV'deki TV Bekçi uygulamasından değiştirebilirsin."}</p></div>""")
    }

    fun ana(a: Ayar, tvAcik: Boolean, kayitlar: List<String>, mesaj: String = "", tur: String = "ok"): String {
        val simdi = LocalDateTime.now()
        val bugun = simdi.dayOfWeek.value
        val engel = Kurallar.engelliMi(a, simdi)
        val (renk, tvMetin) = if (tvAcik) "var(--iyi)" to "TV açık" else "var(--soluk)" to "TV kapalı / uykuda"
        val kural = if (engel) "<span style='color:var(--kotu)'>Şu an kapalı olmalı</span>" else "<span style='color:var(--iyi)'>Şu an serbest</span>"
        val satirlar = (1..7).joinToString("") { i ->
            val g = a.gunler[i - 1]
            val sinif = "gun" + (if (i == bugun) " bugun" else "") + (if (i >= 6) " hs" else "")
            """<div class="$sinif"><b>${Kurallar.KISA[i - 1]}</b><input type="time" name="ac$i" value="${esc(g.ac)}" aria-label="${Kurallar.GUNLER[i - 1]} açılış"><input type="time" name="kapat$i" value="${esc(g.kapat)}" aria-label="${Kurallar.GUNLER[i - 1]} kapanış"><button type="button" class="sil" onclick="sil($i)" title="Sınırı kaldır">✕</button></div>"""
        }
        val m = if (mesaj.isNotEmpty()) """<div class="mesaj $tur">$mesaj</div>""" else ""
        val ekBtn = if (Kurallar.ekSure(a, simdi) != null)
            """<button class="ince" formaction="/ek-iptal" formnovalidate style="grid-column:1/-1">Ek süreyi iptal et</button>""" else ""
        val secenekler = Kurallar.ARALIKLAR.joinToString("") { (sn, ad) ->
            """<option value="$sn" ${if (a.aralik == sn) "selected" else ""}>$ad</option>"""
        }
        val log = kayitlar.joinToString("\n") { esc(it) }.ifEmpty { "Henüz kayıt yok." }
        return iskelet("""
<h1><span>📺 TV Bekçi</span><span style="display:flex;gap:8px"><a class="btn ince" href="/vpn">VPN</a><a class="btn ince" href="/cikis">Çıkış</a></span></h1>$m
<form method="post" action="/hizli"><div class="kart">
 <div class="durum"><div class="nokta" style="background:$renk"></div>
  <div><div class="buyuk">$tvMetin</div><div class="soluk">$kural · ${esc(Kurallar.sonrakiDegisim(a, simdi))}</div></div></div>
 <div class="btnler">
  <button class="kotu" name="islem" value="kapat" onclick="return confirm('TV şimdi kapatılsın mı?')">⏻ Şimdi kapat</button>
  <button class="ana" name="islem" value="ek30">＋30 dk izin</button>$ekBtn
 </div></div></form>

<form method="post" action="/kaydet" id="f">
<h2>Kurallar</h2><div class="kart">
 <div class="anahtar"><div><div>Saat sınırı</div><div class="soluk">Aşağıdaki saatler dışında TV kapanır</div></div>
  <label class="sw"><input type="checkbox" name="saat_aktif" ${if (a.saatAktif) "checked" else ""}><span></span></label></div>
 <div class="anahtar"><div><div>İçerik filtresi</div><div class="soluk">YouTube, Netflix vb.'de yasaklı başlık oynarsa kapanır</div></div>
  <label class="sw"><input type="checkbox" name="filtre_aktif" ${if (a.filtreAktif) "checked" else ""}><span></span></label></div>
</div>

<h2>Haftalık saatler</h2><div class="kart">
 <div class="gun soluk" style="padding-top:0"><span></span><span>Açılabilir</span><span>Kapanır</span><span></span></div>
 $satirlar
 <div class="kopya">
  <button type="button" class="ince" onclick="kopyala(1,[2,3,4,5])">Pzt → hafta içi</button>
  <button type="button" class="ince" onclick="kopyala(6,[7])">Cmt → Paz</button>
  <button type="button" class="ince" onclick="kopyala(1,[2,3,4,5,6,7])">Pzt → hepsi</button>
 </div>
 <p class="soluk" style="margin-bottom:0">Boş = o gün sınır yok. Gece yarısından sonrası ertesi günün “Açılabilir” saatine göre kapalı kalır.</p>
</div>

<h2>Yasaklı içerik</h2><div class="kart">
 <label class="blok" style="margin-top:0">Her satıra bir kelime (büyük/küçük harf ve Türkçe karakter fark etmez)</label>
 <textarea name="anahtarlar">${esc(a.anahtarlar.joinToString("\n"))}</textarea>
 <label class="blok">Kontrol sıklığı</label>
 <select name="aralik">$secenekler</select>
</div>

<h2>Güvenlik</h2><div class="kart">
 <label class="blok" style="margin-top:0">Yeni PIN <span class="soluk">(değiştirmeyeceksen boş bırak)</span></label>
 <input type="password" name="yeni_pin" inputmode="numeric" minlength="4" autocomplete="new-password">
</div>

<h2>Son olaylar</h2><div class="kart log">$log</div>
<p class="soluk" style="text-align:center">TV Bekçi ${BuildConfigSurum.AD}</p>
<div class="alt"><button class="ana">Kaydet</button></div>
</form>
<script>
function q(n){return document.querySelector('[name='+n+']')}
function sil(i){q('ac'+i).value='';q('kapat'+i).value='';degisti=true}
function kopyala(k,h){const a=q('ac'+k).value,b=q('kapat'+k).value;h.forEach(i=>{q('ac'+i).value=a;q('kapat'+i).value=b});degisti=true}
let degisti=false;const f=document.getElementById('f');f.addEventListener('input',()=>degisti=true);f.addEventListener('submit',()=>degisti=false);
window.addEventListener('beforeunload',e=>{if(degisti){e.preventDefault();e.returnValue=''}});
</script>""")
    }
}

object BuildConfigSurum { const val AD = "1.1.0" }
