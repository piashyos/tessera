# План: таблицы — формат текста в ячейках, выравнивание, выбор ячеек, компактные строки

Спека: `docs/superpowers/specs/2026-12-04-table-cell-formatting-design.md` (канон — в этом worktree).
Worktree `~/.config/superpowers/worktrees/notes/table-cell-formatting`, ветка `feature/table-cell-formatting` от `master` (`d8e45f7`).

## 1. Источники

- Спека выше; ревью спеки — 3 прохода сабагента, принята.
- Макета нет (`design/mockups/screens/` отсутствует). Эталон вида: таблица и `TableActionsBar` в
  `ui/editor/components/TableBlockEditor.kt`, кнопки формата `FormatToggle` в `EditorFormatBar.kt`.
- Golden с таблицей (без панели — клавиатуры в скриншот-тестах нет): `editor_table_{light,dark}`,
  `classic_editor_table_{light,dark}`, `note_body_table_{light,dark}`, `note_body_table_read_only_light`,
  `classic_note_body_table_{light,dark}` в `app/src/test/screenshots/ui/editor/`.

## 2. Спека против макета, как делаем

Макета нет, расхождений нет.

Решения пользователя (2026-12-04, дословно):
- Выравнивание: «должна быть возможность делать как в одну ячейку так и выделять ячейки и делать по выделенным».
- Формат: «Выделение, иначе вся ячейка».
- Высота: «~32dp».
- Выбор нескольких ячеек: «Долгое нажатие + протяжка».

Решения пользователя (2026-12-05, дословно):
- Пустое место вместо таблицы при открытии заметки (старый баг, найден в спайке): «исправь потом и этот баг» — Chunk 6b.

## 3. Решения

- D1. Данные, Room, Firestore, `firestore.rules` не меняются: всё живёт в Markdown заметки.
- D2. Ячейка — строка inline-диалекта (`parseInline` / `serializeInline`); выравнивание — `TableGrid.aligns` и ключ
  `align` в `<!-- tessera:… -->` (спека §1).
- D3. Чистые функции формата — `core/text/notedoc`, рядом с `InlineMarkdown.kt` (спека §2–3).
- D4. Кнопки Ж / К / П / З и ⇤ ≡ ⇥ — `FormatToggle` из `EditorFormatBar.kt` (из `private` в `internal`, поведение
  основной панели не меняется). «Обычный» и «✕» — существующая `TableActionButton`. Решил оркестратор, 2026-12-04.
- D5. `TableActionsBar` получает один необязательный параметр состояния формата (`null` — как сейчас).
- D6. Выбор ячеек (спека §4) — после спайка на устройстве (Chunk 5). Если спайк покажет, что механизм надо менять
  при том же жесте (долгое нажатие + протяжка) — решает оркестратор и пишет сюда. Если менять надо сам жест —
  вопрос пользователю. Решил оркестратор, 2026-12-04.
- D7. Устройство — только `emulator-5580` (AVD `Pixel_9_Pro`, есть аппаратная клавиатура), каждый adb-вызов
  и connected-прогон с `ANDROID_SERIAL=emulator-5580`. Телефон пользователя не трогать. `emulator-5570` — чужой.
- D8. Связь с ролями — файлы `.claude/local/table-cell-formatting/msg-to-orchestrator-<роль>-<N>.md` и `--resume`,
  без SendMessage (memory `feature-team-cross-mode-messaging`).
- D9. Комментарии в коде не добавляются (правило машины). Роль перечисляет в отчёте комментарии, которые её правка
  сделала ложными (кандидаты: KDoc раскладки панели в `TableBlockEditor.kt`, «alignment is ignored» в
  `GfmTableParser.kt`, KDoc 40dp у `plannedTableHeight`).
- D10. Round-trip тесты — в `NoteMarkdownTest` и `GfmTableParserTest` (`MarkdownHtmlConverterTest` в этом дереве нет).

## 4. Реестр компонентов

| Элемент | Поиск | Решение | Роль |
| --- | --- | --- | --- |
| Кнопки Ж / К / П / З | `FormatToggle` (`ui/editor/components/EditorFormatBar.kt`, private): Surface 36dp, активная — `secondaryContainer`; classic — `IconToggleButton` | берём `FormatToggle`, видимость `internal` | feature |
| Кнопки ⇤ ≡ ⇥ | то же | `FormatToggle` | feature |
| «Обычный», «✕» | `TableActionButton` (`TableBlockEditor.kt`, private) | берём как есть | feature |
| Разделитель групп | `TableGroupSeparator` | берём как есть | feature |
| Панель таблицы | `TableActionsBar`, две точки вызова в `NoteEditorScreen` | расширяем необязательным параметром | feature |
| Подсветка выбранной ячейки | фон ячейки в `TableRow` | `animateColorAsState` + `TesseraMotion`, новый компонент не нужен | feature |

Новых компонентов нет. `core/ui/**`, тема, палитры не меняются.

## 5. Срезы

Пишет одна роль `feature` (зона: `core/text/**`, `ui/**`, `res/**`, тесты этих пакетов). `review` — после Chunk 1,
после Chunk 4 и после Chunk 6. `qa` — Chunk 7.

### Chunk 1 — feature: движок (`core/text/**`, тесты)

- [x] `CellAlign`, `TableGrid.aligns`, сдвиг в `addRow` / `removeRow` / `addColumn` / `removeColumn`, каноничный `null`.
      Плюс `alignOf`, `withAlign`.
- [x] `applyMeta` / `metaComment`: ключ `align` (проверка числа групп и букв, все `l` → `null`, без выравнивания —
      байт в байт как раньше). `TableAlignTest` (22).
- [x] Инвариант ячейки (спека §1) и неподвижная точка `normalize` для таблицы с форматом и выравниванием — 30 кейсов,
      правок `parseGfmTable` / `serializeGfmTable` не понадобилось.
