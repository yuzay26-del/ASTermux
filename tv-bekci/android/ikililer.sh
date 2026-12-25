#!/usr/bin/env bash
# sing-box ve cloudflared'ı Termux kurulu 32 bit ARM cihazdan APK'ya kopyalar (git'e girmez).
#   HEDEF=u0_a7@<tv-ip> ANAHTAR=~/.ssh/<anahtar> bash ikililer.sh
set -euo pipefail
: "${HEDEF:?HEDEF=kullanici@tv-ip gerekli}" "${ANAHTAR:?ANAHTAR=ssh anahtarı gerekli}"
D="$(cd "$(dirname "$0")" && pwd)/app/src/main/jniLibs/armeabi-v7a"; mkdir -p "$D"
B=/data/data/com.termux/files/usr/bin
scp -i "$ANAHTAR" -P 8022 "$HEDEF:$B/sing-box" "$D/libsingbox.so"
scp -i "$ANAHTAR" -P 8022 "$HEDEF:$B/cloudflared" "$D/libcloudflared.so"
sha256sum "$D"/*.so
# Denenen: sing-box 1.14.4   290aa56a2e8d8032d7a113f24be6049867d615c29a3be8f9643be931a59c344f
#          cloudflared 2026.11.2 072c52105ce0ad2f84a40dec4e378844099ef682646c262554733e59f17c6aea
