#!/usr/bin/env bash
set -euo pipefail
[ $# -eq 2 ] || { echo "journal.sh <папка прогона> <тег>  <<'EOF' … EOF" >&2; exit 2; }
[ -d "$1" ] || { echo "!! нет папки прогона $1" >&2; exit 2; }
printf -- '- %s [%s] %s\n' "$(date '+%F %H:%M')" "$2" "$(cat)" >> "$1/journal.md"
tail -n 1 "$1/journal.md"