- [x] Чистые функции: `core/text/notedoc/TableCellFormat.kt` — `editInline`, `toggled`, `FormatTarget`, `activeMarks`,
      `hasFormattableText`, `toggleMark`, `clearMarks`. `TableCellFormatTest` (99).
- [x] Превью и автозаголовок: ячейка `**a**` даёт `a` — уже работало, +1 тест в `MarkdownPreviewTest` и `AutoTitleTest`.
- Итог приёмки (оркестратор): `core.text` 392/0, 14 классов. Ревью — сессия `review`.
- Правки по ревью (10 пунктов, решения руководителя в `msg-feature-3-chunk1-fixes.md`): итог
  `editInline(old, newText, pending = emptySet(), caret: Int? = null)`; `core.text` 405/0 (`--rerun`, оркестратор).

Готово, когда: `gw.sh :app:compileDebugKotlin`; `gw.sh :app:testDebugUnitTest --tests 'app.tessera.core.text.*'` — числа.
После приёмки — сказать пользователю: промт для Mac можно запускать.

### Chunk 2 — feature: высота строки

- [x] `TableRow`: минимум 32dp у строки и ячейки, отступ текста по вертикали 6dp.
- [x] `plannedTableHeight`: 32dp на строку.
- [x] Тесты, где зашито 40dp как высота строки таблицы, — на новое значение (это смена спеки, не ослабление).
      Зашитых 40dp не нашлось; новый тест `a one-line row of a table is 32dp high` в `TableBlockEditorTest`.
- Итог приёмки (оркестратор): `ui.editor` 946/0 (флейк `TesseraEditTextLinkTest.manyBareAddresses…` под нагрузкой,
  класс отдельно 48/0). 9 table-golden красные, `*_compare.png` просмотрены — меняется только высота строк;
  golden записаны с фильтром, verify 4 классов 25/0.

Готово, когда: компиляция; `--tests 'app.tessera.ui.editor.*'` — числа; `verifyRoborazziDebug --tests 'app.tessera.ui.editor.*'` —
красные только table-golden из списка §1 (пути `*_compare.png`). Golden пишет оркестратор.

### Chunk 3 — feature: ячейка рисует и правит формат

- [x] Локальное состояние ячейки, пересборка только при строке снаружи; `VisualTransformation` со стилями;
      `TextAlign` по `aligns`; заголовок `SemiBold`, Ж — `Bold`. `TableCellState` в новом `TableCellText.kt`.
- [x] Правка через чистые функции Chunk 1; отложенный набор хранит ячейка, сброс при потере фокуса.
- [x] Robolectric: ячейка рисует стили и выравнивание; набор внутри и в конце жирного — жирный; правка снаружи
      (undo) пересобирает ячейку. `TableCellFormatCellTest` (11).
- [x] Roborazzi: таблица с форматом и выравниванием — light, dark, classic и Tessera. `TableCellFormatScreenshotTest`,
      golden `table_format_{light,dark}`, `classic_table_format_{light,dark}` записал оркестратор после просмотра.
- Итог приёмки (оркестратор): `verifyRoborazziDebug` по `ui.editor.components.*`, `core.text.*`,
  `TesseraEditTextTableTest`, `NoteEditorScreenshotTest`, `ClassicNoteEditorScreenshotTest` — 624/0, 47 классов.
  Полный `ui.editor.*` у роли: 1366, упал 1 (`TesseraEditTextLinkTest.manyBareAddresses…`, таймер под load 37–58);
  флейки отдельно 66/0. В Chunk 4 переданы: `CellMarkColors` → `data class`; реестр ячейки с фокусом с снятием.

Готово, когда: компиляция; тесты `ui.editor.*` и `core.text.*` — числа; verify `ui.editor.*` — новые классы без golden в отчёт.

### Chunk 4 — feature: панель таблицы и действия

- [x] `FormatToggle` → `internal`; `TableActionsBar(format = …)`; порядок групп по спеке §3; строки en / ru (§6).
- [x] `TableBarState`: состояние формата и действия; обработчик ячейки с фокусом в оверлее; `publish()` на смену
      выделения, каретки, отложенного набора.
- [x] Действие — один шаг истории; набранное до этого коммитится отдельным шагом.
- [x] Тест через настоящий хост (как `NoteBodyTableFocusTest`): после Ж фокус и выделение ячейки на месте, формат лёг
      на выделение; курсор — на всю ячейку; пустая ячейка — отложенный набор; одно нажатие — один undo.
      `TableFormatActionsTest` (9). Нажатие настоящей кнопки панели и клавиатура — на устройстве в Chunk 7.
- [x] Roborazzi `TableActionsBar` с группой формата (активная Ж, выравнивание по центру) — light, dark, classic и Tessera.
      `TableActionsBarFormatScreenshotTest`, golden записал оркестратор после просмотра.
- Сдано ролью: verify `ui.editor.*` + `core.text.*` — 1380, упало 5 (4 новых кадра без golden, флейк
  `TesseraEditTextLinkTest.manyBareAddresses…` под load ~40). Действия проверены хост-тестами `TableFormatActionsTest`
  (в `TesseraEditTextTableTest` нет оверлея). Ревью №2 (Chunk 2–4): блокеров нет, 4 мелочи — решения в спеке,
  правки у роли. Приёмка числами — после правок.
- Итог приёмки (оркестратор, после правок ревью №2): verify `ui.editor.components.*`, `core.text.*`,
  `TesseraEditTextTableTest`, `NoteEditorScreenshotTest`, `ClassicNoteEditorScreenshotTest` — 646/0, 49 классов.

Готово, когда: компиляция; тесты `ui.editor.*`, `core.text.*` — числа; verify `ui.editor.*`.

### Chunk 5 — feature: спайк выбора ячеек на устройстве (`emulator-5580` — у feature на этот срез)

