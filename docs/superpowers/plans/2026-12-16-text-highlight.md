# План: цветное выделение текста маркером

Спека: `docs/superpowers/specs/2026-12-15-text-highlight-design.md` (канон — в этом worktree), R1–R63, П-1–П-32.
Worktree `~/.config/superpowers/worktrees/notes/text-highlight`, ветка `feature/text-highlight` от `master` (`39983ba`).
Разведка кода (file:line по всем слоям меток): `<чекаут>/.claude/local/text-highlight/recon.md`.

## 1. Источники

- Спека выше. Пишет и ведёт роль `product`; ревью-цикл — сабагент продакта.
- Опора, согласованная с пользователем раньше: спека нативного редактора `2026-11-06-native-editor-design.md` — §2 этап 3
  «цветное выделение (5 цветов)», §4 модель и канон меток, §5.2 запись `<mark class="purple|pink|orange|mint|blue">…</mark>`,
  §5.3 запасная форма, §6.6 typing attributes, §6.8 буфер.
- Макета нет: `design/mockups/screens/` удалены в `f9d9a8e`, кадров нет. Таблица кадров не составляется; `qa` сверяет
  настоящие экраны с числами и словами спеки, а не с кадром.
- Эталоны кода:
  - метка с параметром — `Mark.Link`: `resolvedLinks` (NoteDoc.kt), `MarkOps.setLink`/`removeLinks`, `TypingAttributes.applyLinks`
    и `oldLinks`, `EditRules.applyLink`, `FormatState.link`/`canLink`, тесты `TesseraEditTextLinkTest`;
  - модалка над панелью — `MarkdownFormatMenu` (`TesseraPopup`, `clearFocusOnDismiss = false`), её тесты и скриншоты;
  - кружки — `core/ui/components/TesseraColorDots.kt` (Chunk 1);
  - цвета — `accentRoles(AccentColor)` (`core/ui/theme/AccentRoles.kt`);
  - заливки абзаца — `QuoteSpan`, `MonoSpan` (`LineBackgroundSpan`, `engine/spans/BlockSpans.kt`);
  - Compose-тест экрана с IME — `TableBarLeaveTest.dispatchInsets` (memory `compose-test-rule-gesture-artifact`).

## 2. Спека против макета, как делаем

Макета нет, расхождений нет. Слова пользователя — спека §1. Решения продакта П-1…П-32 — спека §8. Вопросы пользователю
(Mac-клиент, жёлтый) — спека §9; работа идёт по дефолтам продакта.

## 3. Решения (решил оркестратор, 2026-12-16)

- **D1. Модель.** `Mark.Highlight(color: HighlightColor)` — `data class` в `core/text/notedoc/NoteDoc.kt`;
  `enum class HighlightColor(val cssClass: String) { Purple("purple"), Pink("pink"), Orange("orange"), Mint("mint"), Blue("blue") }`
  там же. ОДИН вид метки со значением (как `Link`), а не пять видов: у символа не больше одного цвета (R11).
  Room и Firestore не меняются: контент — строка (R35).
- **D2. Канон (`normalizeInline`).** Маркеры идут своим путём `resolvedHighlights` по образцу `resolvedLinks`: одинаковые
  цвета, которые касаются или перекрываются, сливаются; из пересекающихся разных побеждает начавшийся раньше, проигравший
  обрезается. Правило 2 (обрезка по пробелам) к маркеру НЕ применяется (П-11): пробелы по краям хранятся. Правило 3:
  маркер на части кода обрезается по границам кода, маркер, накрывающий код целиком, остаётся (R15, R31); правило 12
  (суррогаты) — как у всех. `rank` — маркер последним среди простых меток.
