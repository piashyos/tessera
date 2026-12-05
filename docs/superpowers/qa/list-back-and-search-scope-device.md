# QA на устройстве: back из раздела во «Все заметки», фильтры поиска только внутри поиска

Дата: 2026-12-04. Ветка `feature/list-back-and-search-scope`, код фичи — незакоммиченный дифф поверх `d8e45f7`.
Спека: `docs/superpowers/specs/2026-12-04-list-back-and-search-scope-design.md` (B1–B6, S1–S7).

## Устройство и сборка

- `emulator-5580`, AVD `Pixel_9_Pro`, API 36, навигация жестами (`navigation_mode = 2`), аппаратная клавиатура.
  Load average машины на старте — 110–126 (замер один).
- Исходное состояние (записано до начала, `.claude/local/list-back-and-search-scope-ref/qa/device-initial.txt`):
  1280x2856, density 480, `font_scale 1.0`, системная тема светлая, `app.tessera` не установлен.
- Засчитанная сборка: `app-debug.apk` от **22:51:02**, собрана тем же `connectedDebugAndroidTest`, что дал зачётный прогон.
  Снимок трёх прод-файлов снят в 22:50:55: роль feature уже остановлена (реестр сессий, 22:49), сборка ещё не началась.
  В конце сессии `cmp` с этим снимком совпал. `compileDebugKotlin` в этой сборке был `UP-TO-DATE`, а Gradle сверяет
  хеш содержимого входов, значит классы собраны из этих же файлов. md5 на конец сессии:
  `NotesListScreen.kt` `a12dfd26f46cefc8bb335520afdc11d2`, `NotesListViewModel.kt` `623099f78fac1965872f4fc8adca7da5`,
  `NotesNavGraph.kt` `985ac3297aae1e880d88bf3f39e06cab`.
- Первые прогоны (smoke в 22:22, класс в 22:29–22:44, APK от 22:27:41) **не засчитаны**. В это время роль feature
  временно ломала прод-код в том же worktree, проверяя свои тесты: `NotesListScreen.kt` (откат в 22:26:54) и
  `NotesListViewModel.kt` (откат в 22:45:34). Оба окна пересекаются с той сборкой. Поэтому после остановки feature всё
  пересобрано из чистого дерева и пройдено заново: instrumented-класс и вся ручная часть.

## 1. Instrumented: `SectionBackAppTest`

`app/src/androidTest/java/app/tessera/ui/notes/SectionBackAppTest.kt`. Настоящее приложение (MainActivity + Hilt),
харнесс `AppearanceAppTest` без Compose test rule. Касания и клавиша BACK уходят в систему настоящими событиями,
экран читается из семантики всех окон процесса, выделенный пункт дроуэра — по пикселям (Tessera) или по `selected` (classic).