Ответ «да / нет» с доказательством (скрин, `uiautomator dump`, лог) по каждому пункту спеки §4 «Жесты»:
- [x] долгое нажатие на ячейке без фокуса забирается у `BasicTextField` (нет выделения слова, нет фокуса);
- [x] вертикальная протяжка выбора по строкам не уходит в прокрутку заметки (`onInterceptTouchEvent`);
- [x] горизонтальная прокрутка таблицы и долгое нажатие в ячейке с фокусом (выделение слова) работают как раньше;
- [x] без клавиатуры панель и отступ заметки видны, Back ловится в режиме.
Жесты — на установленной сборке через `adb shell input motionevent DOWN|MOVE|UP`, не под Compose test rule.
Прототип в зоне можно оставить, если он и есть путь реализации. Отчёт — и стоп.
- [x] Итог (2026-12-05): все 4 пункта «да», скрины открыл оркестратор (`.claude/local/table-cell-formatting-ref/spike/`).
      Механизм — перехват в `TableOverlayHost` (решение в спеке). Прототип остаётся. Дыры жеста (второй палец, detach,
      две таблицы) и панель над полосой навигации — в Chunk 6.
- Пустое место вместо таблицы при открытии заметки до первого жеста (`05-note.png`): плавающий, СТАРЫЙ. Оркестратор
  2026-12-05 на `emulator-5580`, заметка спайка, открытие из списка, 6 кадров по 1,5 с: ветка (00:06) — пусто в 1 из 3
  открытий; база (debug APK основного чекаута, строки 40dp) — пусто в 1 из 4. Вне объёма фичи — в отчёт пользователю
  отдельным багом. Кадры — `.claude/local/table-cell-formatting-ref/blank/` (`run-b.png` ветка, `base-all.png` база, 4-я строка). На эмуляторе возвращена сборка ветки 00:06.

### Chunk 6 — feature: выбор ячеек (спека §4)

- [x] Режим, прямоугольник, тапы, «✕» с `AnimatedVisibility`, Back, тап вне таблицы, обрезка выбора при смене формы.
- [x] Панель и `barInsetPx` без клавиатуры; `place()` считает оверлей в режиме активным.
- [x] Кнопки формата и выравнивания по выбранным ячейкам; все пустые — Ж/К/П/З и «Обычный» выключены.
- [x] Подсветка `secondaryContainer` через `animateColorAsState`, тест при остановленных часах; `stateDescription`.
- [x] Robolectric: режим, панель без фокуса, переключение, Back, обрезка; Roborazzi: выбранные ячейки light / dark.

Готово, когда: компиляция; тесты `ui.editor.*`, `core.text.*` — числа; verify `ui.editor.*`.

Итог (2026-12-05): роль — verify `ui.editor.*` + `core.text.*` 1422 / 8 упало (все 8 — новые кадры без golden),
104 класса; `TableSelectionTest` 24 (сырые `MotionEvent` в хост, проверка на чувствительность — снятие таймера
на втором пальце и сдвиге убрано → падают ровно 2 теста). Оркестратор: кадры просмотрел, golden записал
(`TableSelectionScreenshotTest` 4, `TableSelectionBarScreenshotTest` 4: 8/0), verify `ui.editor.components.*` —
239 / 0, 36 классов; поправил отступ двух строк в `NoteEditorScreen`. Заметка: в classic dark рамки внутри
выбора почти сливаются с подсветкой (`outlineVariant` ≈ `secondaryContainer`) — блок читается целиком, оставлено.
Ревью №3 — сессия `6097d5b8`: блокеров нет, 1 «заметно» (уходящая панель меняла содержимое) + 6 мелочей; TalkBack-выбор —
вне объёма (решение в спеке). Правки роли (отчёт feature-10): `barVisible` + `leavingTableBar`, активный оверлей —
сначала режим, тап мимо ячеек закрывает режим, «Выбрана» на узле поля, классика заливает полосу навигации, `anchor`,
+5 тестов и `TableBarLeaveTest` (2); откат правок 1–3 краснит их тесты. Роль: 31/0; verify `ui.editor.*` 1021 / 1
(флейк `manyBareAddresses…` под нагрузкой). Для Chunk 7: кадр середины ухода панели при обычном закрытии клавиатуры
(classic — `BottomAppBar` берёт inset навигации при любом `!imeVisible`; Tessera — `navigationBarsPadding`) — нет скачка.

### Chunk 6b — feature: таблица не рисуется при открытии заметки (`emulator-5580` — у feature)

Старый плавающий баг (база — 1 из 4 открытий, ветка — 1 из 3; кадры `.claude/local/table-cell-formatting-ref/blank/`):
текст заметки на месте, место под таблицу зарезервировано, оверлея нет, пока по экрану не пройдёт жест.
По `superpowers:systematic-debugging`: воспроизвести детерминированно, найти корень (гипотеза оркестратора —
`TableOverlayHost.place()` добавляет `Overlay` в `OnPreDrawListener` и меряет его сразу; если `ComposeView` ещё не
собрал содержимое или `theme` ещё `null`, высота 0, `layout` не зовётся, а новый кадр не планируется), чинить в
общем месте (`place()` / `Overlay`), не в одном вызове.
- [x] Воспроизведение: instrumented-тест (Robolectric такое маскирует) — открыть заметку с таблицей N раз, на каждом
      открытии оверлей разложен (`height > 0`, на экране) и нарисован (PixelCopy: в зоне таблицы есть пиксели рамки)
      без касаний за ≤ 1 с. Тест краснеет на коде до правки.
- [x] Правка корня; тот же тест зелёный N раз подряд; ручная проверка adb — 10 открытий без пустого места
      (ручная серия — не сделана, эмулятор выгрузила система; перенесено в Chunk 7).
- [x] Unit/Robolectric по `ui.editor.components.*` — числа.

Готово, когда: корень назван с доказательством (лог/трасса), тест красный до правки и зелёный после, числа.

