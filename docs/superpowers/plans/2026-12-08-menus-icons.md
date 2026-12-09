# План: меню группами и иконки Fluent Filled

Спека: `docs/superpowers/specs/2026-12-08-menus-icons-design.md` (канон — в этом worktree).
Worktree `~/.config/superpowers/worktrees/notes/menus-icons`, ветка `feature/menus-icons` от `feature/note-cover`
(`6394486`, release 0.15.1). Исполняет команда сессий (`/feature-team`), оркестратор принимает каждый срез сам.

## 1. Источники

- Спека выше. Ревью спеки — сабагент: проход 1 (10 проблем: формы групп по замеру скрина, размеры expressive-пункта,
  тесты с иконками и `material-icons-core`, `defaultWidth` у `_20_filled`, имена свойств, панели на `TesseraPopup`,
  обводка `ic_link.xml`, фиксация пунктов в экране, служебная рамка MingCute, перебор глифов), проход 2 — одобрено.
  Всё закрыто правками 2026-12-08.
- Скрины пользователя — `.claude/local/menus-icons-ref/user/`:

  | NN | файл | экран | состояние | тема |
  | --- | --- | --- | --- | --- |
  | 01 | `01-editor-menu-now.jpg` | редактор, меню «⋯» | сейчас | dark |
  | 02 | `02-folder-menu-now.jpg` | боковая панель, меню папки | сейчас | dark |
  | 03 | `03-target-grouped-menu.jpg` | чужое приложение, меню группами | образец | dark |
  | 04 | `04-target-finder-icons.jpg` | Finder, боковая панель | образец стиля иконок | light |

- Ресёрч наборов — `.claude/local/menus-icons-ref/icon-research/REPORT.md`, `tables.md`, PNG-сетки там же.
- Макетов в `design/mockups` под фичу нет: видимое — из скринов 03 и 04 и чисел спеки.

## 2. Спека против образца, как делаем

| Расхождение | Решение |
| --- | --- |
| На скрине 03 иконки контурные (это иконки чужого приложения) | иконки — Fluent Filled по всему приложению, как велел пользователь по скрину 04 |
| На скрине 04 иконки цветные (акцент Finder) | оттенки прежние (спека О9) |

Решения пользователя (2026-12-08, дословно): запрос и ответы в шапке спеки.

## 3. Решения

- D1. Данные не меняются: Room, Firestore, хранимые ключи `EntityIcon` (`lucide:<ключ>`) прежние.
- D2. Порядок работ — так, чтобы диффы golden не смешивались (совет advisor 2026-12-08):
  1. иконки — замена один к одному, без правки размеров, оттенков и раскладки;
  2. запись golden по иконкам;
  3. меню группами;
  4. запись golden по меню.
- D3. Слияние с Chunk 8 обложки. Ветка стоит на `6394486`; Chunk 8 (подпись Unsplash) идёт в `feature/note-cover`
  и трогает `NoteCoverLayer.kt`, `strings.xml`, `NoteEditorCoverLayerTest`, 12 golden `ui/editor/cover`.
  - До `git merge --ff-only feature/note-cover` в этом worktree (после коммита Chunk 8, по слову пользователя)
    нельзя: правки в `ui/**`, правки `NoteEditorCoverLayerTest`, запись любых golden.
  - Можно сразу: объект `TesseraIcons`, лицензии, замены в `core/ui/**` и их тестах.
  - Сделано 2026-12-08 ~21:57: Chunk 8 закоммичен по слову пользователя (`229490f`, `7fd5c4b`, `e3d2fa3`),
    `git merge --ff-only feature/note-cover` в этом worktree прошёл (база теперь `e3d2fa3`, 0.15.2).
- D4. API меню M3 expressive (`DropdownMenuPopup`, `DropdownMenuGroup`, `MenuDefaults.groupShape/itemShape/GroupSpacing`,
  `DropdownMenuItem(shape = …)`) по `javap` выглядит публичным, но `javap` показывает `internal` так же.
  Первый шаг Chunk 3 — пробная компиляция и один снимок Roborazzi.
  - Если API недоступен, запасной путь: обычный `DropdownMenu` с прозрачным контейнером (`containerColor =
    Color.Transparent`, без тени) и `Surface` на группу с формами `RoundedCornerShape` из `MaterialTheme.shapes`
    (large 16dp снаружи, small 8dp у стыков), зазор 2dp. Решение — в отчёт роли и сюда.
  - Числа 44dp, 20dp, 2dp и цвет контейнера роль сверяет с исходником material3 1.5.0-alpha18 и пишет в отчёт.