- **D3. Диалект.** `tagAt` узнаёт ровно `<mark class="X">` (X из `cssClass`, двойные кавычки, один пробел, нижний регистр)
  и `</mark>`; всё остальное — литерал (R36). У `Tag` исходный текст (`raw` из источника, не из имени): непарный тег
  с атрибутом возвращается литералом целиком; длина тега — по исходнику. Вложенный `<mark …>` (открыт внутри открытого
  `<mark …>`) делает литералом ВСЮ вложенную конструкцию: внешний открывающий, внутренний и оба `</mark>` — текст как есть,
  без окраски (R36, столбец «как проверить»: видимый текст = исходная запись символ в символ). Уточнено оркестратором
  2026-12-16 после Chunk 2: прежняя формулировка «литерал — только внутренний тег» оставляла окраску внешней пары. `openToken`/`closeToken` в обеих формах (основной и fallback) пишут
  `<mark class="x">` / `</mark>` (сейчас fallback дал бы `</m>`). `writeRank`: маркер снаружи `<u>`; ссылка, как и сейчас,
  снаружи всех меток (`emit`). Литерал `<` в fallback по-прежнему экранируется `\<`; R36 проверяется как
  `parse(serialize(parse(md))) == parse(md)` и «видимый текст = исходная запись».
- **D4. Отрисовка в движке.** `HighlightMarkSpan(color)` — `MarkSpan` + `LineBackgroundSpan`, без `bgColor`. Рисуется в
  проходе фона `Layout` (после заливок абзаца, ДО подсветки выделения и текста — R32, R33), поэтому от порядка
  «выделение / фон run'а» не зависит. Горизонталь куска строки — из `Layout` хоста (`getPrimaryHorizontal` по диапазону
  спана на этой строке; спан получает доступ к `Layout` от хоста). Вертикаль — текстовая строка абзаца без отступов
  абзаца сверху и снизу (`LineHeightSpan`/Spacing: зазор над заголовком, padding пунктов и цитаты, `lineSpacingExtra`) — R24.
  Маркер лежит над заливкой цитаты независимо от порядка установки спанов (тест: цитата включена после окраски).
  Под маркером `CodeMarkSpan` свой фон не ставит (R31), `LinkMarkSpan` и `AutoLinkSpan` красят текст `textColor` с
  подчёркиванием только на окрашенной части (R29): признак «под маркером» выставляет хост после каждой правки и при
  `build`, тест на обе стороны. Цвет текста не меняется (R26). Если `LineBackgroundSpan` не даёт нужного (например, нет
  доступа к `Layout` без хрупкости) — запасной путь: хост рисует прямоугольники в `onDraw` до `super.onDraw`; выбор и
  причина — в отчёт.
- **D5. Цвета.** Цвет маркера = `accentRoles(accent).container` той же схемы и скина (R25): Purple→`AccentColor.Purple`,
  Pink→`Pink`, Orange→`Orange`, Mint→`Teal`, Blue→`Blue`. Новых hex нет, тема не меняется. В движок — полем
  `EditorStyle.highlightColors` (5 ARGB, дефолт для тестов), собирает `NoteBody.rememberEditorStyle`. Спан читает цвет из
  текущего стиля хоста на каждом кадре, поэтому смена темы перекрашивает без пересоздания (R28, тест через `reapplyTheme`).
  Кружок карточки залит той же функцией (R56) — одна функция `highlightFill(color)` в `ui/editor/components`.
- **D6. Операции.** `MarkOps.setHighlight(a, b, color)`: граница внутри инлайн-кода расширяется до границ кода (П-24, R15);
  снять все маркеры на [a,b), затем `add(Highlight(color))` по `eligibleRanges` (моно и объекты не красятся — R20), без
  обрезки пробелов (R11). `removeHighlights(a, b)` — «Нет», с тем же расширением по коду (R14, R15).
  `EditRules.applyHighlight(color?)` — один `command` = один шаг истории; если документ не меняется (тот же цвет, «Нет» на
  неокрашенном) — без шага (R12, R23). Выбор цвета без выделения — только typing (R16), без шага. «Выбрать всё» по
  2 000 абзацам < 2 с (R38).