Итог (2026-12-05, отчёт feature-9). Корень: у только что добавленного `Overlay` `height == 0`, а `Overlay.place()`
считает `clipBounds` от высоты: `bottom = (hostHeight - top).coerceAtMost(maxOf(height, 1))` = 1 px. Замер и
`layout` нового оверлея шли ПОСЛЕ `overlays[i].place(…)` в том же `place()`, первый кадр рисовался с clip 1 px;
чинил только следующий pre-draw — на неподвижном экране его нет до касания. Лог: `clip=Rect(0, 0 - 1160, 1)` →
через 160–340 мс `Rect(0, 0 - 1160, 696)`. Гипотеза оркестратора (высота 0 / нет `layout`) не подтвердилась.
Правка: блок замера перенесён выше `zones.forEachIndexed { … place(i, z) }`, больше ничего. Тест
`NativeTableOpenDrawnTest` (10 открытий: clip первого кадра ≥ нужной высоты + PixelCopy рамок за 1 с): до правки —
красный 10/10 (`clip 1 of 408`), после — зелёный, три подряд (прогоны 4–6; прогон 3 — `ComposeTimeoutException`
харнесса на медленном эмуляторе). Роль: verify `ui.editor.*` 1021 / 0, 92 класса. Оркестратор (после правок
ревью №3 и 6b): `testDebugUnitTest --rerun --tests 'app.tessera.ui.editor.*' -Proborazzi.test.verify=true` —
1021 / 0, 92 класса; дифф `place()` прочитал (перестановка блока замера, старый комментарий переехал с ним).

### Chunk 7 — qa (`emulator-5580` — у qa)

- [x] On-device тесты по инвариантам фичи (`app/src/androidTest`): формат и выравнивание переживают закрытие и
      открытие заметки; один шаг undo на нажатие. (qa-1; на финальной сборке 7h — 18 / 0 у оркестратора.)
- [x] Жесты через adb на установленной сборке (спека §7 «Устройство»); на `Pixel_9_Pro` проверить, что в режиме
      выбора экранной клавиатуры правда нет (аппаратная клавиатура). (qa-1…qa-7, оркестратор 12-07.)
- [x] Скрины: light / dark × палитры, классический и Tessera, `font_scale 1.3`; отчёт
      `docs/superpowers/qa/table-cell-formatting-qa.md`. Устройство вернуть как было. (qa-1, подсветка — qa-3/qa-7.)
- [x] Из ревью №3 (только на устройстве): панель в режиме без клавиатуры над полосой навигации (Tessera — пилюля,
      classic — `BottomAppBar` заливает полосу, под ней нет текста заметки); кадр середины ухода панели по «✕» —
      содержимое прежнее; кадр середины ухода при обычном закрытии клавиатуры — без скачка высоты; Back в режиме
      закрывает режим, не заметку; TalkBack — «Выбрана» на выбранной ячейке. (qa-1/qa-2/qa-5; голос TalkBack не снят —
      в узле checkable/checked, см. решение Chunk 7b; панель classic при входе с клавиатурой — 7d, qa-5.)
- [x] Из 6b: `NativeTableOpenDrawnTest` на устройстве; ручная серия — 10 открытий заметки с таблицей из списка без
      касаний, `screencap` через ~1.5 с, склейка в `.claude/local/table-cell-formatting-ref/blank/after/` — пустого места нет.
      (qa-2: холодные 10 из 10 чистые; тёплые на 1.5 с — пусто 1 из 10, не воспроизведено как стойкое.)

Итог Chunk 7 (2026-12-05, qa `9a8781f6`, отчёт `msg-to-orchestrator-qa-1.md`, документ
`docs/superpowers/qa/table-cell-formatting-qa.md`): ручные проверки на устройстве — 19 ✅ / 4 ❌; on-device
`NativeTableOpenDrawnTest` 1 / 0; `NativeTableFormatTest` + `NativeTableFormatShotsTest` последний прогон 11 / 7 упало
(таймауты `AppDriver.back()` / `awaitCard()` при load 35–90 и протяжка без фокуса под test rule — со слов qa, инварианты
закрыты adb-кадрами; оркестратор не перепроверял). Оркестратор открыл склейки 6b (`blank/after/montage-cold-timeline`,
`montage-warm-3s`, `crop-final-vs-transient`) и проверил по коду корень бага 3. Найдено: баг 1 classic — скачок панели
24dp при закрытии клавиатуры (регрессия правки ревью №3); баг 2 — «Выбрана» не в `AccessibilityNodeInfo`; баг 3 —
прыжок 96 px с двумя таблицами (регрессия 6b: `Overlay.index` = 0 при замере); 4 — таблица позже текста 0.15–1.8 с
(мелко, перемерить после бага 3); 5 — стойкая пустота без оверлеев 1 из 19+ (второй механизм, 6b его не закрыл).
2026-12-05: пользователь — фичу ведёт сессия `notes-3a`; эмулятор — один на машину, очередь
`/Users/vorislove/Documents/work/pet/notes/.claude/local/emulator-queue.md`.

### Chunk 7b — feature: правки по Chunk 7 (`msg-feature-11.md`, устройство не нужно)

- [x] Баг 3: `overlays.forEachIndexed { i, o -> o.index = i }` до замера (`TableOverlayHost.kt:142`);
      `NoteBodyTableTest.each_span_reserves_the_height_of_its_own_table_when_new_overlays_come_in_one_pass`.
- [x] Баг 1: `windowInsets` classic по `tableBar?.selecting == true && !imeVisible` (`NoteEditorScreen.kt:564`);
      `TableBarLeaveTest.the_classic_bar_does_not_grow_while_it_leaves_with_the_keyboard` (старый код: 240 → 312 px).
- [x] Баг 2: `selected = true` на поле (`TableBlockEditor.kt:396`) → checkable/checked, TalkBack «отмечено» (решение
      в спеке); `TableCellAccessibilityTest` (через приватный `populateAccessibilityNodeInfoProperties` — хрупкий, кандидат на уборку).
