#!/data/data/com.termux/files/usr/bin/bash
# Uğur Böceği bekçisi kurulumu (TV stick'teki Termux'ta çalıştır)
set -e
REPO_RAW="https://raw.githubusercontent.com/yuzay26-del/ASTermux/ugurbocegi/ugurbocegi"
HEDEF="$HOME/.local/bin/ugurbocegi_bekci.sh"

echo "== 1/4 Paketler"
pkg install -y android-tools util-linux curl >/dev/null

echo "== 2/4 Script indiriliyor"
mkdir -p "$(dirname "$HEDEF")"
curl -fsSL "$REPO_RAW/ugurbocegi_bekci.sh" -o "$HEDEF"
chmod +x "$HEDEF"

echo "== 3/4 ADB bağlantısı (TV ekranında izin penceresi çıkarsa 'Her zaman izin ver' seç)"
adb connect 127.0.0.1:5555 || true
sleep 3
if ! adb devices | grep -q "127.0.0.1:5555[[:space:]]*device"; then
  echo "!! ADB bağlanamadı. TV'de: Ayarlar > Cihaz tercihleri > Geliştirici seçenekleri > 'Ağ hata ayıklama' / 'ADB hata ayıklama' AÇ"
  echo "   Sonra bu kurulumu tekrar çalıştır."
  exit 1
fi
echo "ADB tamam."

echo "== 4/4 Otomatik başlatma"
mkdir -p "$HOME/.termux/boot"
cat > "$HOME/.termux/boot/ugurbocegi.sh" <<EOF
#!/data/data/com.termux/files/usr/bin/bash
nohup "$HEDEF" >/dev/null 2>&1 &
EOF
chmod +x "$HOME/.termux/boot/ugurbocegi.sh"
grep -q ugurbocegi_bekci "$HOME/.bashrc" 2>/dev/null || \
  echo "pgrep -f ugurbocegi_bekci >/dev/null || nohup \"$HEDEF\" >/dev/null 2>&1 &" >> "$HOME/.bashrc"

nohup "$HEDEF" >/dev/null 2>&1 &
sleep 2
echo "✔ Kuruldu ve çalışıyor. Log: tail -f ~/ugurbocegi.log"
echo "  Aralığı 5 dk yapmak için: ARALIK=300 — dosyanın başındaki ARALIK satırını değiştir."
