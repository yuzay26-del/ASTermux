package com.yuzay.tvbekci

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDateTime

/** TV açılış ekranı: durum, izinler, panel adresi. Ayarlar PIN ile. */
class MainActivity : Activity() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var kok: LinearLayout
    /** PIN belirlenene kadar ekran yeniden çizilmez: yoksa girdiler 10 sn'de bir sıfırlanır, odak ilk kutuya kaçar */
    private var kurulumda = false
    private val yenile = object : Runnable {
        override fun run() {
            if (kurulumda) return
            ciz()
            if (!kurulumda) h.postDelayed(this, 10_000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        kok = dikey().apply { setPadding(kenar, dp(32), kenar, dp(32)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Renk.BG); isFillViewport = true; addView(kok) })
    }

    override fun onResume() {
        super.onResume(); Ekranlar.onde++
        h.removeCallbacks(yenile); h.post(yenile)
    }
    override fun onPause() { super.onPause(); Ekranlar.onde--; h.removeCallbacks(yenile) }

    private fun erisilebilirlikAcik(): Boolean {
        val acik = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val ad = ComponentName(this, BekciServisi::class.java)
        return acik.split(':').any { ComponentName.unflattenFromString(it) == ad }
    }

    private fun bildirimIzni(): Boolean {
        val acik = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        return acik.split(':').any { ComponentName.unflattenFromString(it)?.packageName == packageName }
    }

    private fun ayarAc(eylem: String, yedek: String = Settings.ACTION_SETTINGS) {
        try { startActivity(Intent(eylem)) } catch (e: Exception) {
            try { startActivity(Intent(yedek)) } catch (_: Exception) { Toast.makeText(this, "Ayarlar açılamadı", Toast.LENGTH_LONG).show() }
        }
    }

    private fun satir(nokta: Int, baslik: String, alt: String) = yatay().apply {
        ekle(TextView(context).apply { text = "●"; setTextColor(nokta); textSize = 22f })
        ekle(dikey().apply {
            ekle(yazi(baslik, 18f, kalin = true)); ekle(yazi(alt, 14f, Renk.SOLUK))
        }, agirlik = 1f)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun ciz() {
        val a = Depo.oku(this)
        // İlk kurulum: PIN belirle (ekranı silmeden önce: kurulum ekranı korunur)
        if (a.pin.isEmpty()) return ilkKurulum()

        val odakId = currentFocus?.id
        val kaydirma = (kok.parent as? ScrollView)?.scrollY ?: 0
        kok.removeAllViews()

        val servis = BekciServisi.calisan
        val erisim = erisilebilirlikAcik()
        val medya = bildirimIzni()
        val simdi = LocalDateTime.now()

        kok.ekle(yatay().apply {
            ekle(yazi("📺  TV Bekçi", 30f, kalin = true), agirlik = 1f)
            if (!dar) ekle(yazi("Kumandayla gez · OK ile seç", 14f, Renk.SOLUK))
        })

        val durum = kart(
            satir(if (servis != null) Renk.IYI else Renk.KOTU, if (servis != null) "Bekçi çalışıyor" else "Bekçi kapalı",
                if (erisim) "Erişilebilirlik izni açık" else "Erişilebilirlik izni gerekli — aşağıdan aç"),
            satir(if (medya) Renk.IYI else Renk.UYARI, if (medya) "İçerik filtresi hazır" else "İçerik filtresi için izin gerekli",
                if (medya) "Oynayan videoların başlığı okunabiliyor" else "Bildirim erişimi açılmalı"),
            satir(if (Kurallar.engelliMi(a, simdi)) Renk.KOTU else Renk.IYI,
                if (!a.saatAktif) "Saat sınırı kapalı" else if (Kurallar.engelliMi(a, simdi)) "Şu an TV kapalı olmalı" else "Şu an serbest",
                Kurallar.sonrakiDegisim(a, simdi)),
            satir(Renk.ANA, "Telefondan yönet", "Aynı Wi-Fi'de tarayıcıya yaz:  ${PanelSunucu.adres()}"),
        )
        kok.ekle(durum, ust = 20)

        val butonlar = grup()
        if (!erisim) butonlar.ekle(dugme("Erişilebilirliği aç", Renk.KOTU) {
            izinYardim("Erişilebilirlik", "Açılan listede “TV Bekçi”yi bul ve AÇ.\n\nGri ise: Ayarlar → Uygulamalar → TV Bekçi bölümünden kısıtlanmış ayarlara izin ver, sonra tekrar dene.") {
                ayarAc(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            }
        }.apply { id = R.id.btn_erisim }, agirlik = 1f)
        if (!medya) butonlar.ekle(dugme("Bildirim erişimini aç", Renk.UYARI) {
            izinYardim("Bildirim erişimi", "Açılan listede “TV Bekçi”ye izin ver. Bildirimlerin okunmaz; sadece oynayan videonun adı görülür.") {
                ayarAc("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
            }
        }.apply { id = R.id.btn_bildirim }, agirlik = 1f)
        butonlar.ekle(dugme("⚙  Ayarlar", Renk.ANA) { pinSor("Ayarlar için PIN") { startActivity(Intent(this, AyarActivity::class.java)) } }
            .apply { id = R.id.btn_ayarlar }, agirlik = 1f)
        kok.ekle(butonlar, ust = 20)

        val kayitlar = Depo.sonKayitlar(this, 6)
        kok.ekle(yazi("SON OLAYLAR", 13f, Renk.SOLUK, true), ust = 24)
        kok.ekle(kart(yazi(kayitlar.joinToString("\n").ifEmpty { "Henüz kayıt yok." }, 14f, Renk.SOLUK).apply {
            typeface = android.graphics.Typeface.MONOSPACE; setLineSpacing(0f, 1.3f)
        }), ust = 8)

        (odakId?.let { kok.findViewById<android.view.View>(it) } ?: kok.findViewById<android.view.View>(R.id.btn_ayarlar))?.requestFocus()
        (kok.parent as? ScrollView)?.post { (kok.parent as? ScrollView)?.scrollTo(0, kaydirma) }
    }

    private fun izinYardim(baslik: String, metin: String, git: () -> Unit) {
        Pencere.ac(AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(baslik).setMessage(metin)
            .setPositiveButton("Ayarlara git") { _, _ -> git() }.setNegativeButton("Vazgeç", null).create())
    }

    private fun ilkKurulum() {
        // Ekran zaten kuruluysa (ör. ayarlardan dönüş) yeniden kurma: yazılan PIN kaybolmasın
        if (kurulumda && kok.childCount > 0) return
        kurulumda = true
        kok.removeAllViews()
        kok.gravity = Gravity.CENTER_HORIZONTAL
        kok.ekle(yazi("📺  TV Bekçi'ye hoş geldin", 30f, kalin = true).apply { gravity = Gravity.CENTER })
        kok.ekle(yazi("Önce ayarları korumak için bir PIN belirle (4–8 rakam).\nBu PIN'i çocuklara söyleme; telefon panelinde de bunu kullanacaksın.",
            17f, Renk.SOLUK).apply { gravity = Gravity.CENTER }, ust = 12)
        val b = dugme("PIN belirle", Renk.ANA) {
            pinBelirle {
                kurulumda = false
                kok.gravity = Gravity.NO_GRAVITY
                h.removeCallbacks(yenile); yenile.run()
                Toast.makeText(this, "PIN kaydedildi. Şimdi Ayarlar'dan saatleri kontrol et.", Toast.LENGTH_LONG).show()
            }
        }
        kok.ekle(b, ust = 24, genislik = if (dar) -1 else dp(360))   // -1: ekran genişliği
        b.requestFocus()
    }
}
