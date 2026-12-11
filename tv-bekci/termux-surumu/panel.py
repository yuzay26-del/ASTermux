#!/data/data/com.termux/files/usr/bin/python
"""TV Bekçi — ayar paneli ve bekçinin yardımcı komutları.

  python panel.py              paneli başlatır  (http://<stick-ip>:8090)
  python panel.py --durum      bekçi için:  engel=0/1 aralik=SN filtre=0/1
  python panel.py --eslesme    stdin'deki "durum|başlık" satırlarında yasaklı içerik arar
  python panel.py --pin-sifirla  yeni rastgele PIN üretir ve yazdırır

Ayarlar ~/.config/tv-bekci/ayar.json dosyasında kalıcı tutulur (atomik yazım).
"""
import datetime as dt
import html
import json
import os
import secrets
import subprocess
import sys
import tempfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs

SURUM = "1.0.0"
AYAR_DIZIN = os.path.expanduser("~/.config/tv-bekci")
AYAR = os.path.join(AYAR_DIZIN, "ayar.json")
LOG = os.path.expanduser("~/tv-bekci/bekci.log")
PORT = int(os.environ.get("PANEL_PORT", "8090"))
CIHAZ = os.environ.get("CIHAZ", "127.0.0.1:5555")
GUNLER = ["Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar"]
KISA = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"]

VARSAYILAN = {
    "pin": "",
    "saat_aktif": True,
    "filtre_aktif": True,
    "aralik": 300,
    "ek_sure_bitis": "",
    "anahtarlar": ["Miraculous", "Ladybug", "Uğur Böceği", "Cat Noir", "Chat Noir", "Kara Kedi"],
    "gunler": {str(i): {"ac": "", "kapat": ""} for i in range(1, 8)},
}

# ---------------------------------------------------------------- ayarlar

def oku():
    try:
        with open(AYAR, encoding="utf-8") as f:
            a = json.load(f)
    except Exception:
        a = {}
    s = json.loads(json.dumps(VARSAYILAN))
    s.update({k: v for k, v in a.items() if k != "gunler" and k in VARSAYILAN})
    for g, v in (a.get("gunler") or {}).items():
        if g in s["gunler"] and isinstance(v, dict):
            s["gunler"][g].update({k: v.get(k, "") for k in ("ac", "kapat")})
    return s


def yaz(a):
    os.makedirs(AYAR_DIZIN, exist_ok=True)
    fd, tmp = tempfile.mkstemp(dir=AYAR_DIZIN, suffix=".tmp")
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        json.dump(a, f, ensure_ascii=False, indent=2)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, AYAR)


def saat_gecerli(s):
    if s == "":
        return True
    try:
        dt.datetime.strptime(s, "%H:%M")
        return True
    except ValueError:
        return False


def ek_sure(a, simdi):
    try:
        b = dt.datetime.fromisoformat(a.get("ek_sure_bitis") or "")
        return b if b > simdi else None
    except ValueError:
        return None


def engelli_mi(a, simdi=None):
    """Şu an TV kapalı olmalı mı?"""
    simdi = simdi or dt.datetime.now()
    if not a.get("saat_aktif") or ek_sure(a, simdi):
        return False
    g = a["gunler"][str(simdi.isoweekday())]
    t = simdi.strftime("%H:%M")
    return bool((g["ac"] and t < g["ac"]) or (g["kapat"] and t >= g["kapat"]))


def sonraki_degisim(a, simdi=None):
    """(metin) — bir sonraki açılış/kapanış ne zaman."""
    simdi = simdi or dt.datetime.now()
    if not a.get("saat_aktif"):
        return "Saat sınırı kapalı"
    e = ek_sure(a, simdi)
    if e:
        return f"Ek süre: {e:%H:%M} saatine kadar"
    simdiki = engelli_mi(a, simdi)
    for dk in range(1, 8 * 24 * 60, 1):
        t = simdi + dt.timedelta(minutes=dk)
        if engelli_mi(a, t.replace(second=0)) != simdiki:
            gun = "bugün" if t.date() == simdi.date() else (
                "yarın" if t.date() == simdi.date() + dt.timedelta(days=1) else GUNLER[t.isoweekday() - 1])
            return f"{'Açılabilir' if simdiki else 'Kapanacak'}: {gun} {t:%H:%M}"
    return "Bütün hafta sınırsız" if not simdiki else "Bütün hafta kapalı"