- **D7. Набор.** Маркер в `TypingAttributes` — одно семейство со значением: продолжение на конце окрашенного (R17), правило
  по умолчанию после переноса каретки (R18), Enter → абзац без окраски (R19); в снимке `beforeChange` цвет каждого
  заменённого символа (по образцу `oldLinks`), в `afterChange` восстанавливается — правки IME не снимают окраску (R22);
  `toggle` для маркера — замена значения, «Нет» — снятие семейства. `insertDoc` (вставка фрагмента Tessera) снимает маркер
  на вставленном и кладёт маркеры фрагмента; простой текст и `commitText` — по правилам набора (R63). `splitMarksAt` (Enter) —
  generic, тест.
- **D8. Состояние панели.** `FormatState.highlight: HighlightSelection` (`None` / `Single(color)` / `Mixed`) по R9 без моно,
  объектов и переводов строк; `highlightActive` по R2; `canHighlight` — как `canLink` (R3) и `false`, когда каретка без
  выделения внутри кода (R54).
- **D9. Карточка и экран.** `HighlightMenu` в `ui/editor/components` на `TesseraPopup` (как «⋯», `clearFocusOnDismiss = false`).
  Отметка и действие — от ТЕКУЩЕГО `formatState`/выделения, цель не запоминается (П-31, R57). Открытие закрывает системную
  панель выделения и «⋯», не схлопывая выделение (R5, R50, R55); закрытие — по R10, R47–R50, R58–R61; второй тап двойного
  тапа поглощается (R13, П-25). Окраска — сразу, без анимации (R62); карточка — анимирована (R51).
- **D10. Ячейки таблиц.** Чтение и запись — сами через `parseInline`/`serializeInline` после D2–D3. `CellMarkColors` +=
  цвета маркера, `markStyle` даёт `background` маркера (R43); ссылка и код под маркером — как D4 (R44). `FORMAT_MARKS` не
  трогаем: «Обычный» маркер не снимает (R46). Набор внутри и на конце окрашенного в ячейке — как Ж (`growsAtEnd`, R45).
  Кнопки маркера в панели таблицы нет.