- [x] Находка 5: механизм «изменение текста до первой отрисовки — нет pre-draw» (Robolectric), `placeAfterTextChange`
      через `postOnAnimation`; `NoteBodyTableTest.a_table_that_arrives_from_outside_gets_its_overlay_without_a_touch_or_a_manual_pass`.
      На устройстве не подтверждён.
      Итог (2026-12-05, отчёт feature-11): каждый тест красный на старом коде (откат), зелёный с правкой. Роль: unit и
      verify `ui.editor.*` 1025 / 0, 93 класса. Оркестратор: дифф прочитал, пробник удалён, новых комментариев нет;
      `testDebugUnitTest --rerun --tests 'app.tessera.ui.editor.*' -Proborazzi.test.verify=true` — 1025 / 0, 93 класса;
      комментарий «the screen's bar follows…» в `place()` сначала убрал, потом вернул дословно: он есть в `HEAD`
      (стр. 117), в диффе выглядел новым из-за перестановки строк — существующие комментарии не трогаем.
- [x] Затем qa (очередь на эмулятор): перепроверка багов 1–3, вариант `NativeTableOpenDrawnTest` с двумя таблицами,
      перемер находки 4, ассерт `aSelectedCellTellsTalkBackItIsSelected` под выбранное свойство, недоснятые скрины Tessera.
      Итог (qa `062fc553`, отчёт qa-2, load 5–13): баги 1, 2, 3 — исправлены на устройстве (classic: верх панели только
      вниз; checkable/checked у выбранной, у 11 остальных нет; прыжка нет 6 / 6). `NativeTableOpenDrawnTest` 2 / 0 (вариант
      с двумя таблицами: места [408, 216] = оверлеи); `NativeTableFormatTest` 6 / 1 (`theSelectionMode…` — сдвиг
      прокрутки, новый баг); `NativeTableFormatShotsTest` 5 / 1 (`rowsGrowWithTheFontScale` — меряет границы узла
      доступности с расширением зоны касания, не сетку). Тёплые открытия: пусто на 1.5 с 1 из 10 (было 7 из 10 при load
      35–90). Холодные старты 10 / 10 с оверлеем — стойкая пустота: механизм закрыт в Robolectric, на устройстве не
      воспроизвелась (это не доказательство исправления при частоте 1 из 19). Голос TalkBack не пойман. Ввод: дошло
      53–70 из 200 символов в обеих заметках — не проверено (нужен контроль). Новые: сдвиг прокрутки при входе в режим
      с клавиатурой (3 / 3), подсветка выбора не видна в Tessera light neutral / sage — оркестратор открыл
      `crop-table-palettes-7b.png` и `mode-scroll-jump.png`, подтверждает.

### Chunk 7c — feature: сдвиг прокрутки и подсветка (`msg-feature-12.md`)

- [x] Сдвиг прокрутки при входе в режим с клавиатурой: корень (кто пишет `scrollY`), правка в корне, Robolectric с IME-вставками.
      Закрыто в Chunk 7f (ворота на `bringPointIntoView`), на устройстве — qa-7 и оркестратор 12-07. Попытка 7c (feature e9b028a8, 2026-12-05): `setSelection(ps)` в `beginSelection` до `hideSoftInputFromWindow`, тест
      `TableSelectionScrollTest` красный без правки (1680 → 0) и зелёный с ней. На устройстве НЕ закрыто (qa-3, 21 из 21 жеста с
      клавиатурой): заметка встаёт в одно и то же место (Tessera «Name» 941–946, classic 866) при любом начальном, сдвиг идёт ещё при
      видимой клавиатуре, протяжка выбирает не те ячейки (10 из 10); один случай протяжки в Tessera ушёл в начало заметки (1217 → 1652).
      Правка 7c не убрала прокрутку к каретке, а сменила её цель: редактор подводит абзац таблицы. Тест 7c зелёный, потому что
      таблица в нём стоит ровно там, куда её подводит редактор, а `scrollY` проверялся только после ухода клавиатуры. Дальше — Chunk 7d.
- [x] Подсветка выбора видна во всех схемах (Tessera 4 × light/dark, classic), контраст ≥ ~1.2 по кадру; только `TableBlockEditor`;
      Roborazzi + light neutral / sage, golden выбора — оркестратор.
      Итог: `TableCellSelection` — `colorScheme.primary` @ 25% (приём выделения текста `NoteBody`), контраст по отрисованному кадру
      1.32 (warm light) … 1.95 (neutral dark), было 1.05–1.11 в светлых Tessera. `TableSelectionContrastTest` (10 схем) красный
      на `secondaryContainer` в 4 светлых Tessera, зелёный с правкой. Альфу 0.25 оставил оркестратор (вопрос feature «снизить до 0.20»).
      Приёмка оркестратором: `gw.sh :app:compileDebugKotlin :app:testDebugUnitTest --rerun --tests 'app.tessera.ui.editor.*'
      -Proborazzi.test.verify=true` — `всего 1038, упало 6` (только `TableSelectionScreenshotTest`, по замыслу; `*_compare.png`
      просмотрены: 4 старых кадра — новый цвет, 2 новых без golden). Golden `table_selection_{light,dark,light_neutral,light_sage}`,
      `classic_table_selection_{light,dark}` записаны `recordRoborazziDebug --tests '…TableSelectionScreenshotTest'`, verify класса 6/0.
- [x] Затем qa: сдвиг (Tessera и classic, и высота панели classic при входе в режим с клавиатурой), подсветка по палитрам,
      `rowsGrowWithTheFontScale` — мерить сетку строк, ввод 200 символов с контролем (строка с пробелами / база).

### Chunk 7d — сдвиг прокрутки: тест по причине устройства, потом правка

