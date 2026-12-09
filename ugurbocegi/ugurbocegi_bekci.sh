#!/data/data/com.termux/files/usr/bin/bash
# Uğur Böceği bekçisi v2 — Android TV stick'te Termux içinde çalışır.
# YouTube'da Miraculous / Uğur Böceği OYNARKEN görürse:
#   1) YouTube'u tamamen kapatır (force-stop) -> TV açılınca bölüm kaldığı yerden devam etmez
#   2) Stick'i uyku moduna alır (HDMI-CEC açıksa TV de kapanır)
# Döngü koruması:
#   - Sadece "oynatılıyor" (state=3) durumunda tepki verir; duraklatılmış/kalıntı başlık tetiklemez
#   - Ekran kapalıyken hiçbir şey yapmaz
#   - Ekran yeniden açılınca BEKLEME süresi kadar dokunmaz (açılış sırasında yanlış tetik olmaz)
#   - Aynı anda tek kopya çalışır (kilit dosyası)

ARALIK="${ARALIK:-300}"         # kaç saniyede bir kontrol (istek: 300 = 5 dk)
BEKLEME="${BEKLEME:-20}"        # ekran açıldıktan sonra dokunulmayan süre (sn)
CIHAZ="${CIHAZ:-127.0.0.1:5555}"
ANAHTAR='miraculous|ladybug|lady bug|u[ğg]ur b[öo]ce[ğg]i|UĞUR BÖCEĞİ|cat noir|chat noir|kara kedi|KARA KEDİ'
LOG="$HOME/ugurbocegi.log"
KILIT="${TMPDIR:-$PREFIX/tmp}/ugurbocegi.lock"

log() { echo "$(date '+%F %T') $*" >> "$LOG"; }

# --- tek kopya ---
mkdir -p "$(dirname "$KILIT")"
exec 9>"$KILIT"
if ! flock -n 9; then echo "Zaten çalışıyor."; exit 0; fi

command -v adb >/dev/null || { echo "adb yok: pkg install android-tools"; exit 1; }
termux-wake-lock 2>/dev/null

sh_adb() { adb -s "$CIHAZ" shell "$@" 2>/dev/null; }

baglan() {
  adb devices 2>/dev/null | grep -q "^$CIHAZ[[:space:]]*device" && return 0
  adb connect "$CIHAZ" >/dev/null 2>&1
  adb devices 2>/dev/null | grep -q "^$CIHAZ[[:space:]]*device"
}

ekran_acik() {
  sh_adb dumpsys power | grep -qE 'mWakefulness=Awake|Display Power: state=ON'
}

# YouTube medya oturumlarından "durum|başlık" satırları üretir
youtube_durum() {
  sh_adb dumpsys media_session | awk '
    /package=/ { pkg = ($0 ~ /youtube/) ? 1 : 0 }
    pkg && /state=PlaybackState/ { match($0, /state=[0-9]+/); st = substr($0, RSTART+6, RLENGTH-6) }
    pkg && /description=/ { sub(/.*description=/, ""); print st "|" $0 }
  '
}

log "Başladı (aralık=${ARALIK}s, bekleme=${BEKLEME}s)"
onceki_ekran=0
acilis_zamani=0
bag_hata=0

while true; do
  if ! baglan; then
    bag_hata=$((bag_hata+1))
    [ $((bag_hata % 10)) -eq 1 ] && log "ADB bağlantısı yok ($CIHAZ) — Ağ/ADB hata ayıklama açık mı?"
    sleep "$ARALIK"; continue
  fi
  bag_hata=0

  if ekran_acik; then
    if [ "$onceki_ekran" = 0 ]; then acilis_zamani=$(date +%s); onceki_ekran=1; fi
    if [ $(( $(date +%s) - acilis_zamani )) -ge "$BEKLEME" ]; then
      eslesme=$(youtube_durum | grep -E '^3\|' | grep -iE "$ANAHTAR" | head -n1)
      if [ -n "$eslesme" ]; then
        log "Tespit: ${eslesme#3|} -> YouTube kapatılıyor, TV uyutuluyor"
        sh_adb input keyevent KEYCODE_MEDIA_PAUSE
        sh_adb am force-stop com.google.android.youtube.tv
        sh_adb am force-stop com.google.android.youtube
        sleep 1
        sh_adb input keyevent KEYCODE_SLEEP
        onceki_ekran=0
      fi
    fi
  else
    onceki_ekran=0
  fi

  sleep "$ARALIK"
done
