#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APK_PATH="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
CAPTURE_DIR="$ROOT_DIR/.local_capture"

cmd="${1:-help}"

case "$cmd" in
  devices)
    adb devices -l
    ;;
  install)
    if [[ ! -f "$APK_PATH" ]]; then
      echo "APK not found at $APK_PATH. Run Gradle assembleDebug first."
      exit 1
    fi
    adb install -r "$APK_PATH"
    echo "Installed LiquidEars debug APK successfully."
    ;;
  pull-vivo-apk)
    mkdir -p "$CAPTURE_DIR/vivo-apk"
    paths="$(adb shell pm path com.vivo.vivotws 2>/dev/null | tr -d '\r' | sed 's/^package://')"
    if [[ -z "$paths" ]]; then
      echo "Package com.vivo.vivotws not found on device. Searching vivo/tws packages..."
      adb shell pm list packages | tr -d '\r' | grep -iE 'vivo|tws|ear|headset|pod' || true
      exit 1
    fi
    idx=0
    while IFS= read -r p; do
      [[ -z "$p" ]] && continue
      idx=$((idx + 1))
      base="$(basename "$p")"
      adb pull "$p" "$CAPTURE_DIR/vivo-apk/${idx}_${base}"
    done <<< "$paths"
    ls -lh "$CAPTURE_DIR/vivo-apk"
    ;;
  pull-hci)
    mkdir -p "$CAPTURE_DIR/hci"
    ts="$(date +%Y%m%d_%H%M%S)"
    out="$CAPTURE_DIR/hci/bugreport_${ts}.zip"
    echo "Generating bugreport (includes btsnoop_hci.log on modern Android) -> $out"
    adb bugreport "$out"
    echo "Saved: $out"
    ;;
  logcat)
    adb logcat -s LiquidEars:* AndroidRuntime:E
    ;;
  *)
    cat <<'EOF'
Usage: ./scripts/adb_tonight.sh <command>
  devices        Check connected wireless/USB ADB devices
  install        Install app-debug.apk onto connected Android phone
  pull-vivo-apk  Pull com.vivo.vivotws APK(s) into .local_capture/vivo-apk
  pull-hci       Capture Android bugreport (with Bluetooth HCI snoop log) into .local_capture/hci
  logcat         Stream LiquidEars runtime logs
EOF
    ;;
esac
