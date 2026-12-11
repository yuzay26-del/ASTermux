#!/data/data/com.termux/files/usr/bin/bash
# TV Bekçi uygulamasını TV'ye kurar / günceller.
# TV stick'teki Termux'ta (veya telefondan SSH ile bağlanıp) çalıştır:
#   curl -fsSL https://raw.githubusercontent.com/yuzay26-del/ASTermux/tv-bekci-apk/tv-bekci/kur.sh | bash
#
# Yaptıkları: APK'yı indirir -> ADB ile kurar -> erişilebilirlik ve medya iznini verir
#             -> eski Termux bekçisini kapatır -> uygulamayı açar.
set -e
REPO="${TVBEKCI_REPO:-yuzay26-del/ASTermux}"
DAL="${TVBEKCI_DAL:-tv-bekci-apk}"
CIHAZ="${CIHAZ:-127.0.0.1:5555}"
PAKET="com.yuzay.tvbekci"
SERVIS="$PAKET/$PAKET.BekciServisi"
DINLEYICI="$PAKET/$PAKET.MedyaDinleyici"
APK="${TMPDIR:-$PREFIX/tmp}/TVBekci.apk"

Y=$'\e[1;32m'; S=$'\e[1;33m'; K=$'\e[1;31m'; B=$'\e[1m'; N=$'\e[0m'
adim() { echo; echo "${B}[$1/6] $2${N}"; }
olmadi() { echo "${K}✘ $*${N}"; exit 1; }
sh_adb() { adb -s "$CIHAZ" shell "$@"; }

[ -n "$PREFIX" ] && [ -d "$PREFIX/bin" ] || olmadi "Bu betik Termux içinde çalışmalı."

adim 1 "Gerekli paketler"
command -v adb >/dev/null && command -v curl >/dev/null || pkg install -y android-tools curl >/dev/null 2>&1 \
  || { pkg update -y && pkg install -y android-tools curl; }
echo "${Y}✔${N} adb, curl"

adim 2 "TV'ye ADB ile bağlanılıyor ($CIHAZ)"
echo "  TV'de izin penceresi çıkarsa: 'Bu bilgisayardan her zaman izin ver' → İzin ver"
adb connect "$CIHAZ" >/dev/null 2>&1 || true
for i in $(seq 1 20); do
  d=$(adb devices | awk -v c="$CIHAZ" '$1==c{print $2}')
  [ "$d" = "device" ] && break
  [ "$d" = "unauthorized" ] && [ "$i" = 1 ] && echo "${S}  → TV ekranındaki izin penceresini onayla…${N}"
  sleep 3; adb connect "$CIHAZ" >/dev/null 2>&1 || true
done
[ "$(adb devices | awk -v c="$CIHAZ" '$1==c{print $2}')" = "device" ] || olmadi "ADB bağlanamadı.
  TV'de: Ayarlar → Cihaz tercihleri → Hakkında → 'Derleme'ye 7 kez bas
         Ayarlar → Cihaz tercihleri → Geliştirici seçenekleri → 'ADB hata ayıklama' / 'Ağ hata ayıklama' AÇ
  Sonra bu komutu tekrar çalıştır."
echo "${Y}✔${N} Bağlı ($(sh_adb getprop ro.product.model | tr -d '\r'), Android $(sh_adb getprop ro.build.version.release | tr -d '\r'))"
SDK=$(sh_adb getprop ro.build.version.sdk | tr -d '\r')
[ "${SDK:-0}" -ge 28 ] || olmadi "Bu TV Android 9'dan eski (SDK $SDK). TV Bekçi uygulaması Android 9+ ister; Termux sürümünü kullan: termux-surumu/kur.sh"

adim 3 "Uygulama indiriliyor"
mkdir -p "$(dirname "$APK")"
curl -fL --progress-bar "https://raw.githubusercontent.com/$REPO/$DAL/tv-bekci/apk/TVBekci.apk" -o "$APK"
echo "${Y}✔${N} $(du -h "$APK" | cut -f1)"

