#!/usr/bin/env bash
set -uo pipefail
input=$(cat)
transcript=$(printf '%s' "$input" | jq -r '.transcript_path // empty' 2>/dev/null)
source=$(printf '%s' "$input" | jq -r '.source // empty' 2>/dev/null)
[ -f "$transcript" ] || exit 0
active=()
while IFS= read -r p; do
  [ -f "$p" ] && ! grep -qE '^- Шаг: закрыт' "$p" && active+=("$p")
done < <(grep -oE '"file_path":"/[^"]*/\.claude/local/[^"/]+/state\.md"' "$transcript" \
  | sed -E 's/^"file_path":"(.*)"$/\1/' \
  | awk '{ last[$0] = NR } END { for (p in last) print last[p] "\t" p }' \
  | sort -rn | cut -f2-)
[ ${#active[@]} -gt 0 ] || exit 0
state=${active[0]}
run=$(dirname "$state")
cmddir="$(cd "$(dirname "$0")/.." && pwd)"
repo="$(cd "$cmddir/../.." && pwd)"
named=$(grep -m1 -oE '^- Команда: [^ ]+\.md' "$state" 2>/dev/null | sed -E 's/^- Команда: //')
if [ -n "$named" ] && [ -f "$repo/$named" ]; then
  rules="$repo/$named"
else
  rules="$cmddir/feature-team.md"
fi
{
  cat <<EOF
ОРКЕСТРАТОР ($(basename "$rules" .md), ${source:-?}): ты ведёшь прогон $run. Контекст сжат или сессия перезапущена.
Источник правды — файлы прогона, не summary и не память. До любого действия, по порядку:
1. Read $run/state.md и $run/journal.md целиком: ниже их копия, она может быть обрезана.
2. Read $rules — правила команды: после сжатия их в контексте может не быть.
3. Реестр сессий, план (чекбоксы срезов) и report-файлы из «Ждём» — по путям из «Где что»; ls $run; claude agents --json.
4. Monitor: после resume он не жив, после compact — сверь время взвода в «Сейчас» (таймаут 30 мин). Есть сессии в работе — взведи.
Потом продолжай с «Дальше». UUID, пути, числа и слова пользователя бери только из файлов.
EOF
  if [ ${#active[@]} -gt 1 ]; then
    printf 'Эта сессия ведёт ещё прогоны — восстанови и их тем же порядком:\n'
    printf -- '- %s\n' "${active[@]:1}"
  fi
  printf '\n'
  cat "$state"
  printf '\n## Журнал — последние 20 записей, новые сверху (%s/journal.md)\n' "$run"
  tail -n 20 "$run/journal.md" 2>/dev/null | tail -r
} | head -c 9800