# ---------------------------------------------------------------- içerik eşleşme

_TR = str.maketrans("ğüşıöçâîû", "gusiocaiu")


def katla(s):
    s = s.replace("İ", "i").replace("I", "ı").lower()
    return " ".join(s.translate(_TR).split())


def eslesme(satirlar, anahtarlar):
    """'3|Başlık' biçimli satırlardan oynayan + yasaklı olanı döndürür."""
    ks = [katla(k) for k in anahtarlar if k.strip()]
    for satir in satirlar:
        durum, _, baslik = satir.rstrip("\n").partition("|")
        if durum.strip() == "3" and any(k in katla(baslik) for k in ks):
            return baslik
    return None


# ---------------------------------------------------------------- TV (adb)

def adb(*arg, zaman=5):
    try:
        r = subprocess.run(["adb", "-s", CIHAZ, "shell", *arg], capture_output=True, text=True, timeout=zaman)
        return r.stdout
    except Exception:
        return None


def tv_durum():
    out = adb("dumpsys", "power", zaman=4)
    if out is None or out == "":
        subprocess.run(["adb", "connect", CIHAZ], capture_output=True, timeout=5)
        out = adb("dumpsys", "power", zaman=4)
    if not out:
        return None
    return "mWakefulness=Awake" in out or "Display Power: state=ON" in out


def tv_kapat(sebep):
    adb("input", "keyevent", "KEYCODE_MEDIA_PAUSE")
    adb("am", "force-stop", "com.google.android.youtube.tv")
    adb("am", "force-stop", "com.google.android.youtube")
    adb("input", "keyevent", "KEYCODE_SLEEP")
    log(f"{sebep} -> TV uyutuldu")


def log(m):
    try:
        os.makedirs(os.path.dirname(LOG), exist_ok=True)
        with open(LOG, "a", encoding="utf-8") as f:
            f.write(f"{dt.datetime.now():%Y-%m-%d %H:%M:%S} {m}\n")
    except Exception:
        pass


def son_kayitlar(n=8):
    try:
        with open(LOG, encoding="utf-8") as f:
            return [x.rstrip() for x in f.readlines()[-n:]][::-1]
    except Exception:
        return []


# ---------------------------------------------------------------- arayüz

