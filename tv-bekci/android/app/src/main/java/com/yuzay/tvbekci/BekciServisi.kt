package com.yuzay.tvbekci

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.view.accessibility.AccessibilityEvent
import java.time.LocalDateTime

/** Sadece MediaSession başlıklarını okuma izni için (bildirimlere dokunmaz) */
class MedyaDinleyici : NotificationListenerService()

/**
 * Arka plan bekçisi. Erişilebilirlik servisi olduğu için Android onu açık tutar
 * ve açılışta kendiliğinden başlatır (Termux / ADB gerekmez).
 */
class BekciServisi : AccessibilityService(), Bekci {

    companion object {
        @Volatile var calisan: BekciServisi? = null
        private const val TUR_MS = 10_000L
        private const val BEKLEME_MS = 20_000L
    }

    private val h = Handler(Looper.getMainLooper())
    private var panel: PanelSunucu? = null
    private var ekranAcilis = 0L
    private var oncekiEkran = false
    private var sonFiltre = 0L
    private var izinUyarildi = false
    private var sonRedKaydi = 0L
    private var sonKapatma = 0L
    private var sonSebep = ""

    private val tur = object : Runnable {
        override fun run() {
            runCatching { ugur.tick() }.onFailure { Depo.log(this@BekciServisi,"Denetim: "+it.javaClass.simpleName) }
            runCatching { kontrol() }.onFailure { Depo.log(this@BekciServisi, "Hata: ${it.message}") }
            h.postDelayed(this, TUR_MS)
        }
    }
    private val tekKontrol = Runnable { runCatching { kontrol() } }