adim 4 "TV'ye kuruluyor"
# adb install yerel dosyayı TV'ye kopyalar; stick kendisi olduğundan ikisi de aynı cihaz
if ! adb -s "$CIHAZ" install -r "$APK" 2>&1 | tee /dev/stderr | grep -q Success; then
  echo "${S}İmza farklı olabilir — eski sürüm kaldırılıp yeniden kuruluyor (ayarlar sıfırlanır)${N}"
  adb -s "$CIHAZ" uninstall "$PAKET" >/dev/null 2>&1 || true
  adb -s "$CIHAZ" install "$APK" | grep -q Success || olmadi "Kurulum başarısız."
fi
echo "${Y}✔${N} TV Bekçi kuruldu"

adim 5 "İzinler veriliyor"
# Android 13+: yan yüklenen uygulamaların "kısıtlı ayar" engelini kaldır
sh_adb appops set "$PAKET" ACCESS_RESTRICTED_SETTINGS allow >/dev/null 2>&1 || true
# Erişilebilirlik: mevcut servisleri koruyarak ekle
MEVCUT=$(sh_adb settings get secure enabled_accessibility_services | tr -d '\r')
case "$MEVCUT" in null|"") YENI="$SERVIS" ;; *"$SERVIS"*) YENI="$MEVCUT" ;; *) YENI="$MEVCUT:$SERVIS" ;; esac
sh_adb settings put secure enabled_accessibility_services "$YENI"
sh_adb settings put secure accessibility_enabled 1
# Medya başlıklarını okuma (bildirim dinleyici) izni
sh_adb cmd notification allow_listener "$DINLEYICI" >/dev/null 2>&1 || {
  M=$(sh_adb settings get secure enabled_notification_listeners | tr -d '\r')
  case "$M" in null|"") sh_adb settings put secure enabled_notification_listeners "$DINLEYICI" ;;
    *"$DINLEYICI"*) ;; *) sh_adb settings put secure enabled_notification_listeners "$M:$DINLEYICI" ;; esac; }
# Pil optimizasyonundan muaf tut
sh_adb dumpsys deviceidle whitelist +"$PAKET" >/dev/null 2>&1 || true
sleep 2
sh_adb settings get secure enabled_accessibility_services | grep -q "$SERVIS" \
  && echo "${Y}✔${N} Erişilebilirlik izni" || echo "${S}! Erişilebilirlik izni verilemedi — uygulamadaki düğmeden aç${N}"
sh_adb settings get secure enabled_notification_listeners | grep -q "$PAKET" \
  && echo "${Y}✔${N} Medya izni" || echo "${S}! Medya izni verilemedi — uygulamadaki düğmeden aç${N}"

adim 6 "Eski Termux bekçisi kapatılıyor, uygulama açılıyor"
for p in ugurbocegi_bekci tv-bekci/bekci.sh "tv-bekci/panel.py" "ugurbocegi/panel.py" ".local/bin/panel.py"; do pkill -f "$p" 2>/dev/null || true; done
rm -f "$HOME/.termux/boot/ugurbocegi.sh" "$HOME/.termux/boot/tv-bekci.sh"
sed -i '/ugurbocegi/d;/tvbekci baslat/d' "$HOME/.bashrc" 2>/dev/null || true
rm -f "$APK"
sh_adb am start -n "$PAKET/.MainActivity" >/dev/null 2>&1 || true

IP=$(sh_adb ip -4 addr show wlan0 2>/dev/null | awk '/inet /{sub(/\/.*/,"",$2);print $2;exit}')
[ -z "$IP" ] && IP=$(sh_adb ip -4 addr show eth0 2>/dev/null | awk '/inet /{sub(/\/.*/,"",$2);print $2;exit}')
echo
echo "${Y}${B}✔ TV Bekçi hazır.${N}"
echo "  1) TV ekranında PIN belirle (ilk açılışta sorar)."
echo "  2) Saatleri TV'de ⚙ Ayarlar'dan ya da telefondan gir:  ${B}http://${IP:-<tv-ip>}:8090${N}"
echo "  Güncellemek için aynı komutu tekrar çalıştır; ayarlar korunur."