Сид: заметки «Plain», «Work plan», «Work urgent» (#urgent), «Home urgent» (#urgent), «Draft idea» во вложенной папке
Drafts ⊂ Work; закреплённая, в архиве, в корзине, «общая» (`shareState = SHARED`).

Прогон: `ANDROID_SERIAL=emulator-5580 .claude/commands/feature-team/gw.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.tessera.ui.notes.SectionBackAppTest`
→ `>> gw тесты: всего 10, упало 0, ошибок 0, пропущено 0; классов 1` (BUILD SUCCESSFUL in 11m 46s).

| Тест | Инвариант | Время, с | Итог | Упал бы на базе `d8e45f7` |
| --- | --- | --- | --- | --- |
| `backFromEverySectionGoesToAllNotesTessera` | B1.5, B2, B4: Pinned, Archive, Trash, Shared, Work, Drafts (вложенная) → BACK → «All Notes» в заголовке, видна «Plain», Activity RESUMED; в дроуэре отмечен только «All Notes»; BACK при открытом дроуэре закрывает дроуэр, список остаётся | 125.8 | ok | да: на Pinned `back from Pinned: All Notes: not within 8000 ms`. На базе в разделе нет обработчика (`NotesListScreen.kt:374`, `:382` — только выделение и поиск), back уходит в систему, Activity завершается |
| `backFromEverySectionGoesToAllNotesClassic` (dark) | то же в classic; «Все заметки» — пилюля «Search notes», отметка дроуэра — `selected` | 106.4 | ok | да, то же |
| `backFromEmptySectionsGoesToAllNotes` | B2: пустые Pinned, Archive, Trash и папка без заметок (`NotesListState.Empty`) → BACK → «All Notes», отметка дроуэра | 66.9 | ok | да: `back from the empty Pinned: All Notes` |
| `backInAllNotesLeavesTheApp` | B1.6: во «Всех заметках» BACK — приложение уходит (в логе `stage PAUSED, finishing true`) | 16.2 | ok | нет, контроль: поведение не менялось |
| `searchTagAndFolderEndWithTheSearchFromAllNotesTessera` | S2, S7: поиск из «Всех заметок», тег #urgent и папка Home → результаты только «Home urgent» → BACK → «All Notes», видны «Plain», «Work plan», «Home urgent»; дроуэр отмечает «All Notes»; дроуэр → «All Notes» без фильтра тега; дроуэр → Work — видна и «Work plan» без тега | 70.9 | ok | да: `after the search: All Notes with every note`. На базе `collapseSearch()` (VM:231–235) сбрасывает только запрос и период, папка Home и тег остаются |
| `searchTagAndFolderEndWithTheSearchFromAllNotesClassic` | то же в classic | 56.8 | ok | да, то же |
| `searchFromAFolderReturnsToThatFolder` | S2: поиск из Work, тег + папка Home → BACK → снова Work, видны «Work plan» и «Work urgent», нет «Home urgent»; следующий BACK → «All Notes» | 51.4 | ok | да: `after the search: back in Work, untagged notes too` |
| `searchFromTheTrashReturnsToTheTrash` | S2: поиск из корзины, папка Home → BACK → снова Trash; следующий BACK → «All Notes» | 46.4 | ok | да: `after the search: back in Trash`. Пикер папки вызывает `selectFolder`, тот гасит `showTrash`, а закрытие поиска его не возвращает |
| `selectionMadeInTheSearchEndsWithTheSearch` | O6: в поиске тег → долгий тап по результату → «Select» → BACK → «All Notes» без «1 selected» | 43.6 | ok | да: `after the search: All Notes without a selection`. На базе остаются и тег, и выделение |
| `backTakesTheSelectionTheSearchAndTheDrawerFirstInAFolder` | B1 1–3: в Work BACK снимает выделение, потом закрывает поиск, потом дроуэр, каждый раз список остаётся в Work; следующий BACK → «All Notes» | 48.7 | ok | да, на последнем шаге: `the next back: All Notes` (приложение уходит) |

Итог по базе: 9 из 10 тестов упали бы, `backInAllNotesLeavesTheApp` прошёл бы (это контроль). Вывод сделан по коду
`git show HEAD:<файл>`. Прод-код и базовый APK не трогались: ветки `master`/`main` локально нет, база — `HEAD` (`d8e45f7`).

Скрины теста: `.claude/local/list-back-and-search-scope-ref/qa/instrumented/section-back-*.png` (до и после по каждому
разделу, дроуэр после back, поиск с фильтрами и после него). В именах `section-back-drawer-after-<раздел>.png` нет
дизайна, поэтому тесты Tessera, classic и пустых разделов пишут в одни и те же файлы, и остаётся последний записанный.
Отметку дроуэра в Tessera проверяет лог пикселей. В каждом замере отличается только «All Notes» (`#F5E1D6`),
остальные строки совпадают с листом (`#FFFFFF`). В classic её проверяет `selected` в семантике.

## 2–3. Руками через adb (APK 22:51:02)

Жест — настоящий системный back от левого края: `input swipe 1 1400 600 1400 250` в портрете. В двухпанельном
ландшафте — `input swipe 1 600 600 600 250`, выше клавиатуры (см. наблюдение Н2). Данные засеяны прогоном одного метода
теста через `am instrument`, БД настоящая (`notes.db`). Приложение запускалось интентом MAIN/LAUNCHER, как из лаунчера.
Скрины лежат в `.claude/local/list-back-and-search-scope-ref/qa/`.

| # | Сценарий | Ожидание | Факт | Скрин | Серьёзность | Статус |
| --- | --- | --- | --- | --- | --- | --- |
| M1 | Tessera, light: Pinned, Archive, Trash, Shared, Work, Drafts → жест от края | «All Notes», приложение на экране | 6/6: заголовок «All Notes», фокус `app.tessera/MainActivity` | `m-tessera-light-<раздел>-before/after.png` | — | ok |
| M2 | Tessera, light: «Все заметки» → жест | приложение уходит в фон | Tessera light: 8 из 9 жестов увели в лаунчер. Один раз (в 23:09:52, сразу после Drafts → All Notes) приложение осталось на экране. Шесть намеренных повторов ушли в лаунчер: три с Drafts, Pinned, Work и три точных повтора той последовательности | `m-tessera-light-allnotes-before/after.png` | мелочь | ok (Н1) |
| M3 | Tessera, light: Trash → HOME → запуск из лаунчера (задача поднята) → жест | снова Trash, жест → «All Notes» | после возврата «Trash», жест → «All Notes» | `m-tessera-light-home-return-trash-before/after.png` | — | ok |
| M4 | Tessera, light: Work → HOME → Recents → HOME → запуск → жест → жест | Work → «All Notes» → фон | Work → «All Notes» → лаунчер | — | — | ok |
| M5 | Tessera, dark: Pinned, Archive, Trash, Shared, Work → жест; потом жест во «Всех заметках» | «All Notes»; потом фон | 5/5 «All Notes»; затем лаунчер | `m-tessera-dark-*.png` | — | ok |
| M6 | Classic, dark: Pinned, Archive, Trash, Shared, Work, Drafts → жест; потом жест в корне | корень classic (пилюля «Search notes»); потом фон | 6/6 пилюля «Search notes»; затем лаунчер | `m-classic-dark-*.png` | — | ok |
| M7 | Classic, light: Pinned, Archive, Trash, Shared, Work → жест; дроуэр после back; `KEYCODE_BACK` при открытом дроуэре | корень; в дроуэре выделен «All Notes»; дроуэр закрывается, список на месте | 5/5; `selected=true` у верхней строки (All Notes); `KEYCODE_BACK` закрыл дроуэр, корень на месте. Это клавиша, не жест от края | `m-classic-light-*.png`, `m-classic-light-drawer-after-back.png` | — | ok |
| M8 | Classic, light, S2/S7: поиск из корня, #urgent + Home → жест (IME открыт) → жест | первый жест прячет клавиатуру (система), второй закрывает поиск: корень, все 7 заметок; дроуэр → Work без фильтра тега | так и есть: 7 карточек, отмечен All Notes; в Work «Work urgent» и «Work plan» | `m-classic-light-s2-search-filters.png`, `m-classic-light-s2-after.png`, `m-classic-light-s7-work.png` | — | ok |
| T1 | Две панели, classic: Work → открыть «Work plan» → жест → жест | первый закрывает заметку (слева Work), второй ведёт во «Все заметки» | справа «Select a note», слева «Work»; затем пилюля «Search notes» | `m-twopane-work-note-open/edge1/edge2.png` | — | ok |
| T2 | S6, смена папки: поиск из корня, папка Home, открыть «Home urgent» из результатов → back (IME спрятан) | закрываются поиск и заметка, пользователь во «Всех заметках» | справа «Select a note», слева корень, все 7 заметок | `m-twopane-s6a-note-from-search.png`, `m-twopane-s6a-after.png` | — | ok |
| T3 | S6, без смены папки: поиск из корня, тег #urgent, открыть «Work urgent» → back | поиск закрыт, заметка остаётся открытой | поиск закрыт, тег снят (все 7 заметок), справа открыта «Work urgent»; следующий back закрыл заметку | `m-twopane-s6b-note-from-search.png`, `m-twopane-s6b-after.png` | — | ok |
| T4 | S5: поиск, папка Home, дроуэр свайпом поверх поиска, тап Home (та же папка) | пользователь в Home, поиск закрыт | в дроуэре отмечен Home; после тапа слева «Home», поиск закрыт, «Home urgent»; back → корень | `m-twopane-s5-drawer-over-search.png`, `m-twopane-s5-after.png` | — | ok |
| T5 | S5 + S4: поиск, #urgent + Work, дроуэр → Work | в Work без фильтра тега | видны «Work urgent» и «Work plan»; back → корень | `m-twopane-s5-tag-work-after.png` | — | ok |

### Наблюдения (не баги фичи)

- **Н1.** Один из 11 жестов во «Всех заметках» не увёл приложение: 10 ушли в лаунчер (Tessera light 8 из 9, dark 1,
  classic dark 1), промах в M2. Logcat этот промах объясняет. В 23:09:52 система начала навигацию назад с
  `BackNavigationInfo{mType=TYPE_RETURN_TO_HOME}`, то есть включённого обработчика back в приложении не было, как и
  положено во «Всех заметках». Потом система завершила жест с `onGestureFinished() mTriggerBack == false` и
  `onBackNavigationDone backType=1, triggerBack=false`: она сама отменила недотянутый жест, до приложения он не дошёл.
  На удачных жестах в соседние минуты тот же тип `TYPE_RETURN_TO_HOME`, но `mTriggerBack == true`.
  Значит, это отменённый системой жест: инъекция `input swipe` под нагрузкой. Поведение приложения ни при чём.
  Instrumented `backInAllNotesLeavesTheApp` зелёный.
- **Н2.** Двухпанельный ландшафт, клавиатура поиска открыта: жест от края на y=1400 (по зоне клавиатуры) не сработал —
  клавиатура осталась, экран не изменился (`m-twopane-s6a-edge1.png`). Жест на y=600, выше клавиатуры, сначала прячет её
  (как в портрете), потом работает по спеке. Похоже на исключение жестов у Gboard в ландшафте. К фиче не относится.
- **Н3.** В двух панелях после открытия заметки из результатов поиска клавиатура остаётся поднятой: фокус в поле поиска.
  Первый back прячет её, второй выполняет пункт B1.2. Фокус поля поиска фича не трогает. На базе не сверял.

## Найденные баги

Нет.

## Не проверено

- Back при открытом попапе или диалоге в разделе (B1.0) на устройстве. Покрыто Robolectric-тестом роли feature
  (`backClosesAPopupOpenedBeforeEnteringTheSectionFirst`), руками не гонял.
- S3, удаление папки исходной точки через пикер поиска: только unit-тест ViewModel.
- Фильтр периода в поиске руками и в instrumented-тесте (сброс периода был и до фичи).
- Back после HOME и возврата — только в Tessera light (M3, M4). В dark и в classic не повторял.
- Шрифт крупнее 1.0 и RTL.
- Instrumented-тест на базовом APK не запускался: вывод «упал бы» сделан по коду базы, как просили.

## Состояние устройства после

`wm size` и `wm density` — reset (1280x2856, 480), `font_scale 1.0`, навигация жестами, системная тема светлая
(не менялась). Тема и classic менялись только в приложении. `app.tessera` и `app.tessera.test` удалены: до QA их не было,
так что настройки приложения вернулись к исходным. Свои файлы `/data/local/tmp/tag-folder-appearance-qa/section-back-*.png`
и `/sdcard/ui.xml` удалены. Фокус у лаунчера, чужой instrumentation нет.

## Повтор 2026-12-05

Спека переписана 2026-12-05: B3, O9, O10, S1–S11, O16–O21. Старые S1–S7 и O3, O7, O8, O13, O15 отменены. Ожидание T2
изменено по O18: заметка, открытая из результатов, после закрытия поиска остаётся. Таблицы выше — прогон 2026-12-04 по
старой спеке, их не переписывал.

### Устройство и сборка

- Своё временное устройство: AVD `Tessera_LBSS`, `emulator-5590`, API 36, навигация жестами, без аппаратной клавиатуры
  (экранный Gboard). `ANDROID_SERIAL=emulator-5590` во всех вызовах adb и `gw.sh`. `emulator-5580`, `emulator-5584` и
  телефон не трогал.
- Исходное состояние (`.claude/local/list-back-and-search-scope-ref/qa/device-initial-5590.txt`): 1280x2856, density 480,
  `font_scale 1.0`, `navigation_mode 2`, системная ночная тема `custom_bedtime`, `show_ime_with_hard_keyboard 0`,
  `animator_duration_scale` не задан (null), `app.tessera` не установлен. После загрузки висели ANR SystemUI и
  Google Play services, закрыл кнопкой «Wait».
- Load average по замерам: около 70 в прогоне `SectionBackAppTest` (12:02), 36 в 12:22, 8–15 в ручной части и в двух
  последних прогонах `SearchScopeAppTest` (12:28 и 12:55). Поэтому `SearchScopeAppTest` шёл в 2–3 раза быстрее.
- `app-debug.apk` от **11:39:46** собран первым вызовом `gw.sh` в этом чанке. Во всех следующих прогонах
  `compileDebugKotlin` и `packageDebug` были `UP-TO-DATE`. APK тестов последний раз пересобран в 12:50:50, после того
  как добавил тест.
- Снимок пяти прод-файлов снят в 11:38:25, до сборки. `cmp` со снимком делал после зачётных прогонов (12:02, 12:28,
  12:55) и после второго прогона `SearchScopeAppTest` (12:20) — каждый раз совпадение. После первого и после оборванного
  прогона не сверял. md5 на конец работы:
  - `NotesListScreen.kt` `d96ca5dbaedddfa08d047d48f0633924`;
  - `NotesListViewModel.kt` `6318d5c2243b9adf7edca87126a6a06c`;
  - `NotesListState.kt` `362b45e7d3af658abfd4fb417228c5b5`;
  - `NotesNavGraph.kt` `a8a59501ff77a3607f53a7684ca22493`;
  - `SelectionFloatingToolbar.kt` `74d7aa4a322cd9c732423ecc00758f73`.
- **Потеря устройства.**
  - В 12:21–12:22 с машины разом пропали все эмуляторы: `emulator-5580`, `emulator-5584` и мой `emulator-5590`.
  - В логе моего эмулятора — штатное выключение по внешней команде: `Wait for emulator (pid …) 20 seconds to shutdown
    gracefully before kill`. Сам я ничего не выключал.
  - Свой `Tessera_LBSS` поднял заново той же командой (`-wipe-data`). Чужие эмуляторы не трогал и не поднимал.
  - К 12:55 `emulator-5584` снова в `adb devices`: его поднял кто-то другой.

### Задача 1. `SectionBackAppTest` без правок

Файл не менялся с 2026-12-04 22:17:49, md5 `624635947c3c7d05d41f433830f972cc`.

Первый вызов `gw.sh` упал на `compileDebugAndroidTestKotlin`, до тестов дело не дошло (`>> gw КАНАРЕЙКА: свежих JUnit XML
нет`). Причина в моём новом `SectionBackHarness.kt`: protected-функции возвращали internal-тип `UiNode`. Поправил
харнесс, `SectionBackAppTest.kt` не трогал.

`ANDROID_SERIAL=emulator-5590 .claude/commands/feature-team/gw.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.tessera.ui.notes.SectionBackAppTest`
→ **`>> gw тесты: всего 10, упало 0, ошибок 0, пропущено 0; классов 1`** (BUILD SUCCESSFUL in 21m 31s, 12:02, load около 70).

Время тестов, с:

| Тест | Время, с |
| --- | --- |
| `backFromEverySectionGoesToAllNotesTessera` | 213.0 |
| `backFromEverySectionGoesToAllNotesClassic` | 160.6 |
| `backFromEmptySectionsGoesToAllNotes` | 106.0 |
| `searchTagAndFolderEndWithTheSearchFromAllNotesTessera` | 105.2 |
| `backTakesTheSelectionTheSearchAndTheDrawerFirstInAFolder` | 96.2 |
| `selectionMadeInTheSearchEndsWithTheSearch` | 93.3 |
| `searchFromAFolderReturnsToThatFolder` | 87.7 |
| `searchTagAndFolderEndWithTheSearchFromAllNotesClassic` | 81.7 |
| `searchFromTheTrashReturnsToTheTrash` | 57.1 |
| `backInAllNotesLeavesTheApp` | 22.1 |

Лимит харнесса — 6 минут. Самый долгий тест занял 59 % лимита.

Лог и XML: `.claude/local/list-back-and-search-scope-ref/qa/run-6-sectionback.{log,xml}`. Лог неудачной компиляции
перезаписан зачётным прогоном: имя файла то же.

### Задача 2. Новый класс `SearchScopeAppTest`

- `app/src/androidTest/java/app/tessera/ui/notes/SectionBackHarness.kt` — новый файл, общая база:
  - дизайн и сид;
  - переходы по дроуэру и свайп дроуэра;
  - поиск и его фильтры;
  - лист действий и чипы.

  В `SectionBackAppTest` помощники private, поэтому часть из них повторена в базе. Перевести `SectionBackAppTest` на
  базу нельзя: файл трогать запрещено.
- `app/src/androidTest/java/app/tessera/ui/notes/SearchScopeAppTest.kt` — новый, 9 тестов, харнесс тот же
  (`AppearanceAppTest`). Сид как в `SectionBackAppTest` с двумя отличиями:
  - в Home есть заметка без тега «Home plain»;
  - у заметки в корзине есть тег `#old`.
- Комментариев в обоих файлах нет. md5: `SearchScopeAppTest.kt` `58b4b2b34bb06b4bad5611b471531d11`,
  `SectionBackHarness.kt` `bb0cbff32e88d24421556db2e9bf203f`.

| Тест | Инвариант | Время, с | Итог |
| --- | --- | --- | --- |
| `searchOpensCleanFromAFolderWithAChipTessera` | S2. До поиска: в Work выбран чип #urgent, список отфильтрован. Поиск открывается чистым: в строке «In folder» значение «All», в строке «With tag» — «—», результатов нет, видны «Popular tags». BACK закрывает поиск: снова Work, чип #urgent выбран, видна «Work urgent», «Work plan» скрыта | 26.1 | ok |
| `searchOpensCleanFromAFolderWithAChipClassic` | то же в classic | 28.0 | ok |
| `aSearchFolderFromTheTrashGivesLiveActions` | S4, O17, O20. Корзина → поиск → папка Home. В результатах «Home urgent», заметок корзины нет. В листе действий есть «Archive» и «Select», нет «Restore». «Delete» обычный: после него в БД у заметки `deletedAt != null`, строка не стёрта | 27.6 | ok |
| `aTagOnlySearchFromTheTrashKeepsTrashActions` | S4, O20. Корзина → поиск → только тег #old. В результатах заметка из корзины. В листе «Restore» и «Delete», нет «Archive» и «Select». «Restore» → `deletedAt == null` | 28.1 | ok |
| `aTagOnlySearchFromTheTrashDeletesForever` | S4, O20. То же, но «Delete»: строка заметки в БД удалена (`getById == null`). Подтверждения нет, как и в основном списке корзины | 26.8 | ok |
| `aDrawerMoveToTheTrashDropsTheSelection` | O21. «Все заметки» → выделить «Plain» (лист → «Select», «1 selected») → открыть дроуэр свайпом. Свайп — инъекция драга выше первой карточки, чтобы его не перехватил свайп карточки. При открытом дроуэре «1 selected» ещё виден: выделение снимает не свайп. Дальше «Trash»: в заголовке «Trash», «1 selected» нет | 18.8 | ok |
| `aChipIsDroppedWhenTheDrawerGoesToAnotherFolder` | S9. Чип #urgent в Work → дроуэр → Home. В Home видны и «Home plain» без тега, и «Home urgent», чип не выбран | 21.6 | ok |
| `aChipStaysWhenTheDrawerGoesToTheSameFolder` | S9, O14. Чип #urgent в Work → дроуэр → Work. Заголовок Work, чип выбран, «Work plan» скрыта | 21.1 | ok |
| `aChipIsDroppedByBackToAllNotes` | S9, B1.5. Чип #urgent в Work → BACK → «All Notes», видна «Plain» без тега, чип не выбран | 20.7 | ok |

Опции пикера тега в поиске из корзины считаются по источнику корзины (S2): тег `#old` есть только у заметки в корзине, и
пикер его предложил.

Прогоны (`gw.sh … -Pandroid.testInstrumentationRunnerArguments.class=app.tessera.ui.notes.SearchScopeAppTest`):

1. 12:11 — `всего 8, упало 3`. Все три падения из-за харнесса.
   - S2 в Tessera и в classic. Проверка `assertFalse(filterValue("#urgent"))` ничего не различала: тот же текст есть у
     чипа списка под оверлеем и у популярного тега. В дампе экрана при падении фильтры показывали «All» и «—». Три
     проверки заменил на значение в строке фильтра по положению: `assertEquals("All", …)` и `assertEquals("—", …)`.
     Это строже прежнего.
   - `aChipStaysWhenTheDrawerGoesToTheSameFolder`. `folderRowLabel("Work")` из `AppearanceAppTest` берёт первый текст
     «Work» на экране вне карточки, а в папке Work это заголовок списка под дроуэром. Тап ушёл мимо пункта, и дроуэр
     не закрылся: `the drawer closed: not within 10000 ms`. Теперь база ищет пункт папки ниже секции «Folders» в
     дроуэре. `SectionBackAppTest` это не задевает: там папки открываются только из «Всех заметок».
2. 12:20 — `всего 8, упало 1`, тоже харнесс. Упал `searchOpensCleanFromAFolderWithAChipTessera`: в Tessera заголовок
   «Popular tags» в семантике написан заглавными («POPULAR TAGS», как и «FILTERS»). Проверка теперь без учёта регистра.
3. 12:22 — оборван после 3 тестов: `device 'emulator-5590' not found`, failure пустой. Причина — пропажа эмуляторов
   (см. выше). Не засчитан.
4. 12:28, на поднятом заново эмуляторе — `всего 8, упало 0` (BUILD SUCCESSFUL in 4m 4s).
5. 12:55, после того как добавил тест безвозвратного удаления и проверку выделения при открытом дроуэре —
   **`>> gw тесты: всего 9, упало 0, ошибок 0, пропущено 0; классов 1`** (BUILD SUCCESSFUL in 5m 1s). Это зачётный
   прогон.

Логи и XML лежат в `run-6-searchscope-1`, `-2`, `-3-device-lost` и `-4`. Зачётный — `run-6-searchscope.{log,xml}`.
Скрины теста — `instrumented/search-scope-*.png`.

Как эти тесты прошли бы на базе `d8e45f7`, не оценивал и не запускал.

### Задача 3. Руками через adb

Данные засеяны прогоном `SearchScopeAppTest#aChipIsDroppedByBackToAllNotes` через `am instrument`. Classic включён в
настройках приложения. Жест в двух панелях — `input swipe 1 800 500 800 250`. Экран записан `screenrecord --size
640x1428`, кадры разобраны ffmpeg. Листы кадров лежат в `.claude/local/list-back-and-search-scope-ref/qa/`, видео — в
`qa/video/`. `animator_duration_scale` менял только на время отдельных записей и каждый раз возвращал
(`settings delete`, снова null).

| # | Сценарий | Ожидание | Факт | Скрин | Серьёзность | Статус |
| --- | --- | --- | --- | --- | --- | --- |
| M9 | Classic, одна панель, папка Work: лупа → ввод «W» → back (прячет IME) → back (закрывает поиск), всё под запись | верхняя панель и раскладка classic под оверлеем не прыгают (S4, O19) | На обычной скорости вход заснять не удалось: 11 кадров до него (панель «Work», рябь на лупе), 12-й — уже полный оверлей. Выход дал 11 кадров затухания: под оверлеем всё время панель «Work» (☰, лупа, сетка, тег) и список Work. С анимациями ×5 и ×10 вход дал 11–12 кадров проявления, панель «Work» на месте, выход такой же. Что видно под оверлеем — см. Р1 | `m6-classic-search-open-frames.png`, `…-close-frames.png`, `…-slow-open-frames.png`, `…-slow-close-frames.png`, `…-x10-open-frames.png` | — | ok |
| T1 | Две панели, classic: Work → «Work plan» → жест → жест | первый жест закрывает заметку (слева Work), второй ведёт в корень | справа «Select a note», слева «Work»; затем пилюля «Search notes» | `m6-twopane-t1-*.png` | — | ok |
| T2 / S10 | Две панели: поиск из корня → папка Home → «Home urgent» из результатов → в пикере папка Work → жест → жест | заметка не закрывается ни при смене папки поиска, ни при закрытии поиска (S10, O18) | После пикера фильтр «Work», в результатах заметки Work, справа «Home urgent». Первый жест закрыл поиск: слева корень, справа всё ещё «Home urgent». Второй жест закрыл заметку, приложение на экране | `m6-twopane-t2-*.png`, `m6-twopane-s10-*.png` | — | ok |
| T3 | Две панели: поиск из корня → тег #urgent → «Work urgent» → жест | поиск закрыт, заметка остаётся | слева корень, все 7 заметок (тег снят), справа «Work urgent» | `m6-twopane-t3-*.png` | — | ok |
| T4 | Две панели: поиск → папка Home → дроуэр свайпом поверх поиска → Home | в Home, поиск закрыт (S8) | В дроуэре отмечен «All Notes»: подсветка идёт от раздела списка (S5). После тапа слева «Home», поиск закрыт, видны «Home urgent» и «Home plain». Жест → корень. В отчёте 2026-12-04 был отмечен Home — тогда работала старая модель | `m6-twopane-t4-*.png` | — | ok |
| T5 | Две панели: поиск → #urgent + Work → дроуэр → Work | в Work без фильтра тега | видны «Work urgent» и «Work plan»; жест → корень | `m6-twopane-t5-*.png` | — | ok |
| O10 | Classic, одна панель, «Все заметки»: одной командой `adb shell "input tap ☰; input keyevent 4"` | дроуэр закрывается, приложение остаётся (O10) | На обычной скорости 4 попытки (1 под запись и 3 повтора), все 4: приложение на экране, дроуэр закрыт. На записи дроуэр не сдвинулся ни на кадр: back пришёл раньше первого кадра анимации. Контроль: тот же back при закрытом дроуэре уводит в лаунчер, значит, back съело приложение, а не система. Момент, когда дроуэр уже едет, на обычной скорости не пойман. С анимациями ×10 и `sleep 0.5` между командами дроуэр выехал примерно на треть, развернулся и закрылся, фокус у приложения | `m6-o10-a-frames.png`, `m6-o10-control-frames.png`, `m6-o10-b-slow-frames.png` | — | ok, с оговоркой |

Незачётная попытка O10: после контрольного тапа дроуэр остался открытым, и back закрыл уже открытый дроуэр
(`video/m6-o10-b-invalid-drawer-was-open.mp4`). Повтор из закрытого дроуэра — строка O10 в таблице.

### Расхождение со спекой

**Р1. Под проявлением оверлея поиска список не меняется на охват поиска (S2, S4, O19).**

Спека ждёт: «с момента входа источник — охват поиска… одна выдача Room, под проявлением оверлея» (S2). O19 называет
цену: «на 180 мс проявления под ним меняется содержимое списка».

Шаги:

1. Classic, одна панель. Засеять, открыть папку Work: в ней 2 заметки, всего живых заметок 8.
2. `adb shell settings put global animator_duration_scale 10` (или 5).
3. Под `screenrecord` тапнуть лупу.
4. Разобрать кадры проявления.

Факт:

- При ×5 (проявление около 900 мс) во всех 11 кадрах под оверлеем виден старый список Work: «Work urgent» и
  «Work plan».
- При ×10 (около 1,2 с от первого кадра оверлея до последнего полупрозрачного) — то же во всех 12 кадрах.
- На обычной скорости промежуточных кадров запись не дала, проверить нельзя.
- Load во время записей — 8–13.

Листы кадров: `m6-classic-search-slow-open-frames.png` (×5), `m6-classic-search-x10-open-frames.png` (×10). Видео:
`video/m6-classic-search-slow.mp4`, `video/m6-classic-search-x10.mp4`.

Что установлено:

- Раскладка и верхняя панель под оверлеем стоят — требование O19 о раскладке выполнено.
- Источник в итоге сменился. В instrumented-дампе семантики, снятом через несколько секунд после открытия поиска (S2-тест,
  прогон 1), под оверлеем уже все заметки: «Pinned», «Plain», «Home urgent» и остальные.
- В `NotesListViewModel` ключ источника переключается от `searchExpanded` сразу, а задержка `SearchDebounceMs` относится
  только к непустому запросу. Значит, ожидание выдачи Room не должно растягиваться вместе с анимациями.
- Ни при ×5, ни при ×10 смены содержимого под оверлеем в окне проявления нет. Похоже, что содержимое меняется не
  раньше конца проявления, а не через фиксированную задержку. Причину в коде экрана не искал.

Оценка серьёзности (моя, решает оркестратор): низкая. Расхождение в безопасную сторону — содержимое под оверлеем не
мигает, раскладка стоит. Но с текстом S2 и O19 поведение не совпадает. Если это следствие удержания старого содержимого,
от него могут зависеть и опции пикера тега с популярными тегами до конца проявления. Здесь это не проверить: у Work и
у всех заметок один и тот же популярный тег #urgent.

### Наблюдения (не баги)

- **Н4.** Classic, закрытие поиска: в первом кадре затухания оверлей уже пустой — в поле нет «W», вместо результатов
  «Popular tags». Затухание идёт около 180 мс. Причина — `collapseSearch` очищает поля синхронно (S7). Косметика, на базе
  не сверял.

### Найденные баги

Багов нет. Расхождение со спекой описано выше (Р1), решение за оркестратором.

### Не проверено

- O10 на обычной скорости в момент, когда дроуэр видно в движении: через adb не поймал, поймал только с анимациями ×10.
- Р1 на обычной скорости: запись не даёт кадров проявления.
- Две панели в дизайне Tessera: гонял только classic, как просили.
- Свайпы по результатам поиска (O20): проверен только лист действий.
- S6: «Все папки» в поиске из корзины снимает выделение — только unit-тест.
- Удаление папки списка или поиска (S9) на устройстве не проверял.
- Новые тесты гонял только в светлой теме. Фильтр периода не трогал.
- Instrumented-тесты на базовом APK не запускал.

### Состояние устройства после

- `wm size` и `wm density` — reset (1280x2856, 480).
- `animator_duration_scale` — null, как было.
- `font_scale 1.0`.
- `app.tessera` и `app.tessera.test` удалены: их снял `connectedDebugAndroidTest`, повторный `adb uninstall` вернул
  `DELETE_FAILED_INTERNAL_ERROR`, потому что пакетов уже нет. `pm list packages | grep tessera` пусто.
- Свои файлы на устройстве удалены: `/data/local/tmp/tag-folder-appearance-qa`, `/data/local/tmp/ui.xml`.
- В 12:55 `adb -s emulator-5590 emu kill` (`OK: killing emulator, bye bye`). `emulator-5590` пропал из `adb devices`,
  процессов `Tessera_LBSS` нет.
- `rm -rf ~/.android/avd/Tessera_LBSS.avd ~/.android/avd/Tessera_LBSS.ini` — в `~/.android/avd` их нет.
- `emulator-5584` и телефон в `adb devices` есть, их не трогал.