CSS = """
:root{--bg:#0f1115;--kart:#191c23;--cizgi:#2a2f3a;--yazi:#e8eaf0;--soluk:#8b93a5;--ana:#5b8cff;--iyi:#2fbf71;--kotu:#ef4f4f;--uyari:#f0a830}
*{box-sizing:border-box}body{margin:0;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:var(--bg);color:var(--yazi);font-size:16px}
main{max-width:520px;margin:auto;padding:16px 14px 110px}
h1{font-size:1.25rem;margin:4px 0 14px;display:flex;justify-content:space-between;align-items:center}
h2{font-size:.8rem;text-transform:uppercase;letter-spacing:.08em;color:var(--soluk);margin:22px 0 8px}
.kart{background:var(--kart);border:1px solid var(--cizgi);border-radius:14px;padding:14px}
.durum{display:flex;gap:12px;align-items:center}.nokta{width:14px;height:14px;border-radius:50%;flex:none}
.buyuk{font-size:1.15rem;font-weight:600}.soluk{color:var(--soluk);font-size:.88rem}
.btnler{display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:12px}
button,.btn{font:inherit;border:0;border-radius:12px;padding:13px 10px;font-weight:600;cursor:pointer;color:#fff;background:var(--cizgi);text-align:center;text-decoration:none}
.ana{background:var(--ana)}.kotu{background:var(--kotu)}.ince{background:transparent;border:1px solid var(--cizgi);color:var(--yazi);padding:8px 10px;font-weight:500;font-size:.85rem}
.anahtar{display:flex;justify-content:space-between;align-items:center;padding:12px 0;border-bottom:1px solid var(--cizgi)}.anahtar:last-child{border:0}
.sw{position:relative;width:50px;height:30px;flex:none}.sw input{opacity:0;width:0;height:0}
.sw span{position:absolute;inset:0;background:var(--cizgi);border-radius:30px;transition:.2s}
.sw span:before{content:"";position:absolute;width:24px;height:24px;left:3px;top:3px;background:#fff;border-radius:50%;transition:.2s}
.sw input:checked+span{background:var(--iyi)}.sw input:checked+span:before{transform:translateX(20px)}
.gun{display:grid;grid-template-columns:44px minmax(0,1fr) minmax(0,1fr) 30px;gap:8px;align-items:center;padding:7px 0}
.gun.bugun{background:#1f2a44;margin:0 -8px;padding:7px 8px;border-radius:10px}
.gun b{font-size:.9rem}.hs b{color:var(--uyari)}
input[type=time],input[type=number],input[type=password],textarea{width:100%;font:inherit;background:#0f1115;color:var(--yazi);border:1px solid var(--cizgi);border-radius:10px;padding:9px}
input[type=time]{padding:8px 6px}.sil{background:none;color:var(--soluk);padding:4px;font-size:1.1rem}
.kopya{display:flex;gap:8px;margin-top:10px;flex-wrap:wrap}
textarea{min-height:90px;resize:vertical}
.alt{position:fixed;left:0;right:0;bottom:0;background:linear-gradient(transparent,var(--bg) 35%);padding:26px 14px 14px}
.alt button{width:100%;max-width:520px;display:block;margin:auto;padding:16px;font-size:1.05rem}
.mesaj{border-radius:12px;padding:12px;margin-bottom:12px;font-weight:500}.ok{background:#173d2a}.hata{background:#4a1d1d}
.log{font-family:ui-monospace,monospace;font-size:.78rem;color:var(--soluk);white-space:pre-wrap;line-height:1.5}
label.blok{display:block;margin:10px 0 4px;font-size:.9rem}
.giris{max-width:340px;margin:18vh auto;text-align:center}.giris input{text-align:center;font-size:1.6rem;letter-spacing:.4em;margin:14px 0}
"""


def iskelet(govde, baslik="TV Bekçi"):
    return (f'<!doctype html><html lang="tr"><head><meta charset="utf-8">'
            f'<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">'
            f'<meta name="theme-color" content="#0f1115"><title>{baslik}</title><style>{CSS}</style></head>'
            f'<body><main>{govde}</main></body></html>')


def giris_sayfasi(hata=""):
    h = f'<div class="mesaj hata">{hata}</div>' if hata else ""
    return iskelet(f'''<div class="giris"><div style="font-size:3rem">📺</div><h1 style="justify-content:center">TV Bekçi</h1>
{h}<form method="post" action="/giris"><input type="password" name="pin" inputmode="numeric" autocomplete="current-password"
placeholder="PIN" autofocus required><button class="ana" style="width:100%">Giriş</button></form>
<p class="soluk">PIN'i unuttuysan Termux'ta: <code>tvbekci pin</code></p></div>''')