- D5. Глифы в коде генерирует разовый скрипт роли `ui` в `.claude/local/menus-icons-ref/tools/`, исходные SVG —
  в `.claude/local/menus-icons-ref/svg/`. Скачивание — из npm (`@fluentui/svg-icons@1.1.347`, пакет MingCute),
  без личных данных в запросах.

## 4. Реестр компонентов

| Элемент | Поиск (codebase-memory / код) | Решение | Роль |
| --- | --- | --- | --- |
| Меню группами | `DropdownMenu` — 4 места (`NoteEditorScreen`, `DrawerFolderList`, `MembersSheet` ×2); `TesseraPopup` — модальная карточка с Haze, не меню у кнопки; своих меню в `core/ui/tessera` и `core/ui/components` нет | новый `TesseraMenu` (`core/ui/tessera/TesseraMenu.kt`), данные `TesseraMenuItem` | ui |
| Набор иконок | `EntityIcon` (каталог, Lucide), прямые импорты Lucide и Material в 25 файлах main; своего объекта иконок нет | новый объект `TesseraIcons` (`core/ui/tessera/icons/`) | ui |
| Плитка ссылки Aztec | `res/drawable/ic_link.xml` | правка пути и заливки на месте | feature |

## 5. Срезы

Модель ролей `ui` и `feature` — `--model sonnet`, `qa` и `review` — без флага.
Правило пользователя во всех брифах: в коде никаких новых комментариев; существующие не трогать; ставший ложным —
перечислить в отчёте.

Владение файлами вне таблицы ролей (решил оркестратор, 2026-12-08):
- `app/src/main/assets/licenses/` — `ui`;
- `res/drawable/ic_link.xml` — `feature`;
- тесты с иконками: `core/ui/tessera/{ClassicShowcaseScreenshotTest, TesseraBottomSheetTest, TesseraBottomActionBarTest,
  TesseraTopBarTest}` — `ui`; `ui/settings/components/{ClassicSettingsTilesTest, SettingsTilesTest}`,
  `ui/notes/components/TesseraSwipeableNoteCardScreenshotTest` — `feature`; androidTest `TesseraSwipeableNoteCardTest` — `qa`;
- скрипт и SVG в `.claude/local/menus-icons-ref/` — `ui`.

### Chunk 1 — `ui`: объект `TesseraIcons`, лицензии, замены в `core/ui` (можно до слияния, D3)

- [ ] Скрипт `.claude/local/menus-icons-ref/tools/` и SVG `.claude/local/menus-icons-ref/svg/`: Fluent по приложению A
  спеки, MingCute `bird`, `flower`, `list-minus`. Правила I3–I5 спеки (24dp, viewport из `viewBox`, `evenodd`,
  отброс путей `fill="none"`, `SolidColor(Color.Black)`, `autoMirror`, без hex и комментариев).
- [ ] `core/ui/tessera/icons/TesseraIcons.kt` (можно несколькими файлами), имена свойств по I3.
- [ ] `assets/licenses/FluentSystemIcons-MIT.txt`, `assets/licenses/MingCute-Apache-2.0.txt` (тексты из пакетов).
- [ ] `EntityIcon`: каталог на `TesseraIcons`, ключи прежние.
- [ ] Все прочие иконки в `core/ui/**` — один к одному на `TesseraIcons` (размеры и `tint` не трогать). Тесты `core/ui`
  из списка выше — тоже.
- [ ] Тесты: `TesseraIconsTest` (рефлексия по геттерам: строится, viewport > 0, `defaultWidth` 24dp, есть путь);
  каталог `EntityIcon` — каждый ключ даёт вектор из `TesseraIcons`; `TesseraIconsSheetScreenshotTest` — сетка всех
  глифов с подписью имени свойства под каждым, light и dark (без golden — запишет оркестратор).
- Готово, когда:
  - `gw.sh :app:compileDebugKotlin :app:compileDebugUnitTestKotlin` зелёный;
  - `gw.sh :app:testDebugUnitTest --tests 'app.tessera.core.ui.*'` — числа, красные только скриншот-тесты;
  - `gw.sh :app:verifyRoborazziDebug --tests 'app.tessera.core.ui.*'` — красные golden разнесены по классам;
  - в `core/ui/**` и его тестах нет импортов `com.composables.icons.lucide` и `androidx.compose.material.icons`;
  - отчёт: пакет и версия MingCute, имена файлов SVG, глифы вне приложения A (если были).
