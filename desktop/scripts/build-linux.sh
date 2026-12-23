#!/usr/bin/env bash
set -euo pipefail

# Local one-command Linux build script for GoodTunnel Desktop (.AppImage / .deb / .rpm)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DESKTOP_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$DESKTOP_DIR/.." && pwd)"

HOST_TRIPLE="$(rustc -vV | awk '/^host:/ {print $2}')"
echo "==> Hedef mimari: $HOST_TRIPLE"

echo "==> Native C ikilileri derleniyor (ciadpi & hev-socks5-tunnel)..."
make -C "$REPO_ROOT/native/byedpi" clean || true
make -C "$REPO_ROOT/native/byedpi" -j"$(nproc)"

make -C "$REPO_ROOT/native/hev-socks5-tunnel" clean || true
make -C "$REPO_ROOT/native/hev-socks5-tunnel" -j"$(nproc)"

BIN_DIR="$DESKTOP_DIR/src-tauri/binaries"
mkdir -p "$BIN_DIR"
cp "$REPO_ROOT/native/byedpi/ciadpi" "$BIN_DIR/ciadpi-$HOST_TRIPLE"
cp "$REPO_ROOT/native/hev-socks5-tunnel/bin/hev-socks5-tunnel" "$BIN_DIR/hev-socks5-tunnel-$HOST_TRIPLE"
chmod +x "$BIN_DIR/ciadpi-$HOST_TRIPLE" "$BIN_DIR/hev-socks5-tunnel-$HOST_TRIPLE"
chmod +x "$DESKTOP_DIR/scripts/goodtunnel-tun-helper.sh"

echo "==> Rust birim testleri calistiriliyor..."
cargo test --manifest-path "$DESKTOP_DIR/src-tauri/Cargo.toml"

echo "==> On yuz bagimliliklari ve derleme..."
cd "$DESKTOP_DIR"
if [[ -f package-lock.json ]]; then
  npm ci
else
  npm install
fi
npm run build

echo "==> Tauri Linux paketleri olusturuluyor (.AppImage, .deb, .rpm)..."
NO_STRIP=true npx tauri build --config src-tauri/tauri.linux.conf.json

echo "==> Tamamlandi! Ciktilar: $DESKTOP_DIR/src-tauri/target/release/bundle/"