- **D11. Текст вне редактора.** Один набор тегов диалекта в `core/text`: `MarkdownPreview.DIALECT_TAG` += каноничный
  `<mark class="…">` пяти цветов и `</mark>`; незнакомый `<mark>` остаётся текстом (R39). `SmartSearch` токенизирует тело
  без тегов диалекта, тег не разрывает слово (R40). `ClipboardBridge`, экспорт, только чтение — кода не трогаем, только тесты
  (R41, R42).
  Уточнено оркестратором 2026-12-16 после ревью Chunk 2 (report-review-1 №1): снятие тегов регексом (`stripDialectTags`)
  расходится с разбором редактора (строки, `\`, code span, fence, ячейки, вложенность). Два инварианта:
  (А) тег `<mark …>`/`</mark>` снимается в превью, AutoTitle и поиске тогда и только тогда, когда разбор редактора этой строки
  или ячейки ставит его в пару (токенизатор и `pairTags` из `InlineMarkdown`, не второй регекс);
  (Б) для тела без `<mark` вывод превью, AutoTitle и поиска — ровно прежний (старые ассерты не меняются, только добавляются).
  Расхождение превью старых тегов `<u>/<b>/<i>/<s>` с редактором (fence, code span) было до фичи — не трогаем, кандидат на уборку.
- **D12. Кружки.** Перенесены в `core/ui/components/TesseraColorDots.kt` (Chunk 1, принят): `ColorDot(fill, content)`.
  Галочка — `content` акцента (R7, П-29). Плавная галочка (R66) — необязательный `animateCheck: Boolean = false` у
  `ColorDot`/`NoColorDot` (Chunk 1б): по умолчанию прежнее поведение, оформление тега и папки не меняются; `HighlightMenu`
  передаёт `true`. Начальное состояние — `selected` первой композиции, галочка появляется вместе с карточкой.
- **D14. Карточка и выключенная кнопка.** Карточка видима только при `canHighlight` (R64, П-34): кнопка выключилась
  (моно, объект, каретка в коде) — карточка закрывается тем же путём, что и по R10.
- **D13. Очерёдность.** Пишущие роли по очереди: `ui` (Chunk 1) → `feature` (Chunk 2 → 3 → 4) → `qa` (Chunk 5). `data` не
  нужна. Chunk 2 добавляет `Mark.Highlight` и сразу закрывает все исчерпывающие `when` минимально (компиляция);
  отрисовка — Chunk 3.

## 4. Реестр компонентов

| Элемент | Поиск (codebase-memory) и что нашёл | Решение | Роль |
| --- | --- | --- | --- |
| Кнопка «Маркер» на панели | `FormatToggle` в `EditorFormatBar.kt` (обе ветки скина) | берём `FormatToggle`, кнопка после «Ссылки» | feature |
| Иконка маркера | `TesseraIcons` (Fluent Filled, спека иконок I1–I3), глифа не было | `TesseraIcons.Highlight` (Fluent `highlight_24_filled`) — сделано, Chunk 1 | ui |
| Карточка «Маркер» | `MarkdownFormatMenu` → `TesseraPopup(…, clearFocusOnDismiss = false)` | новый `HighlightMenu` в `ui/editor/components` на `TesseraPopup`, заголовок как у «⋯» | feature |
| Кружки цветов и «Нет» | `ColorDot`/`NoColorDot`/`DotSlot` были private в `AppearancePopup.kt` | перенесены в `core/ui/components/TesseraColorDots.kt`, `fill`/`content` (Chunk 1) | ui |
| Цвет маркера | `accentRoles(AccentColor)` → `container` | берём, маппинг `HighlightColor → AccentColor` в `ui/editor/components` (D5) | feature |
| Спан маркера | `MarkSpan`-семейство в `engine/spans/MarkSpans.kt`; `QuoteSpan`/`MonoSpan` — `LineBackgroundSpan` | новый `HighlightMarkSpan` (D4) | feature |
| Фон маркера в ячейке | `CellMarkColors`, `markStyle` в `TableCellText.kt` | расширяем полем и веткой (D10) | feature |

## 5. Срезы

Уровни: **unit** — JVM/Robolectric; **Roborazzi** — golden пишет оркестратор; **on-device** — `qa`.

### Chunk 1 — `ui`: глиф, кружки, контраст

- [x] `TesseraIcons.Highlight`; `core/ui/components/TesseraColorDots.kt`; `AppearancePopup` на импорт; `HighlightContrastTest`,
  `TesseraColorDotsTest` — принят 2026-12-16 00:37: unit 16/0, verify Appearance + ClassicNotesPopups 22/0 (report-ui-1).
- [x] Доработка R27: Material You 3 seed × 4 `ThemeStyle` × l/d в обоих скинах — 58 схем, принято 01:05, `--rerun` 4/0 (report-ui-2).
- R: R27 (unit), R7 — контраст галочки (unit; пиксель — Chunk 4), R53 — размер слота (Compose).

### Chunk 1б — `ui`: плавная галочка (R66)

- [x] `animateCheck: Boolean = false` у `ColorDot`/`NoColorDot` (D12); тесты при остановленных часах: `true` — промежуточный
  кадр при появлении и уходе, первая композиция с `selected` — галочка сразу; `false` — без промежуточного кадра. verify
  `AppearanceScreenshotTest` + `ClassicNotesPopupsScreenshotTest` — 0 красных (msg-ui-3 → report-ui-3). Принят 2026-12-16
  01:52: unit TesseraColorDotsTest + HighlightContrastTest 19/0, verify 22/0.
- [x] Рамка classic при `animateCheck = true` — альфа по `TesseraMotion.smoothSpring()`, дефолт прежний (ревью №2, msg-ui-4 →
  report-ui-4). Принято 2026-12-16 03:20: TesseraColorDotsTest 19/0, verify 22/0.
- R: R66 (компонент, Compose unit); экранная часть R66 (карточка) — Chunk 4.

### Chunk 2 — `feature`: модель, диалект, превью, поиск (только unit)

Зона: `core/text/**`, `ui/**` (только минимальные ветки `when` для компиляции), тесты.

- [x] D1, D2, D3, D11; генератор `NoteDocFixtures.markKinds` дополнен маркерами всех цветов, с пробелами на краях
  (иначе property-тест пуст). Принято 2026-12-16 03:55 после доработок: вложенный `<mark>` целиком литерал (report-feature-2),
  превью/AutoTitle/поиск по разбору редактора, тело без `<mark` = база (report-feature-4, report-feature-6), ревью №1–№6 закрыты.
  Числа: мой прогон 03:46 core.text + Search + маркер движка 609/0; роль после правки поиска 490/0; перепроверка — прогон Chunk 4.
- [x] Чек-лист тихих пропусков (recon 1б) — каждый пункт с тестом: `normalizeInline` не выбрасывает маркер; `tagAt` с
  атрибутом; длина тега по исходнику; `literalOf` непарного тега с атрибутом; `pairTags` по имени `mark` и вложенный
  `<mark>`; `tagMark` не даёт Strike; `closeToken` fallback; `rank`/`writeRank`; `DIALECT_TAG`.
- Готово, когда (R · тест · уровень):
  - R35 · round-trip в `NoteMarkdownTest`/`InlineMarkdownTest` (рядом с метками, ссылками, кодом, внутри них, поверх кода,
    пробелы по краям) + `NoteMarkdownPropertyTest` с маркерами · unit;
  - R36 · каждый случай литерала, включая абзац в fallback · unit;
  - R37 · 10 000 маркеров и 10 000 незакрытых `<mark class="pink">` < 2 с · unit;
  - R39 · `MarkdownPreviewTest`, `AutoTitleTest` · unit;
  - R40 · `SmartSearchTest` («словочасть», «pink», «mark», «class», «park», «glass», незнакомый `<mark>`) · unit;
  - модель для R11/R21 (один цвет на символ после `normalize`, пробелы по краям сохраняются) и R15 (часть кода обрезается,
    код целиком остаётся) · `NoteDocNormalizeTest` · unit;
  - маркер + литеральные `*`, `\`, `<` в одном абзаце (fallback) перечитывается · unit.

### Chunk 3 — `feature`: движок

Зона: `ui/editor/engine/**`, тесты.

- [x] D4, D6, D7, D8; `EditorStyle.highlightColors`; `EngineFuzz.marksOfPanel` дополнен маркерами (замена цвета, «Нет»).
  Принято 2026-12-16 08:28 (report-feature-3/4/7, ревью-2 закрыто, R67): свой прогон `ui.editor.*` + `core.text.*` `--rerun`
  1908/0, 131 класс, все EngineFuzz* зелёные; полоса — `getSelectionPath` с клипом по строке (RTL/bidi); golden
  `HighlightScreenshotTest` 15 + `EditorFormatBarNativeScreenshotTest` 3 записаны после просмотра.
- Готово, когда:
  - R2, R3, R9, R54 (состояние) · `FormatStateTest` · unit;
  - R11, R12, R14, R15, R20, R23, R38, R62 · `TesseraEditTextHighlightTest` (по образцу `TesseraEditTextLinkTest`) · unit;
  - R16, R17, R18, R19 · `TypingAttributesTest` · unit;
  - R21 · Editable → `content` → Editable, отмена/повтор, внешнее обновление на сценариях R11–R20 · unit;
  - R24, R26, R29, R31, R42 · отрисовка в Bitmap / `TextPaint` (Robolectric): углы и края строки = цвет маркера, зазоры
    абзаца ≠; маркер над заливкой цитаты; цвет текста; ссылка/URL под маркером; код под маркером; `editable = false` · unit;
  - R28 · смена `editorStyle` (`reapplyTheme`) → новый цвет, документ и `canUndo` прежние · unit;
  - R41 · `ClipboardBridgeTest` · unit; R63 · `onTextContextMenuItem(paste)` и `commitText` · unit;
  - R22 → qa (Gboard); R30 → qa (тап по ссылке); R32, R33 → qa (PixelCopy); R34 → qa (первый кадр).
  - R67 (вставка кода из Tessera внутрь окрашенного кода — код сохраняет цвет прежнего, П-35) · `TesseraEditTextHighlightTest`
    через `onTextContextMenuItem(paste)` · unit — msg-feature-6 вместе с находками report-review-2 (RTL-полоса, метрики, тесты);
  - Все `EngineFuzz*` зелёные: после Chunk 2 красные 5 сидов (генератор с маркерами, вставка даёт два цвета на символе) —
    закрываются D6/D7, генератор и оракул не ослабляются.

### Chunk 4 — `feature`: панель, карточка, экран, ячейки

Зона: `ui/**`, `res/**`, тесты.

- [x] Принято 2026-12-16 08:58 (report-feature-5/7/8, ревью-3 закрыто кроме №8 — уборка): свой прогон `--rerun` 9 классов
  Highlight*/Table* 250/0, ранее `ui.editor.*` + `core.text.*` 1908/0; verify Highlight/FormatBarNative/NoteBodyTable/TableCellFormat
  25/0; golden 18 записаны 08:28. R4, R5, R13, R55, R59, R65 → qa.
  Кнопка на панели (оба скина), `HighlightMenu`, связка в `NoteEditorScreen` (D9), `NoteBodyActions.applyHighlight`,
  `rememberEditorStyle` цвета, строки en/ru, ячейки (D10).
- Готово, когда:
  - R1 · `EditorFormatBarNativeTest` в обоих скинах (порядок Strikethrough → Link → Highlight) + Roborazzi панели;
  - R3, R54 · Compose `enabled = false`; R52 · семантика кнопки;
  - R6, R9, R52, R53, R56, R7 (пиксель галочки) · Compose-тесты карточки в обоих скинах и темах;
  - R8 · Compose 360dp, `fontScale = 1.3`, кружки внутри карточки и экрана;
  - R10, R47, R48, R49, R50, R57, R58, R60, R61 · Compose-тесты экрана с IME-инсетами (`TableBarLeaveTest.dispatchInsets`);
  - R51 · тест при остановленных часах;
  - R64 · Compose-тест экрана: карточка открыта → каретка в моно-абзац / выделена картинка / каретка в коде → карточки нет (D14);
  - R66 · Compose-тест экрана при остановленных часах по столбцу «как проверить» спеки (смена отметки и открытие карточки);
  - R25 · unit: цвет фона = `accentRoles(...).container` схемы;
  - R43, R44, R45, R46 · unit ячейки;
  - Roborazzi: карточка light/dark × оба скина; абзацы с пятью цветами, заголовок, пункт, отмеченный пункт, цитата, ссылка
    и код в окраске; только чтение; ячейка;
  - R4, R5, R13, R55, R59 → qa.
- Ожидаемо красные golden (панель получила кнопку): `EditorFormatBarNativeScreenshotTest`, `MarkdownFormatMenuScreenshotTest`,
  `NoteEditorScreenshotTest`, `ClassicNoteEditorScreenshotTest`, `NoteCoverScreenshotTest`, `ClassicListDetailScreenshotTest` —
  каждый `*_compare.png` смотрит оркестратор; отличие только в кнопке «Маркер».

### Chunk 5 — `qa`: устройство

- [x] Эмулятор — по разрешению пользователя 2026-12-16 10:51 отдельный временный `Tessera_TH` на emulator-5590, очередь 5580 не ждали.
- [x] On-device тесты по инвариантам (memory `verify-myself-e2e-feature-driven`, `compose-test-rule-gesture-artifact`,
  `device-e2e-gotchas`): R4, R5, R13, R22, R30, R32, R33, R34, R55, R59, R65 (ручки, `UiAutomation.takeScreenshot()`);
  сценарии спеки §3 целиком.
- [x] Из ревью движка (report-review-2): цена кадра — заметка 2 000 абзацев с маркерами, мигающая каретка и скролл,
  `dumpsys gfxinfo` против той же заметки без маркеров (№2); `hideSelectionPanel` — панель закрыта, выделение и подсветка на месте
  (№9, вместе с R5, R55, R65).
- [x] Скрины без макета: light/dark × 4 палитры × оба скина, шрифт ×1.3, только чтение, ячейка; таблица в
  `docs/superpowers/qa/text-highlight-design-diff.md` против чисел и слов спеки.
- Принят 2026-12-16 14:39 (report-qa-1): функциональных багов против R нет; NativeEditorHighlightDeviceTest 5/0, HighlightCardAppTest 9/0,
  HighlightGboardAppTest 3/0, HighlightMotionAppTest 3/0, HighlightReadOnlyShotTest 1/0, кадры 108. Мой прогон на 5590
  (DeviceTest + CardAppTest) 14/0, главный сценарий руками через adb — ок (manual/01–09).
- Решения оркестратора 2026-12-16 по находкам qa:
  - скорость открытия (×1.4) и первой клавиши (×1.6–2) — «как есть»: порог 300 мс красный и без маркеров, старый
    `NativeEditorPerfTest` тоже красный на этом хосте (нагрузка до 224); замер на телефоне — в «не проверено»; П-39 продакта;
  - бледные кружки classic light и близкие тона — продакту → R68 (обводка `outline`), П-37, П-38, В3;
  - R22 (один промах Gboard из 7, не повторился) — не баг;
  - R51/R66 на устройстве не доказать при нагрузке хоста — закрыты unit-тестами при остановленных часах;
  - R68 отдан `feature` с расширением зоны на `core/ui/components/TesseraColorDots.kt` (`ColorDot(outline: Color? = null)`,
    дефолт прежний) и `HighlightContrastTest`; принят 15:20 (report-feature-10/11): unit 54/0, golden `HighlightScreenshotTest` 15
    перезаписан после просмотра compare (изменились только `highlight_classic_card_light/dark`).

### Финал (шаг 8)

- [x] Полный unit + полный verify; устройство сам; новое финальное ревью; приёмка продакта. Итог 2026-12-16 16:29: unit `--rerun`
  3169/0 (286 классов), verify всего набора 3169/0, свежих compare нет; на 5590 мой connected 14/0 и главный сценарий руками;
  финальное ревью report-review-final-1 разобрано (Б1 закрыт 10:02); продакт — 68 из 68 (report-product-4, report-product-5).
- [x] advisor; повтор на устройстве после R68 (10/0); коммиты; отчёт 2026-12-16.

## 6. Строки

| Ключ | en | ru |
| --- | --- | --- |
| `editor_highlight` | Highlight | Маркер |

Подписи кружков — существующие `color_purple`, `color_pink`, `color_orange`, `color_teal`, `color_blue`, `appearance_color_none`
(через `colorLabelRes`).

## 7. QA и финал — см. Chunk 5 и «Финал».

## 8. Открытые вопросы и кандидаты на уборку

- Вопросы пользователю — спека §9 (Mac-клиент, жёлтый), в финальный отчёт.
- Кандидаты на уборку: порядок импортов `AppearancePopup.kt` (report-ui-1); превью и поиск снимают `<u>/<b>/<i>/<s>` регексом
  иначе, чем редактор (fence, code span, `\`, ячейки) — было до фичи (report-review-1 №1, D11).
- Ещё кандидаты (решил оркестратор, 2026-12-16):
  - `FormatToggle` панели формата меняет подложку скачком, без анимации — общий для всех кнопок, было до фичи (report-review-3 №8);
  - «Ссылка» не закрывает «⋯» (`openLink` мимо `closing`) — было до фичи (report-review-3);
  - `TypingAttributes`: `removeHighlights`/`putHighlight`/`applyHighlights` повторяют цикл ссылок `removeLinks`/`setLink`/`applyLinks` —
    общий `cutAround(…, pick)` трогает старый код ссылок (report-review-final-1 З2);
  - перестановка импортов в файлах движка (EditRules, EngineEditable, FormatState, TesseraEditText) при правках фичи.