- Итог: принят 2026-12-08 ~21:15 (`report-ui-1`). 168 глифов (165 Fluent `@fluentui/svg-icons@1.1.347`, 3 MingCute
  `@mingcute/svg@3.1.0`), `Glyph.kt` + генерируемый `TesseraIcons.kt`, `autoMirror` у 12. `EntityIcon` (94 ключа),
  `MembersSheet`, `TesseraNoteCard`, 4 теста `core/ui` переведены. Текст лицензии Fluent оркестратор заменил на
  оригинальный `LICENSE` репозитория `microsoft/fluentui-system-icons` (в tarball его нет). Оркестратор:
  `compileDebugKotlin` + `compileDebugUnitTestKotlin` + `verifyRoborazziDebug --tests 'app.tessera.core.ui.*'` —
  `>> gw тесты: всего 217, упало 20, ошибок 0, пропущено 0; классов 41`. Красные: `ClassicShowcaseScreenshotTest` 16,
  `TagAppearanceScreenshotTest` 2, `TesseraIconsSheetScreenshotTest` 2 (новый). Лист глифов и compare боковой панели
  просмотрены: меняется только рисунок иконок. Golden — после слияния (D3). Ложными стали KDoc `EntityIcon.kt` со
  словом «Lucide» (около строк 20 и 50–60), имена `LucidePrefix` и т. п. прежние.

### Chunk 2 — `feature`: замены иконок в `ui/**` (после слияния, D3)

- [x] Все иконки `ui/**` (21 файл main) — один к одному на `TesseraIcons`, размеры и `tint` не трогать.
  `MoreVert`/`MoreHoriz` — `TesseraIcons.MoreVertical`/`MoreHorizontal` по скину, как сейчас.
  Принято 2026-12-08 ~23:20 (`report-feature-1`). Изменено 22 файла main, их больше, чем 21: такова фактическая выборка импортов. В 8 местах скрипт оставил `if (classic) X else X` с одинаковым глифом в обеих ветках; оркестратор свернул их до `X` механической правкой.
- [x] `res/drawable/ic_link.xml` — путь Fluent `link_24_filled`, `fillColor` вместо `stroke*` (I10). Комментарий `ic_link.xml:2` («Lucide `link`…») теперь ложный, не тронут.
- [x] Тесты `ui/settings/components/*TilesTest`, `TesseraSwipeableNoteCardScreenshotTest` — на `TesseraIcons`.
  Оркестратор: `compileDebugKotlin` + `verifyRoborazziDebug --tests 'app.tessera.ui.*'` — `>> gw тесты: всего 1699, упало 167, ошибок 0, пропущено 0; классов 160`. По JUnit XML все 167 — скриншот-классы. Гейт `grep` Lucide/Material в `app/src/main` и `app/src/test` пуст.
- Готово, когда:
  - компиляция main и unit-тестов зелёная;
  - `gw.sh :app:testDebugUnitTest --tests 'app.tessera.ui.*'` — числа, красные только скриншот-тесты;
  - `verifyRoborazziDebug --tests 'app.tessera.ui.*'` — красные golden разнесены по пакетам;
  - в `app/src/main` нет импортов Lucide и Material icons.

Оркестратор после Chunk 1 и 2: запись golden по пакетам (`recordRoborazziDebug --tests '<пакет>.*'`). Открыть
в каждом пакете `*_compare.png`: лист глифов целиком; по одному классу на экран (список, боковая панель, редактор
с панелью формата, настройки, шторки); все compare, где меняется что-то кроме иконок (размер строки, сдвиг текста),
— стоп и разбор. 10 старых красных golden настроек (номер версии) перезапишутся заодно — в отчёт.

- [x] Golden записаны 2026-12-08 ~23:15. Перед записью оркестратор открыл compare:
  - `format_bar_native_active_light`, `drawer_light`, `cover_picker_failed_tessera_dark`;
  - `classic_notes_list_light`, `note_cover_classic_light_tags`, `classic_settings_signed_in_light`, `tessera-showcase-light`;
  - раньше — листы глифов и `TesseraMenu`.

  Везде меняются только глифы. В настройках ещё сменилась строка версии (0.10.0 → 0.15.2): это старый долг, перезаписан заодно.

  Запуск: `recordRoborazziDebug --tests 'app.tessera.ui.*' --tests 'app.tessera.core.ui.*'` — `>> gw тесты: всего 1927, упало 2, ошибок 0, пропущено 0; классов 203`. Изменено 185 golden, добавлены каталоги новых классов `TesseraIconsSheet` и `TesseraMenu`. Упали два перф-теста: `TypingPerfTest` и `TesseraEditTextLinkTest.manyBareAddresses…`. Шли параллельно второй Gradle и эмулятор, load average 19–25. Отдельно они прошли: 51, упало 0.

