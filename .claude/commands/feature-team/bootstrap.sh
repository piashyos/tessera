#!/usr/bin/env bash
# Прогрев worktree Tessera для команды сессий. Запуск из корня нового worktree:
#   .../bootstrap.sh [<основной чекаут>]     (по умолчанию — чекаут, которому принадлежит .git)
#
# 1. Гитигнорные файлы из основного чекаута: без google-services.json не собирается
#    (плагин google-services), без local.properties нет sdk.dir.
# 2. Файлы команды (.claude/commands|agents|rules), пока не закоммичены, — симлинками
#    на основной чекаут.
# 3. Индекс codebase-memory и базовая компиляция: роль должна стартовать с зелёной базы.
set -uo pipefail

WS="$(git rev-parse --show-toplevel)"
BASE="${1:-$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")}"
echo ">> bootstrap: $WS (база $BASE)"
[ "$WS" = "$BASE" ] && { echo "!! это основной чекаут, прогрев не нужен"; exit 0; }

for f in app/google-services.json local.properties keystore.properties .claude/settings.local.json; do
  if [ -e "$BASE/$f" ] && [ ! -e "$WS/$f" ]; then
    mkdir -p "$WS/$(dirname "$f")" && cp "$BASE/$f" "$WS/$f" && echo "   + $f"
  fi
done

# info/exclude общий для всех worktree — симлинки туда не пишем, иначе файлы команды пропадут
# из git status основного чекаута. Защита от застейдживания — правило «только явные пути в git add».
for d in .claude/commands .claude/agents .claude/rules; do
  if [ -d "$BASE/$d" ] && [ ! -e "$WS/$d" ]; then
    ln -s "$BASE/$d" "$WS/$d" && echo "   ~ $d → основной чекаут"
  fi
done

echo ">> codebase-memory index"
codebase-memory-mcp cli index_repository --repo-path "$WS" 2>&1 | tail -2 \
  || echo "!! индекс не построился — роли будут без графа"

echo ">> базовая компиляция"
"$(dirname "$0")/gw.sh" :app:compileDebugKotlin -q && echo ">> bootstrap done" \
  || echo "!! база не компилируется — разберись до раздачи срезов"
