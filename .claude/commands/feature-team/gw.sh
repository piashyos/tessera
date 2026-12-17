#!/usr/bin/env bash
# Gradle для команды сессий Tessera.
#   gw.sh <аргументы gradle>      например: gw.sh :app:testDebugUnitTest --tests 'app.tessera.data.*'
#
# 1. Одна сборка на worktree за раз. Модуль один (:app), две роли с ./gradlew в одном
#    worktree дерутся за build/. Блокировка — папка (mkdir атомарен, flock на macOS нет);
#    хозяин умер — блокировка снимается.
# 2. Канарейка тестов. «BUILD SUCCESSFUL» не засчитывается: после прогона печатаются числа
#    из JUnit XML, записанных ЭТИМ запуском. Тестовая задача была, а свежих XML нет —
#    тесты не прогонялись (UP-TO-DATE/кэш), нужен --rerun.
set -uo pipefail

ROOT="$(git rev-parse --show-toplevel)"
LOCK="$ROOT/build/.gw.lock"
mkdir -p "$ROOT/build"

announced=0
until mkdir "$LOCK" 2>/dev/null; do
  pid="$(cat "$LOCK/pid" 2>/dev/null || true)"
  if [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then rm -rf "$LOCK"; continue; fi
  if [ "$announced" -eq 0 ]; then
    echo ">> gw: жду чужой Gradle (pid ${pid:-?}: $(cat "$LOCK/cmd" 2>/dev/null))" >&2
    announced=1
  fi
  sleep 5
done
trap 'rm -rf "$LOCK"' EXIT
echo $$ > "$LOCK/pid"
echo "$*" > "$LOCK/cmd"

start="$(date +%s)"
"$ROOT/gradlew" -p "$ROOT" --console=plain "$@"
code=$?

# Только задачи, которые реально гоняют тесты (compileDebugUnitTestKotlin / assembleDebugAndroidTest XML не пишут).
case "$*" in
  *testDebugUnitTest*|*connectedDebugAndroidTest*|*Roborazzi*) ;;
  *) exit "$code" ;;
esac

python3 - "$ROOT/app/build" "$start" "$code" <<'PY'
import glob, os, sys, xml.etree.ElementTree as ET
build, start, code = sys.argv[1], float(sys.argv[2]), sys.argv[3]
files = [f for f in glob.glob(f"{build}/**/TEST-*.xml", recursive=True) if os.path.getmtime(f) >= start]
if not files:
    why = "сборка или фильтр --tests упали до тестов — смотри вывод выше" if code != "0" else "UP-TO-DATE/кэш — повтори с --rerun"
    print(f">> gw КАНАРЕЙКА: свежих JUnit XML нет, тесты НЕ прогонялись ({why}).")
    sys.exit()
tests = fail = err = skip = 0
suites = []
for path in files:
    root = ET.parse(path).getroot()
    for s in [root] if root.tag == "testsuite" else root.iter("testsuite"):
        n = int(s.get("tests", 0))
        tests += n; fail += int(s.get("failures", 0)); err += int(s.get("errors", 0)); skip += int(s.get("skipped", 0))
        suites.append(f"{s.get('name', '?').rsplit('.', 1)[-1]}({n})")
print(f">> gw тесты: всего {tests}, упало {fail}, ошибок {err}, пропущено {skip}; классов {len(suites)}")
print(">> gw классы: " + ", ".join(sorted(suites)))
if tests == 0:
    print(">> gw КАНАРЕЙКА: 0 тестов — фильтр ничего не выбрал, прогон не засчитывается.")
PY
exit "$code"