def ana_sayfa(a, mesaj="", tur="ok"):
    simdi = dt.datetime.now()
    bugun = simdi.isoweekday()
    tv = tv_durum()
    engel = engelli_mi(a, simdi)
    if tv is None:
        renk, tvmetin = "var(--uyari)", "TV'ye ulaşılamıyor (ADB)"
    else:
        renk, tvmetin = ("var(--iyi)", "TV açık") if tv else ("var(--soluk)", "TV kapalı / uykuda")
    kural = "<span style='color:var(--kotu)'>Şu an kapalı olmalı</span>" if engel else "<span style='color:var(--iyi)'>Şu an serbest</span>"
    satirlar = []
    for i in range(1, 8):
        g = a["gunler"][str(i)]
        sinif = "gun" + (" bugun" if i == bugun else "") + (" hs" if i >= 6 else "")
        satirlar.append(
            f'<div class="{sinif}"><b>{KISA[i-1]}</b>'
            f'<input type="time" name="ac{i}" value="{html.escape(g["ac"])}" aria-label="{GUNLER[i-1]} açılış">'
            f'<input type="time" name="kapat{i}" value="{html.escape(g["kapat"])}" aria-label="{GUNLER[i-1]} kapanış">'
            f'<button type="button" class="sil" onclick="sil({i})" title="Sınırı kaldır">✕</button></div>')
    kayit = "\n".join(html.escape(x) for x in son_kayitlar()) or "Henüz kayıt yok."
    m = f'<div class="mesaj {tur}">{mesaj}</div>' if mesaj else ""
    ek = ek_sure(a, simdi)
    ek_btn = ('<button class="ince" formaction="/ek-iptal" formnovalidate style="grid-column:1/-1">Ek süreyi iptal et</button>'
              if ek else "")
    govde = f'''
<h1><span>📺 TV Bekçi</span><a class="btn ince" href="/cikis">Çıkış</a></h1>{m}
<form method="post" action="/hizli"><div class="kart">
 <div class="durum"><div class="nokta" style="background:{renk}"></div>
  <div><div class="buyuk">{tvmetin}</div><div class="soluk">{kural} · {html.escape(sonraki_degisim(a, simdi))}</div></div></div>
 <div class="btnler">
  <button class="kotu" name="islem" value="kapat" onclick="return confirm('TV şimdi kapatılsın mı?')">⏻ Şimdi kapat</button>
  <button class="ana" name="islem" value="ek30">＋30 dk izin</button>{ek_btn}
 </div></div></form>

<form method="post" action="/kaydet" id="f">
<h2>Kurallar</h2><div class="kart">
 <div class="anahtar"><div><div>Saat sınırı</div><div class="soluk">Aşağıdaki saatler dışında TV kapanır</div></div>
  <label class="sw"><input type="checkbox" name="saat_aktif" {"checked" if a["saat_aktif"] else ""}><span></span></label></div>
 <div class="anahtar"><div><div>İçerik filtresi</div><div class="soluk">YouTube'da yasaklı başlık oynarsa kapanır</div></div>
  <label class="sw"><input type="checkbox" name="filtre_aktif" {"checked" if a["filtre_aktif"] else ""}><span></span></label></div>
</div>

<h2>Haftalık saatler</h2><div class="kart">
 <div class="gun soluk" style="padding-top:0"><span></span><span>Açılabilir</span><span>Kapanır</span><span></span></div>
 {"".join(satirlar)}
 <div class="kopya">
  <button type="button" class="ince" onclick="kopyala(1,[2,3,4,5])">Pzt → hafta içi</button>
  <button type="button" class="ince" onclick="kopyala(6,[7])">Cmt → Paz</button>
  <button type="button" class="ince" onclick="kopyala(1,[2,3,4,5,6,7])">Pzt → hepsi</button>
 </div>
 <p class="soluk" style="margin-bottom:0">Boş = o gün sınır yok. Gece yarısından sonrası ertesi günün “Açılabilir” saatine göre kapalı kalır.</p>
</div>

<h2>Yasaklı içerik</h2><div class="kart">
 <label class="blok" style="margin-top:0">Her satıra bir kelime (büyük/küçük harf ve Türkçe karakter fark etmez)</label>
 <textarea name="anahtarlar">{html.escape(chr(10).join(a["anahtarlar"]))}</textarea>
 <label class="blok">Kontrol sıklığı</label>
 <select name="aralik" style="width:100%;font:inherit;background:#0f1115;color:var(--yazi);border:1px solid var(--cizgi);border-radius:10px;padding:10px">
  {"".join(f'<option value="{s}" {"selected" if int(a["aralik"])==s else ""}>{t}</option>' for s,t in [(30,"30 saniye"),(60,"1 dakika"),(120,"2 dakika"),(300,"5 dakika"),(600,"10 dakika")])}
 </select>
</div>

<h2>Güvenlik</h2><div class="kart">
 <label class="blok" style="margin-top:0">Yeni PIN <span class="soluk">(değiştirmeyeceksen boş bırak)</span></label>
 <input type="password" name="yeni_pin" inputmode="numeric" minlength="4" autocomplete="new-password">
</div>

<h2>Son olaylar</h2><div class="kart log">{kayit}</div>
<p class="soluk" style="text-align:center">TV Bekçi {SURUM}</p>
<div class="alt"><button class="ana">Kaydet</button></div>
</form>
<script>
function sil(i){{document.querySelector('[name=ac'+i+']').value='';document.querySelector('[name=kapat'+i+']').value='';}}
function kopyala(k,h){{const a=document.querySelector('[name=ac'+k+']').value,b=document.querySelector('[name=kapat'+k+']').value;
 h.forEach(i=>{{document.querySelector('[name=ac'+i+']').value=a;document.querySelector('[name=kapat'+i+']').value=b;}});}}
let degisti=false;document.getElementById('f').addEventListener('input',()=>degisti=true);
document.getElementById('f').addEventListener('submit',()=>degisti=false);
window.addEventListener('beforeunload',e=>{{if(degisti){{e.preventDefault();e.returnValue='';}}}});
</script>'''
    return iskelet(govde)