- [x] Фаза 1, feature (`msg-feature-13`, только `app/src/test`): `TableSelectionScrollTest` переписан — таблица выше / ниже места,
      куда редактор подводит абзац таблицы, проверки сразу после долгого нажатия при видимой клавиатуре, после ухода клавиатуры,
      после выхода по Done и Back; протяжка; короткая заметка; панель classic на промежуточных вставках клавиатуры.
      Итог (принял оркестратор 2026-12-05): `всего 9, упало 8` на текущем коде, красные на шаге 1 при (а) и (б); единственный
      писатель `scrollY` — `TextView.onPreDraw → bringPointIntoView`; запуск — `setSelection(ps)` из 7c (контроль: каретка уже на
      абзаце — записи нет); уход в начало заметки — тот же писатель в короткой заметке; протяжка неверна из-за сдвига на шаге 1;
      панель classic — скачок 32 px на последнем шаге (`ime` 40 → 0).
- [x] qa до правки (`msg-qa-4`): Back на APK базы d8e45f7 против ветки; тест на устройстве с положениями таблицы, красный на ветке;
      стеки писателя `scrollY` на устройстве.
      Итог (qa 19538a2d, принял оркестратор 2026-12-05 20:30): Back прыгает к началу заметки и на базе без фичи (Tessera 4 из 5,
      classic 2 из 3) — не от фичи. Писателей два: (1) `TextView.onPreDraw → bringPointIntoView(ps)` от парковки 7c, таблица в
      полосу 725…902 px, 22 из 22 в тестах, есть и без клавиатуры («Name» 597 → 725); (2) `TextView.onLayout →
      bringPointIntoView(62)` — отложенная прокрутка `mDeferScroll` от тапа, её тратит `onLayout` ухода клавиатуры (прыжок к
      началу заметки; тот же писатель у Back на базе). Новые тесты `NativeTableFormatTest.aLongPressWithTheKeyboardUp…` и
      `…AfterAFingerScroll…` красные на ветке, ловят только (1). Решил оркестратор: (1) чинит фича (фаза 2); (2) — давняя ошибка
      редактора, вне фичи, в финальный отчёт пользователю как отдельная задача.
- [x] Фаза 2, feature (`msg-feature-14`, после отчёта qa — прод не меняется, пока qa собирает): в `beginSelection` снять выделение
      редактора вместо `setSelection(ps)` (решил оркестратор: после выхода каретки нет до тапа); панель classic —
      `navigationBars.exclude(ime)` при `selecting`. Все тесты фазы 1 зелёные, откат краснит.
      Итог (feature 1d03863a, принял оркестратор 2026-12-05 21:15): `beginSelection` → `editor.releaseSelection()`;
      в `TesseraEditText` состояние «нет каретки» обработано: `putSelection` (сеттер `editable`, `setMarkdown`, undo/redo не ставят
      каретку в 0), `tableCommand` (команды панели таблицы берут `ps`, выделение не ставят), `command` без каретки отказывает,
      печатные клавиши / Enter / Del / Tab и вставка без каретки глотаются; `NoteBody.caretRectOf` без каретки — `null`. Classic:
      `windowInsets = navigationBars` при `selecting` — `exclude(ime)` дал двойное вычитание (колонка панели уже под `imePadding`,
      поглощённые вставки предка дают `max(0, 72 − ime)`). `TableSelectionScrollTest` 15/15, откат краснит 13 из 15.
      Приёмка оркестратором: `gw.sh :app:compileDebugKotlin :app:testDebugUnitTest --rerun --tests 'app.tessera.ui.editor.*'
      -Proborazzi.test.verify=true` — `всего 1052, упало 0; классов 95`, красных кадров нет. Новых комментариев нет.
      Для финального ревью: `commitText` от IME без каретки идёт в `BaseInputConnection.replaceText` и вставит в 0 (клавиатура
      в режиме и после выхода скрыта — край).
- [x] qa после правки: тот же тест на устройстве зелёный, ручные прогоны 3 из 3 в Tessera и classic, протяжка выбирает ячейки под пальцем.
      Закрыто qa-7 (сборка 7f) и оркестратором на сборке 7h.
      Попытки: 12-05 21:02 (qa 57685fe2) и 12-07 00:33 (7e232aa1) — первая упала на недельном лимите, вторую оркестратор
      остановил до правок финального ревью (Chunk 7e), эмулятор погашен. Перепроверка 7d и 7e — одним заходом после 7e.

### Chunk 7e — находки финального ревью (`msg-feature-15`)

Финальное ревью (новая сессия 6b3a0bdc → 34fdd418, 12-07 00:35): 1 блокер, 1 заметно, остальное чисто (круговой формат,
старые заметки, утечки, порядок фокуса, undo/redo, слои, дизайн-система, тесты без ослаблений).

- [x] Блокер: после режима выбора чекбокс не переключается (`toggleCheckAt` → `command` без каретки отказывает), то же через
      TalkBack и у вставки картинки. Решил оркестратор: все вызывающие `command` делятся на «над кареткой» (отказ без каретки)
      и «над явным местом» (работают без каретки, каретку не создают); картинка без каретки — в конец заметки, каретка после неё.
      Итог (feature f29de120, принял оркестратор 12-07 01:20): `tableCommand` → `commandAt(ps, op)`; через него `toggleCheckAt`,
      `replaceImageSrc`, `replaceTable`, `deleteObjectAt`, `moveTable`; `insertObject` без каретки — в конец заметки. Таблица
      19 вызывающих `command` — в отчёте `msg-to-orchestrator-feature-15.md`.
- [x] Заметно: текст от IME без каретки уходил в позицию 0 (заголовок) — `commitText`/`setComposingText` без выделения и без
      composing-региона отбрасываются.
      Итог: `TesseraInputConnection.noCaret()` в обоих `commitText` (после `enter`) и в обоих `setComposingText`.
      Приёмка оркестратором: `TableSelectionScrollTest` 19 (откаты краснят свои 3 и 1 тест), `gw.sh :app:compileDebugKotlin
      :app:testDebugUnitTest --rerun --tests 'app.tessera.ui.editor.*' -Proborazzi.test.verify=true` — `всего 1056, упало 0;
      классов 95`, красных кадров нет. feature удалила существующий комментарий в `TesseraInputConnection.kt` («the wrapper of
      API 33 hands this one to the target…») — оркестратор вернул его дословно с прежними пустыми строками.
