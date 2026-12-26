package com.yuzay.tvbekci

import android.app.Activity
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import java.lang.ref.WeakReference

/** Aynı anda tek pencere: düğmeye art arda basılınca pencereler üst üste açılmaz */
object Pencere {
    private var acik: WeakReference<Dialog>? = null
    fun ac(d: Dialog) {
        if (acik?.get()?.isShowing == true) return
        acik = WeakReference(d); d.show()
    }
}

/** PIN denemeleri: boş onay sayılmaz, 5 yanlışta 1 dakika beklenir */
class PinDenetim(private val saat: () -> Long) {
    private var yanlis = 0
    private var kilit = 0L
    fun kalanSn(): Long = (kilit - saat()).let { if (it > 0) (it + 999) / 1000 else 0 }
    /** Doğruysa null, değilse kullanıcıya gösterilecek metin */
    fun dene(girilen: String, dogru: String): String? {
        if (kalanSn() > 0) return "Çok fazla yanlış deneme. ${kalanSn()} sn bekle."
        if (girilen.length < Kurallar.PIN_EN_AZ) return "Önce PIN'i gir (en az ${Kurallar.PIN_EN_AZ} rakam)"
        if (girilen == dogru) { yanlis = 0; return null }
        if (++yanlis >= 5) { yanlis = 0; kilit = saat() + 60_000; return "5 yanlış deneme. ${kalanSn()} sn bekle." }
        return "PIN yanlış. Kalan deneme: ${5 - yanlis}"
    }
}
private val denetim = PinDenetim { SystemClock.elapsedRealtime() }

/**
 * Tam ekran tuş takımı; TV klavyesi açılmaz. Kumandanın ok/OK ve rakam tuşlarıyla, telefonda dokunarak kullanılır.
 * [onay] doğruysa null, değilse gösterilecek metni döndürür; pencere null dönünce kapanır.
 */
private fun Activity.tusTakimi(baslik: String, aciklama: String, onay: (String, (String) -> Unit) -> String?) {
    val d = Dialog(this, android.R.style.Theme_Material_NoActionBar)
    var pin = ""; var bitti = false
    val ust = yazi(baslik, 26f, kalin = true).apply { gravity = Gravity.CENTER }
    val alt = yazi(aciklama, 15f, Renk.SOLUK).apply { gravity = Gravity.CENTER }
    val noktalar = yazi("", 30f, kalin = true).apply { gravity = Gravity.CENTER; letterSpacing = 0.3f }
    val durum = yazi("", 16f, Renk.UYARI, true).apply { gravity = Gravity.CENTER; minLines = 1 }
    fun ciz() { noktalar.text = if (pin.isEmpty()) "– – – –" else "●".repeat(pin.length) }
    fun ekle(r: Char) { if (bitti) return; durum.text = ""; if (pin.length < Kurallar.PIN_EN_COK) pin += r; ciz() }
    fun sil() { pin = pin.dropLast(1); durum.text = ""; ciz() }
    fun onayla() {
        if (bitti) return
        val hata = onay(pin) { ust.text = it }
        if (hata == null) { bitti = true; d.dismiss() } else { pin = ""; durum.text = hata; ciz() }
    }
    var ilk: Button? = null
    val izgara = dikey()
    listOf("123", "456", "789", "⌫0✓").forEach { sira ->
        val r = yatay().apply { gravity = Gravity.CENTER }
        sira.forEach { t ->
            val b = dugme(t.toString(), if (t == '✓') Renk.IYI else Renk.CIZGI) { when (t) { '⌫' -> sil(); '✓' -> onayla(); else -> ekle(t) } }
            b.textSize = 20f; b.setPadding(0, 0, 0, 0)
            b.contentDescription = when (t) { '⌫' -> "Sil"; '✓' -> "Tamam"; else -> t.toString() }
            if (t == '5') ilk = b
            r.addView(b, LinearLayout.LayoutParams(dp(88), dp(52)).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
        }
        izgara.ekle(r)
    }
    val kok = dikey().apply {
        gravity = Gravity.CENTER; setPadding(dp(16), dp(16), dp(16), dp(16))
        ekle(ust); ekle(alt, ust = 4); ekle(noktalar, ust = 10); ekle(durum, ust = 4); ekle(izgara, ust = 8)
        ekle(yazi("✓ onaylar  ·  ⌫ siler  ·  Geri tuşu vazgeçer", 13f, Renk.SOLUK).apply { gravity = Gravity.CENTER }, ust = 8)
    }
    d.setContentView(ScrollView(this).apply { setBackgroundColor(Renk.BG); isFillViewport = true; addView(kok) })
    d.setOnKeyListener { _, k, o ->
        val r = when (k) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (k - KeyEvent.KEYCODE_0)
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> '0' + (k - KeyEvent.KEYCODE_NUMPAD_0)
            else -> null
        }
        when {
            r != null -> { if (o.action == KeyEvent.ACTION_DOWN && o.repeatCount == 0) ekle(r); true }
            k == KeyEvent.KEYCODE_DEL -> { if (o.action == KeyEvent.ACTION_DOWN) sil(); true }
            else -> false
        }
    }
    d.setOnShowListener { ilk?.requestFocus() }
    ciz(); Pencere.ac(d)
}

/** PIN sor; doğruysa devam et */
fun Activity.pinSor(baslik: String, devam: () -> Unit) = tusTakimi(baslik, "TV Bekçi PIN'ini gir") { p, _ ->
    val hata = denetim.dene(p, Depo.oku(this).pin)
    if (hata == null) devam()
    else if (p.length >= Kurallar.PIN_EN_AZ) Depo.log(this, "TV'de yanlış PIN denemesi")
    hata
}

/** Yeni PIN: iki kez aynı girilince kaydedilir */
fun Activity.pinBelirle(bitince: (String) -> Unit) {
    var ilk: String? = null
    tusTakimi("Yeni PIN", "${Kurallar.PIN_EN_AZ}–${Kurallar.PIN_EN_COK} rakam. Telefon panelinde de bu PIN kullanılır.") { p, baslikYaz ->
        val onceki = ilk
        when {
            Kurallar.pinHatasi(p) != null -> Kurallar.pinHatasi(p)
            onceki == null -> { ilk = p; baslikYaz("Yeni PIN'i tekrar gir"); "Şimdi aynı PIN'i bir daha gir" }
            onceki != p -> { ilk = null; baslikYaz("Yeni PIN"); "İki giriş aynı değil. Baştan gir." }
            else -> {
                val a = Depo.oku(this); a.pin = p
                if (Depo.yaz(this, a)) { Depo.log(this, "PIN belirlendi"); bitince(p); null } else "Kaydedilemedi, tekrar dene"
            }
        }
    }
}

/**
 * PIN unutulursa yalnızca ADB'den sıfırlanır (DUMP izni normal uygulamalara verilmez); diğer ayarlar kalır:
 * adb shell am broadcast -n com.yuzay.tvbekci/.PinSifirla
 */
class PinSifirla : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val a = Depo.oku(c); a.pin = ""
        val ok = Depo.yaz(c, a)
        BekciServisi.calisan?.oturumlariKapat()
        Depo.log(c, if (ok) "PIN ADB ile sıfırlandı" else "PIN sıfırlanamadı")
        resultCode = if (ok) 1 else 2; resultData = if (ok) "PIN sifirlandi" else "PIN sifirlanamadi"
    }
}
