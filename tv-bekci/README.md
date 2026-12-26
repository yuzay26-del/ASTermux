# 📺 TV Bekçi

Android TV / Google TV için **root gerektirmeyen** ebeveyn denetimi uygulaması.

- **Haftalık saatler:** Her gün için ayrı "açılabilir / kapanır" saati girilir, hafta sonu ayrı ayarlanabilir. Saat dışında TV açılırsa 20 saniye içinde uyku moduna geçer.
- **İçerik filtresi:** YouTube, Netflix, Disney+ gibi uygulamalarda başlığında yasaklı kelime (ör. *Miraculous / Uğur Böceği*) geçen bir video **oynarken** video durdurulur ve TV uyutulur. Duraklatılmış videolar tetiklemez.
- **TV'de kumandayla ayar:** Ayarlar ekranı PIN ile korunur. Saatler kumandayla seçilir.
- **Telefondan panel:** Aynı Wi-Fi'deki telefonda `http://<tv-ip>:8090` adresi açılır. Bütün ayarlar tek sayfada, açılır gruplar halindedir.
- **Bölüm sınırı ve uyku saati:** Seçilen başlıklar için izlenebilecek bölüm sayısı, gece için uyku ekranı ayarlanır.
- **Evde / dışarıda:** Seçilen telefon ev ağında değilken belirlenen uygulamalar engellenebilir.
- **Ayarlar kalıcıdır:** TV yeniden başlasa da korunur. Uygulama açılışta kendiliğinden çalışmaya başlar.

---

## Kurulum rehberi