- [x] qa: перепроверка 7d (`msg-qa-5`) плюс чекбокс после режима и ввод IME после режима на устройстве.
      Итог (qa 7891dc9e, 12-07 03:08): писателя `onPreDraw` нет, `NativeTableFormatTest` 8/0, `…ShotsTest` 5/0,
      `NativeTableGestureTest` 5/0 (тест `aLongPressInACellSelectsAWord` поправлен по спеке §203 — сначала фокус в ячейке;
      оркестратор сверил, ассерт не ослаблен); панель classic без скачка; чекбокс и строчный ввод IME без каретки работают.
      НО: (1) состояние «нет каретки» — Shift, Ctrl, стрелки, PASTE и клавиша Back ставят каретку в 0 (`QwertyKeyListener`),
      заметка уходит к началу, Shift+буква и Ctrl+V пишут в заголовок; (2) отложенная прокрутка `onLayout →
      bringPointIntoView(62)` теперь единственное движение и ломает протяжку в Tessera в 7 из 9 (в classic 0 из 24).

### Chunk 7f — смена подхода: ворота на `bringPointIntoView` вместо «нет каретки» (`msg-feature-16`)

Решил оркестратор 12-07 (после advisor): состояние «нет каретки» не сходится — фреймворк превращает выделение −1 в 0 в трёх
местах (`BaseInputConnection.replaceText`, `TextView.paste`, `QwertyKeyListener.onKeyDown`). Оба писателя `scrollY` идут через
`TextView.bringPointIntoView(int)`. Второй писатель (отложенная прокрутка) ломает главный жест фичи — берём в объём для режима.

- [x] Сначала тест, красный на текущем коде по второму писателю (отложенное смещение + вход в режим с клавиатурой, протяжка).
      Итог (feature 5523e9ad): на коде 7e красные deferred Done / Back (`scrollY 1019 -> 353`, стек `TextView.onLayout →
      bringPointIntoView`, как у qa) и протяжка (`[3]`, как у qa 7 из 9). `mDeferScroll` сеется рефлексией, проход без
      запроса — ручной `layout` (кандидат на уборку: хрупко; на устройстве проверяет qa).
- [x] Ворота: пока режим выбора и до первого действия пользователя в тексте после него `TesseraEditText` не догоняет каретку;
      каретка остаётся, где была (без парковки и без снятия). Отложенное смещение тратится под воротами.
      Итог: `scrollHold` None / InMode / AfterMode; `bringPointIntoView(int)` под воротами `false`; опускаются в
      `beginSelection`, `exitSelection` → AfterMode, поднимаются касанием редактора, клавишей кроме Back, изменением текста вне
      `guard`; `onCellFocus` снимает их до парковки.
- [x] Код «нет каретки» 7d/7e убран (недостижим); панель classic и подсветка остаются. `TesseraInputConnection.kt` и `NoteBody.kt`
      равны базе; в `TesseraEditText` против базы — только ворота и `plannedTableHeight` 32.
- [x] Обратное решение в тестах: «каретки нет» → «каретка прежняя, набор встаёт в каретку» (записано, не ослабление):
      7 тестов переписаны (список в `msg-to-orchestrator-feature-16.md`), `TableSelectionScrollTest` 29; откат ворот краснит 13.
      Приёмка оркестратором: `gw.sh :app:compileDebugKotlin :app:testDebugUnitTest --rerun --tests 'app.tessera.ui.editor.*'
      -Proborazzi.test.verify=true` — `всего 1066, упало 0; классов 95`, красных кадров нет; новых и удалённых комментариев нет.
- [x] qa: протяжка Tessera (сценарий 7 из 9) и матрица клавиш qa-5 с новым ожиданием.
      Итог (qa 7a74273b, 12-07 06:04): `NativeTableFormatTest` 8/0, `…ShotsTest` 5/0, `NativeTableGestureTest` 5/0; протяжка с
      клавиатурой Tessera 9 из 9 на месте (в qa-5 — 2 из 9), без клавиатуры и classic — на месте, выбор `[3, , 1, green]`;
      jdb: при входе 4 вызова `bringPointIntoView` под `InMode` (один — отложенная прокрутка из `onLayout`), `scrollY` не
      менялся. После выхода все клавиши, вставка, IME пишут в каретку (41 прогон), Shift/Ctrl/Alt её не двигают; чекбокс,
      выход тапом, фокус ячейки, формат после переоткрытия — как надо. Вопрос qa (аппаратная клавиатура и
      `show_ime_with_hard_keyboard 1`: модификатор поднимает экранную клавиатуру, и заметка доводит каретку над ней; без режима
      так же) — решил оркестратор: обычное поведение, принято. Back без режима — 3 из 3 прыжок, как на базе (отдельная задача).
- [x] Новое финальное ревью новой сессией по изменённому участку (прошлое ревью смотрело код, который убираем).
      Итог (review-final-2 e5336fe1, 12-07 03:57): 0 блокеров, 2 заметно; путей, где ворота застревают, не нашло (все выходы
      из режима идут через `exitSelection`, включая удаление таблицы, смену формы, фокус ячейки, только чтение). Заметно:
      (1) аппаратная клавиатура в режиме пишет в каретку вне экрана — решил оркестратор: клавиша, действующая на текст,
      закрывает режим (кроме модификаторов, Back, Esc, отмены/повтора, Ctrl+C); (2) нет теста, что ворота открываются.

### Chunk 7g — находки ревью изменённого участка (`msg-feature-17`, после отчёта qa 7f)

