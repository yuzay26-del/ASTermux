# TV Bekçi (dal: `tv-bekci-apk`)

Android TV stick için ebeveyn denetimi: gün gün TV saatleri, yasaklı başlıkta TV'yi kapatma,
ayarlar TV'de kumandayla (PIN'li) veya telefondan `http://<tv-ip>:8090`.

## Kurallar
- **Her zaman Türkçe yanıt ver.**
- `[Kesin] / [Muhtemel] / [Tahmin]` güven etiketleri kullan; doğrudan ol, gerektiğinde itiraz et.
- Komut çalıştırmadan önce ne yapacağını tek cümleyle söyle. Geri alınamayan işlemlerde (uninstall, ayar silme) onay al.

## Kurulum
- Stick'te v1.1.3 kurulu (2026-12-26). Uygulama Termux olmadan çalışmalı; Termux'a bağımlılık ekleme. `tv-bekci/kur.sh` yalnızca Termux içindir: `CIHAZ=<stick-ip>:5555 bash tv-bekci/kur.sh`
- tviptv (kanal listesi servisi) bu projeye dahil edilmez; ayrı proje olarak kalır (kullanıcı kararı, 2026-12-26).
- `tv-bekci/termux-surumu/` eski, uygulamasız sürüm; `kur.sh` onu stick'te kapatır.

## VPN (dal `tek-apk`, 1.1.0; 2026-12-25'te stick'e kuruldu, VPN çalışıyor)
- Eski Python `tvvpn` buraya taşındı: `Vpn`, `Surec`, `Telegram`, `VpnApi`. Bekçi VPN'den bağımsız kalmalı.
- sing-box ve cloudflared `jniLibs` içinde `lib*.so` adıyla program olarak çalışır; git'e girmez, `android/ikililer.sh` alır.
- `GODEBUG=netdns=cgo` şart: Go, Android'de resolv.conf bulamaz.
- 8090 ev ağı (PIN), 127.0.0.1:8098 yalnızca tünel (panel parolası). Tüneli asla 8090'a bağlama.

## Panel (1.1.3)
- Tek sayfa: `assets/panel.html`. Gruplar yerinde açılır; TV ayarları `/tv/api/` (`TvApi`), başlık/uyku `/ugur/api/` (`UgurPanel`), VPN `/api/` (`VpnApi`).
- VPN başlamasa da TV bölümleri çalışmalı. TV olmadan örnek veriyle bakmak için: `node tv-bekci/onizleme.js`.
- Eski üç sayfanın yedeği `tv-bekci/eski-sayfalar/`; APK'ya girmez.

## Derleme
- JDK 17+, Android SDK 34: `cd tv-bekci/android && gradle assembleRelease`
- İmza anahtarı `tv-bekci/android/imza/tvbekci.jks` git'e girmez. **1.0.0'ı imzalayan anahtar değil**: 1.0.1, stick'teki
  1.0.0'ın üstüne kurulamaz; `adb uninstall com.yuzay.tvbekci` gerekir ve PIN dahil ayarları sıfırlar (önce sor).
  `kur.sh` üstüne kuramazsa bu kaldırmayı sormadan yapar.

## Gerçek cihazda doğrulanmamış
- `GLOBAL_ACTION_LOCK_SCREEN` TV'yi uyutmayabilir (günlükte "Uyku komutu reddedildi").
  Alternatif: `DevicePolicyManager.lockNow` veya ADB `input keyevent KEYCODE_SLEEP`.
- YouTube TV'nin MediaSession başlığı verdiği varsayıldı.
