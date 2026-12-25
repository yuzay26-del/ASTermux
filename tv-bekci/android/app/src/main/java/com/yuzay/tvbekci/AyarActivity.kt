package com.yuzay.tvbekci

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import java.time.LocalDateTime

/** TV'de kumandayla saat/filtre ayarı. Değişiklikler "Kaydet" ile kalıcı yazılır. */
class AyarActivity : Activity() {

    private lateinit var a: Ayar
    private val acB = arrayOfNulls<Button>(7)
    private val kapatB = arrayOfNulls<Button>(7)
    private var degisti = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        a = Depo.oku(this)
        val kok = dikey().apply { setPadding(kenar, dp(28), kenar, dp(40)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Renk.BG); addView(kok) })

        kok.ekle(yatay().apply {
            ekle(yazi("⚙  Ayarlar", 28f, kalin = true), agirlik = 1f)
            ekle(dugme("💾  Kaydet", Renk.IYI) { kaydet() })
        })

        // Hızlı işlemler
        kok.ekle(grup().apply {
            ekle(dugme("⏻  TV'yi şimdi kapat", Renk.KOTU) {
                val s = BekciServisi.calisan
                if (s == null) Toast.makeText(context, "Bekçi kapalı — erişilebilirlik iznini aç", Toast.LENGTH_LONG).show()
                else s.kapatSebep("TV'den elle kapatma")
            }, agirlik = 1f)
            ekle(dugme("＋30 dk izin", Renk.ANA) {
                val simdi = LocalDateTime.now()
                val taban = Kurallar.ekSure(a, simdi) ?: simdi
                a.ekSureBitis = taban.plusMinutes(30).withSecond(0).withNano(0).toString()
                Depo.yaz(this@AyarActivity, kopyaKaydet())
                Depo.log(this@AyarActivity, "TV'den ek süre: ${a.ekSureBitis.substring(11, 16)} saatine kadar")
                Toast.makeText(context, "Ek süre: ${a.ekSureBitis.substring(11, 16)} saatine kadar", Toast.LENGTH_LONG).show()
            }, agirlik = 1f)
            ekle(dugme("Ek süreyi iptal et") {
                if (Kurallar.ekSure(a, LocalDateTime.now()) == null) { Toast.makeText(context, "Aktif ek süre yok", Toast.LENGTH_SHORT).show(); return@dugme }
                a.ekSureBitis = ""
                Depo.yaz(this@AyarActivity, kopyaKaydet())
                Depo.log(this@AyarActivity, "TV'den ek süre iptal edildi")
                Toast.makeText(context, "Ek süre iptal edildi", Toast.LENGTH_SHORT).show()
            }, agirlik = 1f)
        }, ust = 16)

        // Anahtarlar
        kok.ekle(yazi("KURALLAR", 13f, Renk.SOLUK, true), ust = 24)
        kok.ekle(kart(
            anahtar("Saat sınırı", "Aşağıdaki saatler dışında TV kapanır", a.saatAktif) { a.saatAktif = it },
            anahtar("İçerik filtresi", "Yasaklı başlık oynarsa TV kapanır", a.filtreAktif) { a.filtreAktif = it },
        ), ust = 8)

        // Haftalık saatler
        kok.ekle(yazi("HAFTALIK SAATLER  ·  ${if (dar) "saate dokun" else "OK ile saati seç"}", 13f, Renk.SOLUK, true), ust = 24)
        val bugun = LocalDateTime.now().dayOfWeek.value - 1
        val gunKart = kart()
        for (i in 0 until 7) {
            val r = (if (dar) dikey() else yatay()).apply {
                setPadding(dp(8), dp(4), dp(8), dp(4))
                if (i == bugun) background = zemin(android.graphics.Color.parseColor("#1f2a44"), 10)
                ekle(yazi(Kurallar.GUNLER[i], 18f, if (i >= 5) Renk.UYARI else Renk.YAZI, true).apply { minWidth = dp(130) })
                // Telefonda gün adı üstte, iki saat düğmesi altında yan yana
                val saatler = if (dar) yatay().also { ekle(it, ust = 4) } else this
                acB[i] = dugme("", Renk.BG) { saatSec(i, true) }.also { saatler.ekle(it, agirlik = 1f) }
                kapatB[i] = dugme("", Renk.BG) { saatSec(i, false) }.also { saatler.ekle(it, agirlik = 1f) }
                if (dar) listOf(acB[i], kapatB[i]).forEach { it?.setPadding(dp(6), dp(12), dp(6), dp(12)) }
            }
            gunKart.ekle(r, ust = if (i == 0) 0 else 6)
        }
        gunKart.ekle(grup().apply {
            ekle(dugme("Pazartesi → hafta içi") { kopyala(0, 1..4) }, agirlik = 1f)
            ekle(dugme("Cumartesi → Pazar") { kopyala(5, 6..6) }, agirlik = 1f)
            ekle(dugme("Pazartesi → hepsi") { kopyala(0, 1..6) }, agirlik = 1f)
        }, ust = 14)
        gunKart.ekle(yazi("Boş = o gün sınır yok. Gece yarısından sonrası ertesi günün açılış saatine göre kapalı kalır.", 14f, Renk.SOLUK), ust = 10)
        kok.ekle(gunKart, ust = 8)
        saatleriGoster()

        // Yasaklı kelimeler + sıklık
        kok.ekle(yazi("YASAKLI İÇERİK", 13f, Renk.SOLUK, true), ust = 24)
        val kelimeler = EditText(this).apply {
            setText(a.anahtarlar.joinToString("\n")); setTextColor(Renk.YAZI); textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3; gravity = Gravity.TOP; background = odakZemin(Renk.BG, 1)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val aralikB = dugme("Kontrol sıklığı: ${aralikAd()}") {}
        aralikB.setOnClickListener {
            val adlar = Kurallar.ARALIKLAR.map { it.second }.toTypedArray()
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("Kontrol sıklığı")
                .setSingleChoiceItems(adlar, Kurallar.ARALIKLAR.indexOfFirst { it.first == a.aralik }) { d, w ->
                    a.aralik = Kurallar.ARALIKLAR[w].first; aralikB.text = "Kontrol sıklığı: ${aralikAd()}"; degisti = true; d.dismiss()
                }.show()
        }
        kok.ekle(kart(yazi("Her satıra bir kelime. Büyük/küçük harf ve Türkçe karakter fark etmez.", 14f, Renk.SOLUK),
            kelimeler.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } },
            aralikB.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }), ust = 8)
        kelimeler.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                a.anahtarlar = kelimeler.text.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(50).toMutableList(); degisti = true
            }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })

        // VPN
        kok.ekle(yazi("VPN VE UZAK ERİŞİM", 13f, Renk.SOLUK, true), ust = 24)
        kok.ekle(kart(dugme("VPN, uzak panel ve parola") { vpnPenceresi() }), ust = 8)

        // Güvenlik
        kok.ekle(yazi("GÜVENLİK", 13f, Renk.SOLUK, true), ust = 24)
        kok.ekle(kart(dugme("PIN'i değiştir") { pinDegistir() }), ust = 8)

        kok.ekle(dugme("💾  Kaydet ve çık", Renk.IYI) { kaydet() }, ust = 28)
    }

    override fun onResume() { super.onResume(); Ekranlar.onde++ }
    override fun onPause() { super.onPause(); Ekranlar.onde-- }

    private fun aralikAd() = Kurallar.ARALIKLAR.firstOrNull { it.first == a.aralik }?.second ?: "${a.aralik} sn"

    /** Ek süre gibi anlık işlemlerde, ekrandaki kaydedilmemiş değişiklikleri ezmemek için diskteki ayarın üstüne sadece ek süreyi yaz */
    private fun kopyaKaydet(): Ayar = Depo.oku(this).also { it.ekSureBitis = a.ekSureBitis }

    private fun anahtar(baslik: String, alt: String, deger: Boolean, degis: (Boolean) -> Unit) = Switch(this).apply {
        text = "$baslik\n$alt"; setTextColor(Renk.YAZI); textSize = 17f; isChecked = deger
        background = odakZemin(Renk.KART); setPadding(dp(12), dp(10), dp(12), dp(10)); odakBuyut()
        setOnCheckedChangeListener { _, c -> degis(c); degisti = true }
    }

    private fun saatleriGoster() {
        for (i in 0 until 7) {
            acB[i]?.text = "Açılış  " + a.gunler[i].ac.ifEmpty { "—" }
            kapatB[i]?.text = "Kapanış  " + a.gunler[i].kapat.ifEmpty { "—" }
        }
    }

    private fun saatSec(gun: Int, acilis: Boolean) {
        val mevcut = if (acilis) a.gunler[gun].ac else a.gunler[gun].kapat
        saatSecici("${Kurallar.GUNLER[gun]} · ${if (acilis) "açılış (bu saatten önce kapalı)" else "kapanış (bu saatte kapanır)"}",
            mevcut, if (acilis) 8 to 0 else 20 to 0,
            sec = { t ->
                val ac = if (acilis) t else a.gunler[gun].ac
                val kp = if (acilis) a.gunler[gun].kapat else t
                val hata = Kurallar.gunHatasi(ac, kp)
                if (hata != null) Toast.makeText(this, "${Kurallar.GUNLER[gun]}: $hata", Toast.LENGTH_LONG).show()
                else { if (acilis) a.gunler[gun].ac = t else a.gunler[gun].kapat = t; degisti = true; saatleriGoster() }
            },
            kaldir = { if (acilis) a.gunler[gun].ac = "" else a.gunler[gun].kapat = ""; degisti = true; saatleriGoster() })
    }

    private fun kopyala(kaynak: Int, hedef: IntRange) {
        for (i in hedef) { a.gunler[i].ac = a.gunler[kaynak].ac; a.gunler[i].kapat = a.gunler[kaynak].kapat }
        degisti = true; saatleriGoster()
        Toast.makeText(this, "${Kurallar.GUNLER[kaynak]} kopyalandı — Kaydet'e basmayı unutma", Toast.LENGTH_SHORT).show()
    }

    /** Ayarlar PIN'le açıldığı için panel parolası burada gösterilebilir. Anahtarlar hemen uygulanır. */
    private fun vpnPenceresi() {
        val v = Vpn.calisan ?: run { Toast.makeText(this, "Bekçi kapalı — erişilebilirlik iznini aç", Toast.LENGTH_LONG).show(); return }
        val bilgi = "Ev ağından panel: ${PanelSunucu.adres()}\n" +
            "Dışarıdan panel: ${if (!v.d.b("panel_public")) "kapalı" else if (v.panelAdres.isEmpty()) "bağlanıyor…" else "https://" + v.panelAdres}\n" +
            "Dışarıdan giriş parolası: ${v.d.s("panel_password")}\n\nVPN: ${if (v.d.b("acik")) "açık" else "kapalı"}" +
            (if (v.programlarVar) "" else "\nVPN bu cihazda çalışmaz (32 bit ARM gerekir).")
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("VPN ve uzak erişim").setMessage(bilgi)
            .setPositiveButton(if (v.d.b("acik")) "VPN'i kapat" else "VPN'i aç") { _, _ ->
                if (v.d.b("acik")) v.arka { v.kapat() } else if (v.programlarVar) v.arka { v.ac() }
            }
            .setNeutralButton(if (v.d.b("panel_public")) "Dış erişimi kapat" else "Dış erişimi aç") { _, _ -> val yeni = !v.d.b("panel_public"); v.arka { v.panelInternet(yeni) } }
            .setNegativeButton("Geri", null).show()
    }

    private fun pinDegistir() {
        val p1 = pinGirdisi("Yeni PIN"); val p2 = pinGirdisi("Tekrar")
        val d = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("PIN'i değiştir")
            .setView(dikey().apply { setPadding(dp(24), dp(8), dp(24), 0); ekle(p1); ekle(p2, ust = 10) })
            .setPositiveButton("Kaydet", null).setNegativeButton("Vazgeç", null).create()
        p1.id = android.view.View.generateViewId(); p2.id = android.view.View.generateViewId()
        d.setOnShowListener {
            val kaydetB = d.getButton(AlertDialog.BUTTON_POSITIVE)
            p1.sonraki(p2); p2.bitince { kaydetB.requestFocus(); kaydetB.performClick() }
            p1.requestFocus()
            kaydetB.setOnClickListener {
                val x = p1.text.toString()
                when {
                    x.length < 4 -> { p1.error = "En az 4 rakam"; p1.requestFocus() }
                    x != p2.text.toString() -> { p2.text.clear(); p2.error = "Aynı değil"; p2.requestFocus() }
                    else -> {
                        val disk = Depo.oku(this); disk.pin = x; Depo.yaz(this, disk); a.pin = x
                        Depo.log(this, "PIN değiştirildi"); d.dismiss()
                        Toast.makeText(this, "PIN değişti", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        d.show()
    }

    private fun kaydet() {
        val disk = Depo.oku(this)
        a.pin = disk.pin; a.ekSureBitis = disk.ekSureBitis   // bunlar anlık kaydedilir
        if (Depo.yaz(this, a)) {
            Depo.log(this, "Ayarlar TV'den kaydedildi")
            Toast.makeText(this, "✔ Kaydedildi", Toast.LENGTH_SHORT).show()
            degisti = false; finish()
        } else Toast.makeText(this, "Kaydedilemedi! Tekrar dene.", Toast.LENGTH_LONG).show()
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        if (!degisti) return super.onBackPressed()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Kaydedilmemiş değişiklikler").setMessage("Çıkmadan önce kaydedilsin mi?")
            .setPositiveButton("Kaydet") { _, _ -> kaydet() }
            .setNegativeButton("Kaydetme") { _, _ -> degisti = false; finish() }
            .setNeutralButton("Vazgeç", null).show()
    }
}
