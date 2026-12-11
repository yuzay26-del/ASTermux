# CLAUDE.md — TV Bekçi devir notu

Bu dal (`tv-bekci-apk`), claude.ai'deki bir sohbette geliştirilen **TV Bekçi** projesini taşır.
Sahibi: Yusuf (GitHub: yuzay26-del). Bilgisayarı yok; telefon (Galaxy S25 Ultra) + Termux kullanıyor.
**Her zaman Türkçe yanıt ver.**

## Amaç
Evdeki Android TV stick için ebeveyn denetimi:
1. Gün gün (hafta içi / hafta sonu ayrı) TV saatleri; saat dışında TV uyusun.
2. Yasaklı başlık (Miraculous / Uğur Böceği vb.) oynarken TV kapansın.
3. Ayarlar hem TV'de kumandayla (PIN'li) hem telefondan (`http://<tv-ip>:8090`) yapılabilsin.

## Durum (2026-12-11)
- `tv-bekci/android/` — Kotlin Android TV uygulaması, v1.0.0. Ek kütüphane yok, minSdk 28.
  - `BekciServisi` erişilebilirlik servisi: 30 sn'de bir kontrol, ekran açılınca 20 sn bekleme,
    `GLOBAL_ACTION_LOCK_SCREEN` ile uyku. `MedyaDinleyici` (NotificationListener) medya başlıklarını okur.
  - `PanelSunucu` + `PanelHtml`: gömülü HTTP paneli (8090), PIN oturumu, 5 yanlış denemede 1 dk kilit.
  - `Kurallar`: saat/ek süre/içerik eşleşme mantığı; `KurallarTest` (5 test) geçiyor.
- `tv-bekci/apk/TVBekci.apk` — imzalı derleme. **Henüz TV'ye kurulmadı.**
- `tv-bekci/kur.sh` — Termux'tan ADB ile kurar ve izinleri otomatik verir
  (erişilebilirlik, bildirim dinleyici, Android 13+ ACCESS_RESTRICTED_SETTINGS appop).
- `tv-bekci/termux-surumu/` — eski, uygulamasız sürüm. TV stick'te şu an çalışan bu olabilir;
  `kur.sh` onu kendisi kapatır.

## İlk iş: APK'yı TV'ye kur
Telefon stick ile aynı Wi-Fi'de olmalı. Stick'te "Ağ/ADB hata ayıklama" açık olmalı.
```bash
pkg install android-tools
CIHAZ=<stick-ip>:5555 bash tv-bekci/kur.sh
```
TV'de çıkan ADB izin penceresinde "Her zaman izin ver" seçilmeli. Kurulumdan sonra TV'de PIN belirlenir.

## Gerçek cihazda doğrulanmamış noktalar
- `GLOBAL_ACTION_LOCK_SCREEN` her stick'te TV'yi uyutmayabilir. Olay günlüğünde
  "Uyku komutu reddedildi" görülürse alternatif yollar: DevicePolicyManager.lockNow (device admin)
  veya ADB `input keyevent KEYCODE_SLEEP`.
- YouTube TV uygulamasının MediaSession başlık bilgisi verdiği varsayıldı.

## Derleme
JDK 17+, Android SDK 34: `cd tv-bekci/android && gradle assembleRelease`
İmza anahtarı (`android/imza/tvbekci.jks`) bu depoda **yok**, yalnızca sahibinde/eski oturumda.
Anahtarsız derleme debug imzası alır ve kurulu sürümün üstüne kurulamaz.
Yeni sürümü kurmak için önce `adb uninstall com.yuzay.tvbekci` gerekir; bu işlem ayarları sıfırlar.
Bu adımı kullanıcıya sormadan yapma.

## Kurallar
- Kullanıcı `[Kesin] / [Muhtemel] / [Tahmin]` güven etiketleri ve doğrudan, itiraz eden yanıtlar istiyor.
- Bir komutu çalıştırmadan önce ne yapacağını tek cümleyle söyle. Geri alınamayan işlemlerde (uninstall, ayar silme) onay al.