### Chunk 3 — `ui`: компонент `TesseraMenu` и меню `MembersSheet`

- [ ] Шаг 1 (D4): пробный вызов `DropdownMenuPopup { DropdownMenuGroup { DropdownMenuItem(shape = …) } }` — компиляция
  и один снимок Roborazzi; иначе запасной путь D4.
- [ ] `TesseraMenu(expanded, onDismissRequest, groups, modifier, offset)`, `TesseraMenuItem(text, onClick, icon,
  destructive, testTag)`; M1–M8 спеки.
- [ ] `MembersSheet`: меню роли участника (роли + «удалить участника» опасным) и меню роли приглашения — на `TesseraMenu`.
- [ ] Тесты Robolectric `TesseraMenuTest`: пустая группа не рисуется; число карточек; закрытие раньше действия;
  опасный пункт `colorScheme.error` в обоих скинах; тест-тег. Существующие тесты `MembersSheet` зелёные.
- [ ] `TesseraMenuScreenshotTest`: три группы с опасным пунктом, light и dark, оба скина (без golden).
- Готово, когда: компиляция; `testDebugUnitTest --tests 'app.tessera.core.ui.*'` — числа; verify `core.ui.*` разнесён;
  в отчёте — какой путь (expressive или запасной) и сверенные числа.
- Итог: принят 2026-12-08 ~21:20 (`report-ui-2`). Путь expressive: API публичный, компиляция и снимок прошли, запасной
  D4 не нужен. Числа по байткоду и замеру: `GroupSpacing` 2dp, иконка 20dp, высота пункта на тач-экране 48dp
  (44dp — только при мыши или стилусе), фон группы по умолчанию `surfaceContainerLow`, тень Level2. Карточки
  `surfaceContainerLow` сливались с фоном (dark Tessera, light classic) — оркестратор поставил
  `containerColor = surfaceContainerHigh` в `TesseraMenu` (спека О12) и поправил О10. `MembersSheet` — оба меню на
  `TesseraMenu`. ui: `verifyRoborazziDebug --tests 'app.tessera.core.ui.*'` — 228, упало 24 (20 из Chunk 1 и 4 новых
  `TesseraMenuScreenshotTest`). Оркестратор после своей правки: `verifyRoborazziDebug` по `TesseraMenuTest`,
  `TesseraMenuScreenshotTest`, `MembersSheet*` — `>> gw тесты: всего 16, упало 4, ошибок 0, пропущено 0; классов 3`
  (4 — новые кадры меню без golden), кадры просмотрены.

### Chunk 4 — `feature`: меню редактора и папки

- [x] Меню «⋯» редактора — `TesseraMenu`, три группы по спеке, `menuHadCover` остаётся в экране, тест-теги прежние,
  `HorizontalDivider` убраны.
- [x] `FolderActionsMenu` — `TesseraMenu`, иконки `Pencil`, `FolderAdd`, `Trash` (спека О5), «удалить» опасным.
  Принято 2026-12-08 ~23:55 (`report-feature-2`, копия `052e4b8b`).
  - Меню редактора — группы «обложка · доступ · удаление». «Удалить» и «удалить у всех» опасные в обоих скинах (M4), поэтому `deleteTextColor`/`deleteIconTint` убраны. Дубли `overflowVisible = false` в `onClick` убраны.
  - `FolderActionsMenu` — две группы, параметр `deleteColor` убран.
  - Новые тесты: `NoteEditorMenuGroupsTest` (9) и `FolderActionsMenuTest` (5). Существующие не менялись, `the_menu_keeps_its_items…` зелёный.
  - Роль перенесла вместе с блоком существующий комментарий «A private note is deleted right away…»; текст прежний.
  - Оркестратор: `compileDebugKotlin` + `verifyRoborazziDebug --tests 'app.tessera.ui.editor.*' --tests 'app.tessera.ui.notes.*'` — `>> gw тесты: всего 1587, упало 2, ошибок 0, пропущено 0; классов 136`. Оба падения — `AppearanceScreenshotTest.drawerMenuLight/Dark`. Compare просмотрены: группы, иконки, «Delete» красный, меню выровнено по правому краю «⋮» и больше не вылезает за drawer.
  - Golden: `recordRoborazziDebug --tests 'app.tessera.ui.notes.AppearanceScreenshotTest'` — 16, упало 0, изменено 2.
