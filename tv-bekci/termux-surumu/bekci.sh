#!/data/data/com.termux/files/usr/bin/bash
# TV Bekçi — arka plan bekçisi (Android TV stick, Termux, root gerekmez)
#  - panel.py'deki haftalık saat sınırı dışında TV'yi uyutur
#  - YouTube'da yasaklı başlık OYNARKEN YouTube'u kapatıp TV'yi uyutur
# Döngü koruması: sadece oynatılan (state=3) videoya tepki, ekran açılınca BEKLEME sn dokunmama,
# YouTube force-stop (TV açılınca bölüm devam etmez), tek kopya kilidi.

DIZIN="$(cd "$(dirname "$(readlink -f "$0")")" && pwd)"
PANEL="$DIZIN/panel.py"
CIHAZ="${CIHAZ:-127.0.0.1:5555}"
TUR="${TUR:-30}"            # saat sınırı kontrolü (sn)
BEKLEME="${BEKLEME:-20}"    # ekran açıldıktan sonra dokunulmayan süre (sn)
LOG="$HOME/tv-bekci/bekci.log"
KILIT="${TMPDIR:-$PREFIX/tmp}/tv-bekci.lock"

mkdir -p "$(dirname "$LOG")" "$(dirname "$KILIT")"
log() { echo "$(date '+%F %T') $*" >> "$LOG"; }

exec 9>"$KILIT"
flock -n 9 || { echo "TV Bekçi zaten çalışıyor."; exit 0; }

command -v adb >/dev/null || { echo "adb yok: pkg install android-tools"; exit 1; }
command -v termux-wake-lock >/dev/null && termux-wake-lock 2>/dev/null

sh_adb() { adb -s "$CIHAZ" shell "$@" 2>/dev/null; }

baglan() {
  adb devices 2>/dev/null | grep -q "^$CIHAZ[[:space:]]*device" && return 0
  adb connect "$CIHAZ" >/dev/null 2>&1
  adb devices 2>/dev/null | grep -q "^$CIHAZ[[:space:]]*device"
}

ekran_acik() { sh_adb dumpsys power | grep -qE 'mWakefulness=Awake|Display Power: state=ON'; }

# YouTube medya oturumları -> "durum|başlık"
youtube_durum() {
  sh_adb dumpsys media_session | awk '
    /package=/ { yt = ($0 ~ /youtube/) ? 1 : 0 }
    yt && /state=PlaybackState/ { match($0, /state=[0-9]+/); st = substr($0, RSTART+6, RLENGTH-6) }
    yt && /description=/ { sub(/.*description=/, ""); print st "|" $0 }'
}

kapat() {
  log "$1 -> TV uyutuldu"
  sh_adb input keyevent KEYCODE_MEDIA_PAUSE
  sh_adb am force-stop com.google.android.youtube.tv
  sh_adb am force-stop com.google.android.youtube
  sleep 1
  sh_adb input keyevent KEYCODE_SLEEP
  onceki_ekran=0
}

log "Bekçi başladı"
onceki_ekran=0; acilis=0; bag_hata=0; son_filtre=0; aralik=300

while true; do
  engel=0; filtre=1
  eval "$(python "$PANEL" --durum 2>/dev/null | grep -E '^engel=[01] aralik=[0-9]+ filtre=[01]$')"

  if ! baglan; then
    bag_hata=$((bag_hata+1))
    [ $((bag_hata % 20)) -eq 1 ] && log "ADB bağlantısı yok ($CIHAZ) — 'tvbekci' menüsünden ADB testini çalıştır"
    sleep "$TUR"; continue
  fi
  [ "$bag_hata" -ge 1 ] && log "ADB bağlantısı geri geldi"
  bag_hata=0

  if ekran_acik; then
    [ "$onceki_ekran" = 0 ] && { acilis=$(date +%s); onceki_ekran=1; }
    simdi=$(date +%s)
    if [ $((simdi - acilis)) -ge "$BEKLEME" ]; then
      if [ "$engel" = 1 ]; then
        kapat "Saat sınırı dışında"
      elif [ "$filtre" = 1 ] && [ $((simdi - son_filtre)) -ge "$aralik" ]; then
        son_filtre=$simdi
        baslik=$(youtube_durum | python "$PANEL" --eslesme 2>/dev/null)
        [ -n "$baslik" ] && kapat "Yasaklı içerik: $baslik"
      fi
    fi
  else
    onceki_ekran=0
  fi
  sleep "$TUR"
done