### Gerekenler
| | |
|---|---|
| Android TV stick / Google TV | **Android 9 veya üstü**, root gerekmez |
| Termux (stick'te) | Uygulamayı kurmak ve izinleri vermek için. Sadece kurulumda gerekir |
| Telefon | Stick'e SSH ile bağlanmak ve paneli açmak için |

### 1. TV'de ADB'yi aç (bir kerelik)
1. **Ayarlar → Cihaz tercihleri → Hakkında → Derleme** satırına **7 kez** bas.
2. **Ayarlar → Cihaz tercihleri → Geliştirici seçenekleri → ADB hata ayıklama** (veya **Ağ hata ayıklama**) seçeneğini **aç**.

### 2. Tek komutla kur
Stick'teki Termux'ta çalıştır (telefondan `ssh -p 8022 <stick-ip>` ile bağlanıp da çalıştırabilirsin):

```bash
curl -fsSL https://raw.githubusercontent.com/yuzay26-del/ASTermux/tv-bekci-apk/tv-bekci/kur.sh | bash
```

Kurulum betiği sırasıyla şunları yapar:
1. TV'ye ADB ile bağlanır. **TV'de çıkan izin penceresinde "Her zaman izin ver" → İzin ver**'i seç.
2. Uygulamayı indirip kurar.
3. Erişilebilirlik ve medya erişimi izinlerini kendisi verir. Android 13 ve üstündeki "kısıtlı ayar" engelini de aşar.
4. Varsa eski Termux bekçisini kapatır.
5. Uygulamayı açar.

### 3. PIN belirle ve saatleri gir
1. TV'de açılan **TV Bekçi** ekranında bir **PIN** belirle (en az 4 rakam). Bu PIN hem TV'deki ayarlar hem telefon paneli için geçerlidir.
2. **⚙ Ayarlar** → PIN → her gün için **Açılış** ve **Kapanış** düğmesine bas, kumandayla saati seç.
   - **Pazartesi → hafta içi** düğmesi Pazartesi'yi Salı–Cuma günlerine kopyalar.
   - **Cumartesi → Pazar** düğmesi Cumartesi'yi Pazar'a kopyalar.
   - Saat penceresindeki **Sınırı kaldır** o günü sınırsız yapar.
3. **💾 Kaydet**'e bas.

Ya da telefondan: tarayıcıda `http://<tv-ip>:8090` adresini aç, PIN'i gir, saatleri düzenle ve **Kaydet**'e bas. TV'nin adresi uygulamanın ana ekranında yazar.

Örnek:

| Gün | Açılabilir | Kapanır |
|---|---|---|
| Pzt–Per | 07:00 | 19:30 |
| Cuma | 07:00 | 21:00 |
| Cmt | 08:00 | 21:30 |
| Paz | 08:00 | 20:00 |

Gece yarısından sonraki saatler ertesi günün "Açılabilir" saatine bağlıdır. Yukarıdaki örnekte Cumartesi 01:00'de TV kapalı kalır.

### Güncelleme
Kurulum komutunu tekrar çalıştırman yeterli. Ayarlar korunur.

> Kurulum komutu `apk/TVBekci.apk` dosyasını (1.0.1) kurar. Güncel sürüm `apk/TVBekci-1.1.3.apk` dosyasıdır; yalnızca 32 bit ARM (`armeabi-v7a`) cihazlara, bilgisayardan elle kurulur:
> `adb connect <tv-ip>:5555`, ardından `adb install -r TVBekci-1.1.3.apk`
>
> SHA-256: `ed19d4fff6533498ef825bbf63458405469feb559b9a31631c506de9abd7d137`

---

## Ana ekran

| Gösterge | Anlamı |
|---|---|
| 🟢 Bekçi çalışıyor | Erişilebilirlik izni açık, kurallar uygulanıyor |
| 🟢 İçerik filtresi hazır | Medya başlıkları okunabiliyor |
| Şu an serbest / kapalı olmalı | Saat kuralının şu anki durumu ve bir sonraki değişim |
| Telefondan yönet | Panel adresi |

Bir izin kapalıysa ana ekranda kırmızı veya sarı bir düğme çıkar. Düğme seni doğrudan ilgili ayara götürür.

## Nasıl çalışır?
- Uygulama bir **erişilebilirlik servisi** olarak çalışır. Android bu servisi her zaman açık tutar ve TV açılınca kendiliğinden başlatır. Termux ya da ADB'nin sürekli çalışması gerekmez.
- Saat kuralı 30 saniyede bir kontrol edilir. TV açıldıktan 20 saniye sonra ayrıca bir kontrol daha yapılır.
- İçerik filtresi Android'in medya oturumlarından oynayan videonun **başlığını** okur. Ekran görüntüsü almaz, bildirimlerini okumaz. Kontrol sıklığı ayarlardan seçilir (30 sn – 10 dk).
- Kapatma sırasında önce video durdurulur, ana ekrana dönülür, sonra TV uyutulur. TV'nin kendisinin de kapanması için TV ayarlarında **HDMI-CEC** açık olmalıdır (Samsung: Anynet+, LG: SimpLink, Sony: Bravia Sync, Philips: EasyLink).

## VPN ve uzak erişim
Eski `tvvpn` projesi uygulamanın içindedir; Termux gerekmez. İkisi de **kapalı** başlar, TV'de **Ayarlar → VPN ve uzak erişim**'den açılır.

- **VPN:** sing-box (VLESS + WebSocket), Cloudflare tüneliyle dışarı açılır. Kullanıcılar, bağlantı linkleri ve QR kodları panelde **VPN kullanıcıları** grubundadır.
- **Uzak panel:** Panelde **Dışarıdan erişim** grubundan da açılıp kapatılır; Cloudflare adresi kullanır. İnternette PIN geçmez, TV'de gösterilen panel parolası sorulur. 5 yanlış denemede o adres 10 dakika engellenir.
- **Telegram:** `/menu` ile TV'yi kapatma, ek süre, başlık, uyku ve VPN komutları. Yalnızca panelde eklenen Telegram kimlikleri kullanabilir.

Derlemeden önce `android/ikililer.sh` ile sing-box ve cloudflared alınır; olmadan da derlenir ama VPN çalışmaz. APK yalnızca 32 bit ARM (`armeabi-v7a`) cihazlara kurulur. APK dağıtılırsa sing-box'ın GPLv3 lisans koşulları geçerlidir.

## Sorun giderme
| Sorun | Çözüm |
|---|---|
| Kurulumda "ADB bağlanamadı" | 1. adımı yap. Android 11+ cihazlarda "Kablosuz hata ayıklama" farklı bir port kullanıyorsa: `CIHAZ=127.0.0.1:<port> bash kur.sh` |
| "Bekçi kapalı" | Ana ekrandaki **Erişilebilirliği aç** düğmesine bas veya kurulum komutunu tekrar çalıştır |
| TV kapanmıyor, sadece ana ekrana dönüyor | Cihaz uyku komutunu reddediyor olabilir. Durumu "Son olaylar" bölümünde görebilirsin. Ayrıca TV'deki HDMI-CEC ayarını kontrol et |
| Panel açılmıyor | Telefon ve TV aynı Wi-Fi'de mi? Adres TV Bekçi'nin ana ekranında yazar |
| PIN unutuldu | Termux'ta `adb shell pm clear com.yuzay.tvbekci` komutunu çalıştır (bütün ayarlar sıfırlanır), sonra kurulum komutunu tekrar çalıştır |
| Kaldırmak | Termux'ta `adb uninstall com.yuzay.tvbekci` |

## Proje yapısı
```
android/         Uygulamanın kaynak kodu (Kotlin, ek kütüphane yok)
apk/TVBekci.apk  Derlenmiş, imzalı uygulama (1.0.1)
apk/TVBekci-1.1.3.apk  Güncel sürüm, VPN dahil (32 bit ARM)
onizleme.js      Paneli TV olmadan örnek veriyle açar: node onizleme.js
eski-sayfalar/   1.1.3 öncesi panel sayfalarının yedeği
kur.sh           TV'ye kurulum / güncelleme betiği (Termux + ADB)
termux-surumu/   Eski, uygulamasız Termux sürümü (Android 9 öncesi cihazlar için)
```

Kaynaktan derlemek için Android SDK 34 ve JDK 17+ gerekir:
```bash
cd android && gradle assembleRelease
```

> Not: İmza anahtarı (`android/imza/tvbekci.jks`) güvenlik nedeniyle bu depoda yok. Anahtar olmadan derlenen APK debug anahtarıyla imzalanır ve TV'deki sürümün üstüne kurulamaz; önce `adb uninstall com.yuzay.tvbekci` gerekir (ayarlar sıfırlanır).

## Lisans
TV Bekçi'nin kendi kodu: MIT

1.1.3 APK'sı şu programları Termux paketlerinden değiştirmeden içerir:

| Program | Sürüm | Lisans | Kaynak |
|---|---|---|---|
| sing-box | 1.14.4 | GPL-3.0 veya sonrası | https://github.com/SagerNet/sing-box |
| cloudflared | 2026.11.2 | Apache-2.0 | https://github.com/cloudflare/cloudflared |

Termux derleme tarifleri: https://github.com/termux/termux-packages