- Готово, когда: компиляция; `testDebugUnitTest --tests 'app.tessera.ui.editor.*' --tests 'app.tessera.ui.notes.*'`
  — числа, без ослабления (`the_menu_keeps_its_items_while_it_closes_after_removing_the_cover` зелёный);
  verify тех же пакетов разнесён.

Оркестратор: запись golden меню по классам, compare открыть все (их немного).

### Chunk 5 — `qa`: устройство

- [x] androidTest `TesseraSwipeableNoteCardTest` — на `TesseraIcons`.
  - Итог (report-qa-1, 2026-12-09). Гейт grep по `app/src/androidTest` пуст, `compileDebugAndroidTestKotlin` зелёный, класс 9/0.
- [x] Четыре меню в обоих скинах, light и dark: снимки рядом со скрином 03 (`.claude/local/menus-icons-ref/qa/`),
  замер зазора, углов, высоты пункта по снимку; риск фона (спека, «Проверка»).
  - report-qa-1. Новые `MenusScreenShotsTest` (4/0) и `MenusAppShotsTest` (4/0).
  - Две находки в `TesseraMenu`:
    - зазора между группами нет (0dp вместо `GroupSpacing`): `DropdownMenuPopup` в alpha18 его не ставит;
    - иконка 24dp вместо 20dp (О10).
  - Углы 16/8dp, пункт 48dp, `surfaceContainerHigh`, error у опасных — по спеке.
  - Правка оркестратора 2026-12-09:
    - `Spacer(Modifier.height(MenuDefaults.GroupSpacing))` перед группами со второй;
    - `Icon(…, Modifier.size(MenuDefaults.LeadingIconSize))`;
    - тест `TesseraMenuTest.groupsAreSeparatedByTheGroupSpacing`, 8/0; без `Spacer` 8/1.
  - verify `ui.*` + `core.ui.*` — 1942, упало 6. Все 6 — меню: `TesseraMenuScreenshotTest` ×4, `AppearanceScreenshotTest.drawerMenu*` ×2. Compare просмотрены.
  - Golden: `recordRoborazziDebug --tests TesseraMenuScreenshotTest --tests AppearanceScreenshotTest` — 20/0.
  - Перезамер (report-qa-2): зазор 2.0dp на 32 швах, иконка 19.8–20.4dp, углы 16/8dp; `MenusScreenShotsTest` 4/0, `MenusAppShotsTest` 4/0.
    Склейки `vs03-*-fixed.png` просмотрены оркестратором.
  - Узел пункта с иконкой после фикса 44dp при шаге 48dp — значения M3 по умолчанию, как у пункта без иконки (О10). Решение оркестратора 2026-12-09.
  - Низкие находки — решение оркестратора 2026-12-09:
    - пункт без иконки 44dp при шаге 48dp — значения M3 по умолчанию (О10);
    - контраст карточки в light — `surfaceContainerHigh` остаётся (О12): карточку отделяют зазор и тень, на новых golden различима;
    - шторка действий заметки — вне объёма, кандидат на уборку.
- [x] Проход по экранам в light и dark (список, боковая панель, редактор и панель формата, настройки, шторки участников
  и обложки, корзина): нет пустых мест, нет чёрных квадратов, стрелки и отступы смотрят верно.
  - Итог report-qa-1. `ClassicShotsTest` × 4 вида, по 5/0. Шторка обложки × 3, по 1/0; classic dark — метода нет.
  - Чёрных квадратов и пустых мест нет.
