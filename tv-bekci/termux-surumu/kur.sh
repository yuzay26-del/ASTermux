#!/data/data/com.termux/files/usr/bin/bash
# TV Bekçi kurulum / güncelleme — Android TV stick'teki Termux'ta çalıştır:
#   curl -fsSL https://raw.githubusercontent.com/yuzay26-del/tv-bekci/main/termux-surumu/kur.sh | bash
set -e
REPO="${TVBEKCI_REPO:-yuzay26-del/tv-bekci}"
DAL="${TVBEKCI_DAL:-main}"
HAM="https://raw.githubusercontent.com/$REPO/$DAL/termux-surumu"
DIZIN="$HOME/tv-bekci"
DOSYALAR="bekci.sh panel.py tvbekci"

Y=$'\e[1;32m'; S=$'\e[1;33m'; K=$'\e[1;31m'; B=$'\e[1m'; N=$'\e[0m'
adim() { echo; echo "${B}[$1/5] $2${N}"; }

[ -n "$PREFIX" ] && [ -d "$PREFIX/bin" ] || { echo "${K}Bu betik Termux içinde çalışmalı.${N}"; exit 1; }

adim 1 "Paketler kuruluyor"
pkg install -y android-tools python curl iproute2 util-linux procps >/dev/null 2>&1 || {
  echo "${S}pkg hatası — depolar güncelleniyor${N}"; pkg update -y && pkg install -y android-tools python curl iproute2 util-linux procps; }
echo "${Y}✔${N} android-tools, python, curl"

adim 2 "Dosyalar indiriliyor"
mkdir -p "$DIZIN"
KAYNAK=""
[ -n "${BASH_SOURCE[0]:-}" ] && [ -f "${BASH_SOURCE[0]}" ] && KAYNAK="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
for f in $DOSYALAR; do
  if [ -n "$KAYNAK" ] && [ -f "$KAYNAK/$f" ] && [ "$KAYNAK" != "$DIZIN" ]; then cp "$KAYNAK/$f" "$DIZIN/$f"   # git clone ile kurulum
  else curl -fsSL "$HAM/$f" -o "$DIZIN/$f.yeni" && mv "$DIZIN/$f.yeni" "$DIZIN/$f"; fi
done
chmod +x "$DIZIN/bekci.sh" "$DIZIN/tvbekci"
ln -sf "$DIZIN/tvbekci" "$PREFIX/bin/tvbekci"
echo "${Y}✔${N} $DIZIN"

# Eski 'Uğur Böceği bekçisi' sürümünden geçiş
if [ -f "$HOME/.termux/boot/ugurbocegi.sh" ] || pgrep -f ugurbocegi_bekci >/dev/null 2>&1; then
  pkill -f ugurbocegi_bekci 2>/dev/null || true
  pkill -f "ugurbocegi/panel.py" 2>/dev/null || pkill -f ".local/bin/panel.py" 2>/dev/null || true
  rm -f "$HOME/.termux/boot/ugurbocegi.sh"
  sed -i '/ugurbocegi/d' "$HOME/.bashrc" 2>/dev/null || true
  if [ -f "$HOME/.config/ugurbocegi/ayar.json" ] && [ ! -f "$HOME/.config/tv-bekci/ayar.json" ]; then
    mkdir -p "$HOME/.config/tv-bekci"
    cp "$HOME/.config/ugurbocegi/ayar.json" "$HOME/.config/tv-bekci/ayar.json"
  fi
  echo "${Y}✔${N} Eski Uğur Böceği bekçisi kaldırıldı (ayarlar taşındı)"
fi

adim 3 "TV'ye ADB bağlantısı"
echo "  TV ekranında izin penceresi çıkarsa: 'Her zaman izin ver' → İzin ver"
if ! "$DIZIN/tvbekci" adb-test; then
  echo "${S}ADB şimdilik yok — kurulum devam ediyor. TV'de ayarı açınca: tvbekci adb-test${N}"
fi

adim 4 "Otomatik başlatma"
mkdir -p "$HOME/.termux/boot"
cat > "$HOME/.termux/boot/tv-bekci.sh" <<EOF
#!/data/data/com.termux/files/usr/bin/bash
termux-wake-lock 2>/dev/null
"$PREFIX/bin/tvbekci" baslat --sessiz
EOF
chmod +x "$HOME/.termux/boot/tv-bekci.sh"
grep -q "tvbekci baslat" "$HOME/.bashrc" 2>/dev/null || echo 'tvbekci baslat --sessiz >/dev/null 2>&1' >> "$HOME/.bashrc"
if ! pm list packages 2>/dev/null | grep -q com.termux.boot && [ ! -d /data/data/com.termux.boot ]; then
  echo "${S}! Termux:Boot uygulaması bulunamadı — stick yeniden başlayınca bekçinin kendiliğinden açılması için F-Droid'den kur ve bir kez aç.${N}"
fi
echo "${Y}✔${N} Açılışta başlayacak"

adim 5 "Başlatılıyor"
pkill -f "$DIZIN/bekci.sh" 2>/dev/null || true
pkill -f "python $DIZIN/panel.py\$" 2>/dev/null || true
sleep 1
"$PREFIX/bin/tvbekci" baslat --sessiz
sleep 2
"$PREFIX/bin/tvbekci" durum
echo "${B}Kurulum tamam.${N}"
echo "  Telefonda panel:  $("$PREFIX/bin/tvbekci" panel | head -n1)"
"$PREFIX/bin/tvbekci" pin
echo "  Menü için:        ${B}tvbekci${N}"
