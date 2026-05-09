#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
GO_AGENT_DIR="$ROOT_DIR/print-agent-go"
DIST_DIR="${DIST_DIR:-$ROOT_DIR/dist/go-agent-macos}"
APP_NAME="${APP_NAME:-Go Print Agent}"
BIN_NAME="${BIN_NAME:-print-agent}"
APP_BUNDLE="$DIST_DIR/$APP_NAME.app"
DMG_PATH="$DIST_DIR/go-print-agent-macos.dmg"
ICON_SOURCE="${ICON_SOURCE:-$ROOT_DIR/print-agent-tauri/src-tauri/icons/icon.icns}"

detect_version() {
  if [[ -n "${APP_VERSION:-}" ]]; then
    echo "$APP_VERSION"
    return
  fi
  if command -v git >/dev/null 2>&1; then
    if git -C "$ROOT_DIR" describe --tags --always --dirty >/dev/null 2>&1; then
      git -C "$ROOT_DIR" describe --tags --always --dirty
      return
    fi
  fi
  echo "0.1.0"
}

detect_build_number() {
  if [[ -n "${APP_BUILD_NUMBER:-}" ]]; then
    echo "$APP_BUILD_NUMBER"
    return
  fi
  if command -v git >/dev/null 2>&1; then
    if git -C "$ROOT_DIR" rev-list --count HEAD >/dev/null 2>&1; then
      git -C "$ROOT_DIR" rev-list --count HEAD
      return
    fi
  fi
  echo "1"
}

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "missing command: $1" >&2
    exit 1
  }
}

echo "==> checking toolchain"
require_cmd go
require_cmd hdiutil
APP_VERSION="$(detect_version)"
APP_BUILD_NUMBER="$(detect_build_number)"
ICON_PLIST_BLOCK=""
ICON_FILE_NAME=""

if [[ -f "$ICON_SOURCE" ]]; then
  ICON_FILE_NAME="$(basename "$ICON_SOURCE")"
  ICON_PLIST_BLOCK="    <key>CFBundleIconFile</key>
    <string>${ICON_FILE_NAME}</string>"
fi

echo "==> preparing app bundle"
rm -rf "$APP_BUNDLE"
mkdir -p "$APP_BUNDLE/Contents/MacOS" "$APP_BUNDLE/Contents/Resources"

cat > "$APP_BUNDLE/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
  <dict>
    <key>CFBundleDevelopmentRegion</key>
    <string>en</string>
    <key>CFBundleExecutable</key>
    <string>${BIN_NAME}</string>
    <key>CFBundleIdentifier</key>
    <string>org.example.go-print-agent</string>
    <key>CFBundleInfoDictionaryVersion</key>
    <string>6.0</string>
    <key>CFBundleName</key>
    <string>${APP_NAME}</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>${APP_VERSION}</string>
    <key>CFBundleVersion</key>
    <string>${APP_BUILD_NUMBER}</string>
    <key>LSMinimumSystemVersion</key>
    <string>11.0</string>
${ICON_PLIST_BLOCK}
  </dict>
</plist>
EOF

if [[ -n "$ICON_FILE_NAME" ]]; then
  echo "==> copying icon from $ICON_SOURCE"
  cp "$ICON_SOURCE" "$APP_BUNDLE/Contents/Resources/$ICON_FILE_NAME"
else
  echo "==> icon not found at $ICON_SOURCE, skip icon embedding"
fi

echo "==> building Go binary for macOS"
(
  cd "$GO_AGENT_DIR"
  CGO_ENABLED=1 GOOS=darwin GOARCH=arm64 go build -o "$APP_BUNDLE/Contents/MacOS/$BIN_NAME" .
)
chmod +x "$APP_BUNDLE/Contents/MacOS/$BIN_NAME"

STAGING_DIR="$(mktemp -d)"
trap 'rm -rf "$STAGING_DIR"' EXIT

echo "==> creating dmg staging layout with /Applications shortcut"
cp -R "$APP_BUNDLE" "$STAGING_DIR/"
ln -s /Applications "$STAGING_DIR/Applications"

echo "==> creating dmg"
mkdir -p "$DIST_DIR"
rm -f "$DMG_PATH"
hdiutil create \
  -volname "${APP_NAME} Installer" \
  -srcfolder "$STAGING_DIR" \
  -ov \
  -format UDZO \
  "$DMG_PATH"

echo "version: $APP_VERSION ($APP_BUILD_NUMBER)"
echo "done: $DMG_PATH"