OTURUMLAR = {}  # token -> bitiş zamanı
HATALI = {"sayi": 0, "kilit": dt.datetime.min}  # PIN deneme sınırı
OTURUM_SURE = dt.timedelta(hours=12)


class Panel(BaseHTTPRequestHandler):
    server_version = "TVBekci"

    def gonder(self, govde, kod=200, cerez=None):
        b = govde.encode("utf-8")
        self.send_response(kod)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        if cerez is not None:
            self.send_header("Set-Cookie", cerez)
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def yonlendir(self, yer="/", cerez=None):
        self.send_response(303)
        self.send_header("Location", yer)
        if cerez is not None:
            self.send_header("Set-Cookie", cerez)
        self.end_headers()

    def oturum(self):
        for p in (self.headers.get("Cookie") or "").split(";"):
            k, _, v = p.strip().partition("=")
            if k == "tvb" and OTURUMLAR.get(v, dt.datetime.min) > dt.datetime.now():
                return v
        return None

    def form(self):
        n = int(self.headers.get("Content-Length", 0) or 0)
        q = parse_qs(self.rfile.read(n).decode("utf-8"), keep_blank_values=True)
        return {k: x[0] for k, x in q.items()}

    def do_GET(self):
        if self.path == "/cikis":
            OTURUMLAR.pop(self.oturum() or "", None)
            return self.yonlendir("/", "tvb=; Max-Age=0; Path=/")
        if not self.oturum():
            return self.gonder(giris_sayfasi())
        m = {"/?k=1": ("✔ Kaydedildi.", "ok"), "/?e=1": ("＋30 dakika izin verildi.", "ok"),
             "/?x=1": ("TV kapatıldı.", "ok"), "/?i=1": ("Ek süre iptal edildi.", "ok")}.get(self.path, ("", "ok"))
        self.gonder(ana_sayfa(oku(), *m))

    def do_POST(self):
        v = self.form()
        a = oku()
        if self.path == "/giris":
            if HATALI["kilit"] > dt.datetime.now():
                return self.gonder(giris_sayfasi("Çok fazla yanlış deneme. 1 dakika bekle."), 429)
            if v.get("pin", "") and secrets.compare_digest(v["pin"], str(a["pin"])):
                t = secrets.token_urlsafe(24)
                OTURUMLAR[t] = dt.datetime.now() + OTURUM_SURE
                HATALI["sayi"] = 0
                return self.yonlendir("/", f"tvb={t}; Max-Age=43200; Path=/; HttpOnly; SameSite=Strict")
            log("Panelde yanlış PIN denemesi")
            HATALI["sayi"] += 1
            if HATALI["sayi"] >= 5:
                HATALI["sayi"] = 0
                HATALI["kilit"] = dt.datetime.now() + dt.timedelta(minutes=1)
            return self.gonder(giris_sayfasi("PIN yanlış."), 403)
        if not self.oturum():
            return self.yonlendir("/")

        if self.path in ("/hizli", "/ek-iptal"):
            islem = "iptal" if self.path == "/ek-iptal" else v.get("islem")
            simdi = dt.datetime.now()
            if islem == "kapat":
                tv_kapat("Panelden elle kapatma")
                return self.yonlendir("/?x=1")
            if islem == "ek30":
                taban = ek_sure(a, simdi) or simdi
                a["ek_sure_bitis"] = (taban + dt.timedelta(minutes=30)).isoformat(timespec="minutes")
                yaz(a)
                log(f"Panelden ek süre: {a['ek_sure_bitis'][11:]} saatine kadar")
                return self.yonlendir("/?e=1")
            if islem == "iptal":
                a["ek_sure_bitis"] = ""
                yaz(a)
                return self.yonlendir("/?i=1")
            return self.yonlendir("/")

        if self.path == "/kaydet":
            hatalar = []
            for i in range(1, 8):
                ac, kp = v.get(f"ac{i}", "").strip(), v.get(f"kapat{i}", "").strip()
                if not (saat_gecerli(ac) and saat_gecerli(kp)):
                    hatalar.append(GUNLER[i - 1])
                elif ac and kp and ac >= kp:
                    hatalar.append(f"{GUNLER[i-1]} (açılış, kapanıştan önce olmalı)")
                else:
                    a["gunler"][str(i)] = {"ac": ac, "kapat": kp}
            a["saat_aktif"] = "saat_aktif" in v
            a["filtre_aktif"] = "filtre_aktif" in v
            a["anahtarlar"] = [x.strip() for x in v.get("anahtarlar", "").splitlines() if x.strip()][:50]
            try:
                a["aralik"] = max(30, min(3600, int(v.get("aralik") or a["aralik"])))
            except ValueError:
                pass
            yp = v.get("yeni_pin", "").strip()
            if yp:
                if len(yp) >= 4:
                    a["pin"] = yp
                else:
                    hatalar.append("PIN en az 4 hane olmalı")
            yaz(a)
            if hatalar:
                return self.gonder(ana_sayfa(oku(), "Kaydedildi, ama şunlar hatalı: " + html.escape(", ".join(hatalar)), "hata"))
            return self.yonlendir("/?k=1")
        self.yonlendir("/")

    def log_message(self, *a):
        pass


def yeni_pin():
    a = oku()
    a["pin"] = f"{secrets.randbelow(10**4):04d}"
    yaz(a)
    return a["pin"]


if __name__ == "__main__":
    if "--durum" in sys.argv:
        a = oku()
        print(f"engel={int(engelli_mi(a))} aralik={int(a['aralik'])} filtre={int(bool(a['filtre_aktif']))}")
    elif "--eslesme" in sys.argv:
        b = eslesme(sys.stdin, oku()["anahtarlar"])
        if b:
            print(b)
    elif "--pin-sifirla" in sys.argv:
        print(yeni_pin())
    elif "--pin" in sys.argv:
        print(oku()["pin"])
    elif "--ozet" in sys.argv:
        a = oku()
        print(("KAPALI OLMALI" if engelli_mi(a) else "serbest") + " · " + sonraki_degisim(a))
    else:
        if not oku()["pin"]:
            yeni_pin()
        if not os.path.exists(AYAR):
            yaz(oku())
        ThreadingHTTPServer(("0.0.0.0", PORT), Panel).serve_forever()