- [x] Клавиша, действующая на текст, в режиме закрывает режим (`TableOverlayHost.dispatchKeyEvent`); тесты.
      Итог (feature 8d48f0ee): `actsOnText` — печатные, Enter, Del, Forward Del, Tab, стрелки, Home/End/PageUp/PageDown,
      Ctrl/Meta + V, X, A, B, I, U закрывают; модификаторы, Back, Esc, Ctrl+Z/Y/Shift+Z, Ctrl+C — нет.
- [x] Тест: после выхода первое действие в тексте снова ведёт к каретке; фокус ячейки — к таблице.
      Итог: 6 тестов, `TableSelectionScrollTest` 35; откаты (`userActed` в `onKeyDown` / наблюдателе, `scrollModeEnded` → InMode,
      закрытие в `dispatchKeyEvent`, `releaseScrollHold` в `onCellFocus`) краснят свои тесты; feature: `1072 / 0`.
- [x] На устройстве — оркестратор (12-07 06:26–06:31, emulator-5580): протяжка Tessera при «Name» 1150 и 600 — заметка на месте,
      выбор `[3, , 1, green]`; НО `input keyevent KEYCODE_A` в режиме (каретка в тексте, `show_ime_with_hard_keyboard 1`)
      записал «a» в каретку, а режим не закрылся — клавиша ушла через IME (`commitText`), мимо `dispatchKeyEvent`. → Chunk 7h.

### Chunk 7h — любая правка текста пользователем в режиме закрывает режим (`msg-feature-18`)

- [x] Правка текста не под `guard` в `InMode` закрывает режим (все пути ввода: IME, голос, вставка); правки самого режима — нет.
      Итог (feature 264c5b95): `TesseraEditText.onEditInSelectionMode` из наблюдателя текста (`!guarded` и `InMode`), хост
      закрывает режим; `dispatchKeyEvent` 7g остался для клавиш без правки текста. Новых и удалённых комментариев нет.
- [x] Тесты `commitText` / `setComposingText` в режиме; откат краснит. `TableSelectionScrollTest` 37; feature: `1074 / 0`.
      Ctrl+C убран из `shift_and_undo_in_the_mode_keep_it_and_the_note_still`: в Robolectric Ctrl+C без выделения вставляет «c»
      (артефакт среды) — решил оркестратор: не ослабление ради зелёного, обещание проверено на устройстве (ниже).
- [x] Оркестратор на устройстве (12-07 06:52–, emulator-5580, `show_ime_with_hard_keyboard 1`): протяжка Tessera «Name» 1150 ×2,
      600, 1350 — на месте, выбор `[3, , 1, green]`; в режиме `KEYCODE_A` — режим закрыт, «a» в каретке 411, заметка на месте;
      `input text xy` (через IME) — режим закрыт, текст в каретке; Ctrl+C и Ctrl+Z — режим остаётся, текст прежний; стрелка
      влево — режим закрыт, каретка 728. Полный прогон: `gw.sh :app:compileDebugKotlin :app:testDebugUnitTest --rerun
      -Proborazzi.test.verify=true` — `всего 2345, упало 10; классов 239`, все 10 — `SettingsScreenshotTest` (6) и
      `ClassicSettingsScreenshotTest` (4), строка версии в golden (старый долг).

### Финал — оркестратор

- [x] Полный `testDebugUnitTest --rerun` и `verifyRoborazziDebug` — числа против базы.
      Итог (12-07, после 7h): `всего 2345, упало 10; классов 239`; все 10 — скриншоты настроек со строкой версии в golden;
      на базе d8e45f7 (`tcf-base`) те же два класса — `всего 16, упало 10` — старый долг, golden не перезаписаны.
      Устройство (emulator-5580): `NativeTableFormatTest` + `NativeTableFormatShotsTest` + `NativeTableGestureTest` — `всего 18,
      упало 0`; ручной главный сценарий и клавиши в режиме — в Chunk 7h.
      Предварительный прогон после 7c (оркестратор, 2026-12-05 17:38): `gw.sh :app:testDebugUnitTest --rerun
      -Proborazzi.test.verify=true` — `всего 2309, упало 10; классов 239`. Все 10 — `SettingsScreenshotTest` (6) и
      `ClassicSettingsScreenshotTest` (4): в golden строка «Tessera 0.10.0», в приложении 0.11.2 (бамп `chore(release): 0.11.2`
      на базе). Старый долг, к фиче не относится, golden не перезаписаны. Повторить после qa 7c.
- [x] Сам на устройстве: главный сценарий через adb (Chunk 7h, 12-07 06:52–07:28).
- [x] Финальное ревью новой сессией `review`: review-final (вся ветка, 1 блокер + 1 заметно → 7e, затем код ушёл в 7f) и
      review-final-2 (изменённый участок 7f, 0 блокеров, 2 заметно → 7g; дыра 7g на устройстве → 7h). 7g/7h — около 30 строк,
      принял оркестратор по коду, тестам с откатами и на устройстве.
- [ ] Коммит, merge — по команде пользователя.

## 6. Строки

Берутся: `toolbar_bold`, `toolbar_italic`, `toolbar_underline`, `toolbar_strikethrough`.

| Ключ | en | ru |
| --- | --- | --- |
| `table_plain` | Plain text | Обычный текст |
| `table_align_left` | Align left | По левому краю |
| `table_align_center` | Align center | По центру |
| `table_align_right` | Align right | По правому краю |
| `table_selection_close` | Done selecting | Закончить выбор |
| `table_cell_selected` | Selected | Выбрана |

## 7. Открытые вопросы и кандидаты на уборку

- Mac-клиент — отдельная задача (промт пользователю дан); до неё Mac показывает `**x**` буквально и стирает `align`.
- Кандидат на уборку: `MarkdownPreview.stripTableMarkup` делит строку и по `\|`.
- Копия спеки в основном чекауте удалена (2026-12-04): канон — в worktree.