- [x] Прогон существующих классов, где есть меню: тесты редактора с overflow, папок, участников — каждый класс
  отдельно через `gw.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<класс>`.
  - report-qa-1. Зелёные:
    - `NoteEditorOverflowMenuTest` 3/0, `NoteEditorScreenTest` 3/0;
    - `TagFolderAppearanceShotsTest` 6/0, `IconPickerTest` 7/0;
    - `NoteCoverViewerTest` 2/0, `NoteCoverMotionTest` 5/0, `NativeEditorRacesTest` 11/0;
    - `FolderReorder*AppTest` по 5/0.
  - Красные, не прод:
    - `TagFolderAppearanceTest` 5/1 — предпосылка «портфель Lucide контурный» устарела;
    - `FolderCleanup*AppTest` по 6/1 на высоком `Pixel_9_Pro` — тесты под `Small_Phone`.
  - Оба — в msg-qa-2, закрыты report-qa-2.
    - `TagFolderAppearanceTest`. Глиф в панели сравнивается с эталонными рендерами `TesseraIcons.Folder`/`Briefcase` (IoU ≥ 0.8 и запас ≥ 0.15) вместо «портфель пустой внутри».
      Класс 5/0, мутант «ждём папку» красный. Дифф просмотрен оркестратором: строже старой проверки.
    - `FolderCleanup*AppTest` на `Small_Phone` — 6/0 и 6/0, среда.
- Устройство — эмулятор по очереди (`.claude/local/emulator-queue.md`); телефон пользователя (`127.0.0.1:15555`) не трогать.
- Отчёт — `docs/superpowers/qa/menus-icons-design-diff.md` и `report-qa-N.md`.

### Chunk 6 — зависимости (только по апруву пользователя)

- [ ] Удалить `libs.icons.lucide`, `libs.material.icons.core`, `libs.material.icons.extended` из `app/build.gradle.kts`
  и `libs.versions.toml`; полная компиляция всех source set и полный unit-прогон. Сделает оркестратор.

## 6. Строки

Новых строк нет: тексты пунктов меню прежние.

## 7. QA и финал

- QA — Chunk 5.
- Финал по шагу 8 `/feature-team`: полный unit-прогон с `--rerun`, полный `verifyRoborazziDebug`, on-device сам,
  финальное ревью новой сессией `review`, advisor, отчёт пользователю. Коммит — по команде.
- [x] Полный прогон, 2026-12-09: `gw.sh :app:compileDebugKotlin :app:verifyRoborazziDebug --rerun` — `>> gw тесты: всего 2869, упало 0, ошибок 0, пропущено 0; классов 274`.
- [x] Устройство (оркестратор, `emulator-5580`, debug-сборка с фиксом `TesseraMenu`):
  - «⋯» личной заметки без входа: 2 группы (обложка · удаление), зазор виден, «Delete note» красный;
  - меню папки в панели: 2 группы, зазор, «Delete» красный, удаление через диалог прошло;
  - шторка новой папки — глифы Fluent Filled.
  - Возврат: `app.tessera` удалён; `stylus_handwriting_enabled` удалён → `null`; `show_ime_with_hard_keyboard` 0; эмулятор погашен.
  - Тесты фичи на устройстве — сам, по одному классу: `TagFolderAppearanceTest` 5/0, `MenusScreenShotsTest` 4/0, `MenusAppShotsTest` 4/0.
    `show_ime_with_hard_keyboard` 0 и `stylus_handwriting_enabled` null проверены после перезагрузки AVD.
- [x] Финальное ревью — новая сессия `e23b6036` (report-review-1): блокеров и «заметно» нет.
  - Вне диффа: `.claude/rules/tessera.md:51` велит брать иконки из Lucide или material-icons. Правило пользователя, правка — по его слову.
  - Кандидат на уборку: параметр `offset` у `TesseraMenu` никто не передаёт.

## 8. Открытые вопросы и кандидаты на уборку

- Высота пункта меню на тач-экране 48dp, иконка 20dp (спека О10) — сверено на устройстве (report-qa-2): шаг 48dp, узел 44dp, иконка 20dp.
- После Chunk 6 из APK уйдут Lucide и material-icons-extended (release без R8, их dex сейчас целиком в APK) — размер
  APK было → стало в отчёт.
- Слияние с note-cover после 2026-12-08: там коммиты `cfb0785`, `8da0b06`, `af6ee93`, `61a1203` (0.16.0 (31)). Работа menus-icons не закоммичена, поэтому забрать их можно только после коммита menus-icons, по команде пользователя.
  - Ожидаемые конфликты: `SettingsScreen.kt` (строка версии), `ImageSelectionOverlay.kt` (иконка поворота и клип ручек), `NoteEditorScreen.kt` (меню и хост подписи), план note-cover.
  - Новая шторка `HiddenSettingsSheet.kt` использует `Lucide.EyeOff`. В `TesseraIcons` такого глифа нет, роль ui добавляет Fluent `eye_off_24_filled` (свойство `EyeOff`). Гейт I6 без этого не пройдёт.
  - После слияния golden настроек и выделения картинки перезаписывает оркестратор с фильтром.