    private val ekranAlici = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_ON) {
                oncekiEkran = true
                ekranAcilis = SystemClock.elapsedRealtime()
                h.removeCallbacks(tekKontrol)
                h.postDelayed(tekKontrol, BEKLEME_MS + 500)
            } else oncekiEkran = false
        }
    }

    override fun onServiceConnected() {
        calisan = this
        Depo.log(this, "Bekçi başladı")
        registerReceiver(ekranAlici, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
        })
        h.post(tur)   // önce koruma; panel ve VPN'deki bir sorun bunu engellemesin
        runCatching { panel = PanelSunucu(this).also { it.baslat() } }.onFailure { Depo.log(this, "Panel hatası: ${it.message}") }
        Thread({
            runCatching {
                eskiSurecleriKapat()
                val v = Vpn(filesDir, applicationInfo.nativeLibraryDir, this, PanelSunucu::ipAdresi, BuildConfigSurum.AD)
                synchronized(this) { if (calisan === this) { Vpn.calisan = v; v.baslat() } }
            }.onFailure { Depo.log(this, "VPN başlatılamadı: ${it.message}") }
        }, "vpn-baslat").apply { isDaemon = true }.start()
    }

    val ugur by lazy { UgurPanel(this) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            e.packageName?.toString()?.let { ugur.window(it) }
    }
    fun medya()=oynayanlar().orEmpty()
    fun medyaBaslik(c:MediaController)=baslik(c)
    fun eveDon(pkg:String){
        medya().filter { pkg.isEmpty() || it.packageName==pkg }.forEach { runCatching { it.transportControls.pause() } }
        if(pkg.isNotEmpty())performGlobalAction(GLOBAL_ACTION_HOME)
    }
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean { kapanis(); return super.onUnbind(intent) }
    override fun onDestroy() { kapanis(); super.onDestroy() }

    private fun kapanis() {
        if (calisan !== this) return
        val v = synchronized(this) { calisan = null; Vpn.calisan.also { Vpn.calisan = null } }
        if (v != null) Thread { runCatching { v.durdur() } }.start()
        h.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(ekranAlici) }
        panel?.durdur(); panel = null
    }

    /** Önceki çalışmadan kalmış VPN programlarını kapat (yalnızca bu uygulamanınkiler görünür) */
    private fun eskiSurecleriKapat() {
        java.io.File("/proc").listFiles { f -> f.name.all(Char::isDigit) }?.forEach { f ->
            val c = runCatching { java.io.File(f, "cmdline").readText().substringBefore('\u0000') }.getOrDefault("")
            if (c.endsWith("/libsingbox.so") || c.endsWith("/libcloudflared.so")) android.os.Process.killProcess(f.name.toInt())
        }
    }

    // ---- panel ve Telegram komutları
    override fun durum(): String {
        val a = Depo.oku(this); val t = LocalDateTime.now()
        return "TV: ${if (ekranAcik()) "açık" else "kapalı / uykuda"}\nKural: ${if (Kurallar.engelliMi(a, t)) "şu an kapalı olmalı" else "şu an serbest"}\n" +
            "${Kurallar.sonrakiDegisim(a, t)}\nİçerik filtresi: ${if (a.filtreAktif) "açık" else "kapalı"}\n\nSon olaylar:\n" + Depo.sonKayitlar(this, 5).joinToString("\n")
    }
    override fun kapat(kaynak: String) = kapatSebep("$kaynak elle kapatma")
    override fun ekSure(dk: Int, kaynak: String): String {
        val a = Depo.oku(this); val t = LocalDateTime.now()
        a.ekSureBitis = (Kurallar.ekSure(a, t) ?: t).plusMinutes(dk.toLong()).withSecond(0).withNano(0).toString()
        Depo.yaz(this, a)
        val saat = a.ekSureBitis.substring(11, 16)
        Depo.log(this, "$kaynak ek süre: $saat saatine kadar"); return "Ek süre verildi: $saat saatine kadar"
    }
    override fun ekSureIptal(kaynak: String): String {
        val a = Depo.oku(this); a.ekSureBitis = ""; Depo.yaz(this, a)
        Depo.log(this, "$kaynak ek süre iptal edildi"); return "Ek süre iptal edildi."
    }

    /** PIN değişince/sıfırlanınca panele yeniden giriş istensin */
    fun oturumlariKapat() { panel?.oturumlariKapat() }

    fun ekranAcik() = getSystemService(PowerManager::class.java).isInteractive

    private fun kontrol() {
        if (!ekranAcik()) { oncekiEkran = false; return }
        val simdiMs = SystemClock.elapsedRealtime()
        if (!oncekiEkran) { oncekiEkran = true; ekranAcilis = simdiMs }
        if (simdiMs - ekranAcilis < BEKLEME_MS) return   // TV yeni açıldı, biraz bekle

        val a = Depo.oku(this)
        // Ebeveyn TV'de ayar yaparken (TV Bekçi ekranı önde) saat sınırı TV'yi kapatmasın;
        // bu ekranda izlenebilecek içerik yok, kaçış yolu olmaz.
        if (Kurallar.engelliMi(a, LocalDateTime.now())) {
            if (Ekranlar.onde > 0) return
            kapatSebep("Saat sınırı dışında"); return
        }
        if (a.filtreAktif && simdiMs - sonFiltre >= a.aralik * 1000L - 1000) {
            sonFiltre = simdiMs
            yasakliOynayan(a)?.let { kapatSebep("Yasaklı içerik: $it") }
        }
    }

    private fun oynayanlar(): List<MediaController>? = try {
        getSystemService(MediaSessionManager::class.java)
            .getActiveSessions(ComponentName(this, MedyaDinleyici::class.java))
            .filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
    } catch (e: SecurityException) {
        if (!izinUyarildi) { Depo.log(this, "Medya izni yok — içerik filtresi çalışamıyor"); izinUyarildi = true }
        null
    }

    private fun baslik(c: MediaController): String {
        val m = c.metadata ?: return ""
        return listOfNotNull(
            m.getString(MediaMetadata.METADATA_KEY_TITLE),
            m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            m.description?.title?.toString(),
        ).distinct().joinToString(" · ")
    }

    private fun yasakliOynayan(a: Ayar): String? {
        val liste = oynayanlar() ?: return null
        izinUyarildi = false
        return Kurallar.eslesme(liste.map { baslik(it) }.filter { it.isNotBlank() && ugur.eskiFiltre(it) }, a.anahtarlar)
    }

    fun medyaIzniVar(): Boolean = oynayanlar() != null

    /** Medyayı durdur, ana ekrana dön, TV'yi uyut */
    fun kapatSebep(sebep: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) { h.post { kapatSebep(sebep) }; return }
        val simdi = SystemClock.elapsedRealtime()
        val tekrar = simdi - sonKapatma < 5 * 60_000L && sebep == sonSebep
        sonKapatma = simdi; sonSebep = sebep
        if (!tekrar) Depo.log(this, "$sebep -> TV uyutuldu")
        oynayanlar()?.forEach { runCatching { it.transportControls.pause(); it.transportControls.stop() } }
        performGlobalAction(GLOBAL_ACTION_HOME)
        h.postDelayed({
            if (!performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) && SystemClock.elapsedRealtime() - sonRedKaydi > 10 * 60_000L) {
                sonRedKaydi = SystemClock.elapsedRealtime(); Depo.log(this, "Uyku komutu reddedildi")
            }
        }, 700)
        oncekiEkran = false
    }
}
