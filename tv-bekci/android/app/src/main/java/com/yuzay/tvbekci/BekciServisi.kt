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
class BekciServisi : AccessibilityService() {

    companion object {
        @Volatile var calisan: BekciServisi? = null
        private const val TUR_MS = 30_000L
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
        panel = PanelSunucu(this).also { it.baslat() }
        h.post(tur)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean { kapanis(); return super.onUnbind(intent) }
    override fun onDestroy() { kapanis(); super.onDestroy() }

    private fun kapanis() {
        if (calisan !== this) return
        calisan = null
        h.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(ekranAlici) }
        panel?.durdur(); panel = null
    }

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
            kapat("Saat sınırı dışında"); return
        }
        if (a.filtreAktif && simdiMs - sonFiltre >= a.aralik * 1000L - 1000) {
            sonFiltre = simdiMs
            yasakliOynayan(a)?.let { kapat("Yasaklı içerik: $it") }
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
        return Kurallar.eslesme(liste.map { baslik(it) }.filter { it.isNotBlank() }, a.anahtarlar)
    }

    fun medyaIzniVar(): Boolean = oynayanlar() != null

    /** Medyayı durdur, ana ekrana dön, TV'yi uyut */
    fun kapat(sebep: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) { h.post { kapat(sebep) }; return }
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
