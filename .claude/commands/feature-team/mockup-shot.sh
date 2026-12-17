#!/usr/bin/env bash
# Рендер кадра макета design/mockups/screens/*.html в PNG 1125×2436 (375×812 @3x) — ровно кадр .phone,
# без рамки телефона и полей страницы. Пара к эмулятору с `wm size 1125x2436 && wm density 480`.
#   mockup-shot.sh <screens/кадр.html> <out.png> [dark]     dark — подменить data-theme на dark
set -euo pipefail
SRC="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
OUT="$2"
TMP="$(mktemp -t mockup).html"
trap 'rm -f "$TMP"' EXIT
STYLE='<style>body.standalone{display:block;min-height:0;padding:0}.phone{position:fixed!important;left:0!important;top:0!important;margin:0!important;border-radius:0!important;box-shadow:none!important}</style>'
sed -e "s#<head>#<head><base href=\"file://$(dirname "$SRC")/\">$STYLE#" \
    -e "${3:+s#data-theme=\"light\"#data-theme=\"dark\"#}" "$SRC" > "$TMP"
"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless --hide-scrollbars \
  --window-size=375,812 --force-device-scale-factor=3 --screenshot="$(cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT")" \
  "file://$TMP" 2>/dev/null
echo ">> $OUT"
