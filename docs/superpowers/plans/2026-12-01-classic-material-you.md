# Классический Material You — план

> **Для ролей:** исполнение — командой сессий `feature-team` (оркестратор + data / ui / feature / qa / review).
> Каждая роль ведёт свой Chunk по TDD (`.claude/agents/android-senior.md`), шаги отмечает чекбоксами в отчёте.
> Коммитов нет — только по команде пользователя (rules «Стиль»).

**Цель:** переключатель «Классический Material You» в «Оформлении»: включён — всё приложение рисуется штатным
Material 3 baseline (обои + стиль схемы, Roboto, `Shapes()`, `MotionScheme.standard()`, штатные компоненты, адаптивный
list-detail на широких окнах); выключен — ровно как сейчас.

**Архитектура:** префа `classicMaterial` (DataStore) → `TesseraTheme(classic)` ставит обычный `MaterialTheme` и
`LocalClassicMaterial`; общие компоненты `core/ui/**` и экранные куски `ui/**` ветвятся по флагу в штатный M3-аналог;
пользовательские цвета — через резолвер `accentRoles`; на expanded-ширине — `ListDetailPaneScaffold`.

**Стек:** Kotlin, Compose Material3 1.5.0-alpha18, `material3.adaptive` (layout + navigation, через BOM), MDC color
utilities (уже в зависимостях), Hilt, DataStore, JUnit5/Robolectric/Roborazzi, instrumented `HiltTestRunner`.

Worktree: `/Users/vorislove/.config/superpowers/worktrees/notes/classic-material`, ветка `feature/classic-material`
(от `master` `0433439`). Граф: `Users-vorislove-.config-superpowers-worktrees-notes-classic-material`.
Токены M3 (эталон чисел): `.claude/local/classic-material-ref/m3/tokens/*Tokens.kt` (из sources material3 1.5.0-alpha18).

---

## 1. Источники

- Спека: `docs/superpowers/specs/2026-12-01-classic-material-you-design.md` (далее «спека»).
- Макет: **нет** (`design/mockups/screens` удалён в `f9d9a8e`). Эталон видимого — штатные компоненты M3 и токены
  (спека §4). Сверка — настоящие экраны против таблицы токенов, скрины пользователю.

| NN | Экран | Состояние | Источник |
| --- | --- | --- | --- |
| 01 | Оформление | переключатель выкл / вкл (строки фона скрыты) | спека §2 |
| 02 | Шторка темы | classic: режим + стиль, без палитр/AMOLED/dynamic | спека §2 |
| 03 | Список | список и плитка, ExtendedFAB, теги-FilterChip, пустой, снекбар | спека §5 |
| 04 | Список | режим выделения — контекстный TopAppBar | спека §5 |
| 05 | Поиск | SearchBar развёрнут: история, фильтры | спека §5 |
| 06 | Дровер | папки, вложенность, активный пункт | спека §5 |
| 07 | Редактор | TopAppBar, текст (заголовки, чекбоксы, ссылка-карточка), BottomAppBar форматирования, панель таблицы | спека §5 |
| 08 | Попапы | папка, вид тега, теги, ссылка, markdown, фильтры поиска | спека §5, §7 |
| 09 | Шторки / диалоги | действия заметки, язык, участники, удаление | спека §5 |
| 10 | Настройки / Лицензии | LargeTopAppBar, группы-ListItem | спека §5 |
| 11 | Шаринг | окно `ShareReceiverActivity` | спека §5 |
| 12 | Планшет | expanded: заглушка, открытая заметка, подсветка | спека §6 |

## 2. Спека против макета, как делаем

Макета нет — расхождений нет. Решения пользователя (2026-12-01) — спека §1 дословно: «M3 baseline (Рекомендую)»;
«Обои + стиль схемы»; «Ветки в компонентах (Рекомендую)»; на вопрос о раскладке списка — «вообще все приложение»
(раскладка §5 спеки — решение оркестратора по умолчанию, показана в утверждённом дизайне); «Утверждаю + планшеты»;
«Разрешаю adaptive (Рекомендую)»; «Worktree (Рекомендую)».

## 3. Решения D1…Dn

- **D1. Префа.** `classicMaterial`, DataStore-ключ `classic_material`, дефолт `false`, только локально. Room и
  `firestore.rules` не меняются.
- **D2. Тема.** `TesseraTheme(classic: Boolean = false)` в обеих перегрузках. `classic = false` — код не меняется.
  `classic = true` — обычный `MaterialTheme(colorScheme, MotionScheme.standard(), Shapes(), Typography())`, не внутри
  `MaterialExpressiveTheme`; `LocalClassicMaterial provides true`.
- **D3. Цвет classic.** dynamic && SDK ≥ 31 → как сейчас по `ThemeStyle`; иначе и при сбое `runCatching` —
  `lightColorScheme()` / `darkColorScheme()`. `amoled` и палитры игнорируются. Точки входа передают `dynamicColor = true`.
- **D4. Фон.** `GrainOverlay(enabled = false, gradientEnabled = false)` в classic — сплошной `background`.
- **D5. Правило ветки.** Classic-ветка = штатный M3-компонент со штатными `*Defaults`. Отклонение — только строка
  спеки §7. Вне classic — ни одного изменения пикселя: 18 из 19 Roborazzi-классов без изменений; единственное задуманное —
  `ui/settings/AppearanceScreenScreenshotTest` (строка переключателя в выкл.), golden пишет оркестратор после Chunk 1c.
  «Без изменений» = нет новых красных против списка красных на базе (`.claude/local/classic-material-ref/baseline-verify.txt`).
- **D5a. Golden.** Новые `Classic*`-классы роли сдают без golden; после приёмки каждого среза оркестратор смотрит
  `*_compare.png` / actual и пишет golden `recordRoborazziDebug --tests '<класс>'` — строкой в чекбоксе приёмки.
- **D5b. `UiTestTags`** (`core/ui/UiTestTags.kt`, зона ui): роль feature может дописывать новые константы (только добавление).
- **D6. Пользовательские цвета.** `accentRoles(AccentColor)` / `accentRoles(seed: Color)` → `AccentRoles(accent,
  onAccent, container, content, cardTint)`; вне classic — нынешние значения; classic — harmonize к `primary` + тоны
  `TonalPalette` 40/80, 100/20, 90/30, 10/90, 95/20 (light/dark). Сигнатуры `AccentColor.chipColors()` / `cardTint()`
  остаются (внутри — резолвер); теги без цвета (хэш имени) в classic — `accentRoles(seed)`.
- **D9a. Дата в редакторе (classic).** Шапка — `TopAppBar` (`centerTitle = false`), заголовок — путь папки; дата —
  `Text` bodySmall onSurfaceVariant над `NoteBody`, под рядом тегов (спека §5).
- **D7. Попапы.** `TesseraPopup` остаётся внутренним хостом; classic — вид нижнего листа M3, без haze.
- **D8. Список.** TopAppBar + ExtendedFAB + контекстный TopAppBar выделения (спека §5). `TesseraBottomActionBar` и
  `SelectionFloatingToolbar` в classic не показываются.
- **D9. Редактор.** Ветка в `rememberEditorStyle()` (Roboto, шкала M3, 2dp чекбокс); панель форматирования и таблицы —
  `BottomAppBar` + `IconToggleButton`, `windowInsets = WindowInsets(0)`.
- **D10. Переходы.** classic — shared axis X на `MotionScheme.standard()`; `ScreenMotionWrapper` выключен.
- **D11. Планшеты.** classic → маршрут списка = `ListDetailPaneScaffold` (`rememberListDetailPaneScaffoldNavigator<String>`,
  ключ — маршрут `editor/{id}?fromDraft=`); две панели при `maxHorizontalPartitions > 1`; одна панель — прежний
  маршрут `editor/…`. Редактор в панели — вложенный `NavHost`, логика маршрута вынесена в общий composable.
- **D12. Закрытие панели.** `NoteEditorViewModel.flushAndLeave(): Job`; хост `closeDetail()` = flush → `join()` →
  `navigateBack()` перед действиями списка над открытой заметкой и уходом с маршрута списка.
- **D13. Зависимость.** `androidx.compose.material3.adaptive:adaptive-layout` + `:adaptive-navigation` через
  `compose-bom` (1.2.0), правит оркестратор в Chunk 0 (апрув 2026-12-01).

## 4. Реестр компонентов (ресёрч до создания)

Ресёрч — инвентарь оркестратора 2026-12-01 по графу (`search_code`/`get_code_snippet`). Новых общих компонентов нет —
только ветки в существующих и один резолвер.

| Элемент | Что нашлось | Решение | Роль |
| --- | --- | --- | --- |
| Тема | `core/ui/theme/Theme.kt` `TesseraTheme` ×2 перегрузки, `MaterialExpressiveTheme`; `TesseraShapes` = шкала M3 | параметр `classic` + `LocalClassicMaterial` (новый, `core/ui/theme/ClassicMaterial.kt`) | ui |
| Пользовательские цвета | `AccentColor.container/content/cardTint` (`AccentPalette.kt`), `TagColors.kt` `chipColors()`/`cardTint()`, `UserColors`/`colorForUser` | новый резолвер `accentRoles` в `core/ui/theme/AccentRoles.kt`; вызовы в `core/ui/**` переходят на него | ui (core), feature (ui/**) |
| Верхняя панель | `core/ui/tessera/TesseraTopBar.kt` (свой `Layout`, 56dp), `TesseraTopBarIconButton`; NotesList:336, Editor:252 | ветка: `TopAppBar` / `CenterAlignedTopAppBar` (если `centerTitle`); необязательный `scrollBehavior: TopAppBarScrollBehavior? = null` | ui |
| Карточка заметки | `TesseraNoteCard.kt` (14→28dp морф, полоса закрепа, свои пилюли тегов) | ветка: `OutlinedCard(modifier)` + `combinedClickable`, `PushPin`, выбор `secondaryContainer`+`CheckCircle`, `cardTint`; новый необязательный `highlighted: Boolean = false` (для Chunk 6) | ui |
| Попап | `core/ui/components/TesseraPopup.kt` (карточка 24dp на haze-фоне, свой свайп) | ветка: на всю ширину ≤ 640dp, прижат к низу, `BottomSheetDefaults.{DragHandle, ContainerColor, ExpandedShape, ScrimColor}`, без haze; свайп/IME-логика та же | ui |
| Шторка / пункт | `TesseraBottomSheet.kt` (`surfaceContainer`), `TesseraSheetItem` | ветка: штатные цвета `ModalBottomSheet`; пункт → `ListItem` (прозрачный фон, спека §7) | ui |
| Диалог | `TesseraDialog.kt` (error / onSurfaceVariant кнопки) | ветка: `TextButton` со штатными цветами | ui |
| Дровер | `TesseraDrawerShell.kt` (304dp, `surface`, Playfair-заголовок), `TesseraDrawerItem` | ветка: `ModalDrawerSheet` штатный, `NavigationDrawerItem` + отступ уровня 16dp | ui |
| Чипы | `TesseraChipRow.kt` (`FilterChip` без обводки, круги-теги, `TagChip`) | ветка: штатный `FilterChip` + `leadingIcon` цвета/иконки тега; long press сохраняется | ui |
| Поля ввода | `TesseraInputField.kt`, `TesseraTextField.kt` (`BasicTextField` в Surface 16dp) | ветка: `OutlinedTextField`, placeholder → `label` | ui |
| Участники | `MembersSheet.kt` (`MemberRow`, `RoleBadge` 8dp), `MemberAvatarStack.kt` | ветка: `ListItem`, роль — trailing текст + `DropdownMenu`; аватары — `accentRoles(seed)` | ui |
| Стекло / тени | `tesseraGlass` (BottomActionBar), `tesseraShadow`, `tesseraGlassShadow` (`Elevation.kt`) | в classic не вызываются (ветки компонентов и экранов) | ui, feature |
| Нижняя плашка списка | `TesseraBottomActionBar.kt` | в classic не используется (экран рисует ExtendedFAB) — без правок | — |
| Хром списка | `ui/notes/NotesListScreen.kt` (прозрачный Scaffold, haze, TopBar, BottomActionBar, `SnackbarHost` +96dp) | ветка экрана: TopAppBar-действия + поиск, `ExtendedFloatingActionButton`, контекстный TopAppBar, штатный снекбар, без haze | feature |
| Выделение | `ui/notes/components/SelectionFloatingToolbar.kt` | classic: действия уходят в контекстный TopAppBar | feature |
| Свайп карточки | `ui/notes/components/TesseraSwipeableNoteCard.kt` | исключение §7: цвета — роли схемы, формы — `Shapes()` | feature |
| Пункт папки | `ui/notes/components/TesseraNotesDrawer.kt` `DrawerFolderRow` (24dp клип, своя 44dp кнопка) | ветка: `NavigationDrawerItem`, «ещё» — `badge` с `IconButton` | feature |
| Поиск | `ui/notes/components/SearchScreen.kt` (своё поле 28dp) | ветка: `SearchBar` + `SearchBarDefaults.InputField`, строки — `ListItem` | feature |
| Содержимое попапов | `AppearancePopup.kt`, `FolderPickerPopup.kt`, `MarkdownFormatMenu.kt`, `TagPickerPopup.kt`, `LinkPopup.kt` | строки → `ListItem`, кнопки по роли; точки цвета / сетка иконок — исключение §7 | feature |
| Теги в редакторе | `ui/editor/components/TagChipsExpandable.kt` (свои круглые пилюли) | ветка: `InputChip` штатный | feature |
| Хром редактора | `NoteEditorScreen.kt` (Lucide `ChevronLeft` primary, стеклянная пилюля :509-517) | ветка: `ArrowBack`, `BottomAppBar` форматирования/таблицы | feature |
| Панель форматирования | `EditorFormatBar.kt` (`FormatToggle` 36dp/8dp, Lucide) | ветка: `IconToggleButton` + Material-иконки | feature |
| Стиль текста | `NoteBody.kt` `rememberEditorStyle` :349-428, Inter :92/:168, Playfair :352/:369, 26sp :366; `EditorCheckboxTheming.kt`; `OverlayTheme` (`TableOverlayHost.kt`) | ветка в `rememberEditorStyle`; `OverlayTheme` несёт флаг (motion — только classic) | feature |
| Настройки | `ui/settings/components/SettingsGroup.kt`, `SettingsRow.kt`, `SettingsDivider`; `LargeTopAppBar` с прозрачными цветами в Settings/Appearance/Licenses | ветка: подзаголовок + `ListItem`; штатные цвета `LargeTopAppBar` | feature |
| Шторка темы | `ui/settings/components/ThemePickerSheet.kt` | classic: режим + стиль (SDK ≥ 31, без условия `dynamicColor`), скрыть палитры / dynamic / AMOLED / `ThemePreviewCard` | feature |
| Шаринг | `ui/share/ShareSheet.kt` (свой `ModalBottomSheet`, ряды 20/16dp), `ShareReceiverActivity.kt:73` | ветка: штатные цвета, `ListItem`, `OutlinedTextField`; активити передаёт `classic` | feature |
| Переходы | `ui/navigation/Transitions.kt` `TesseraTransitions`, `ScreenMotionWrapper.kt`, `NotesNavGraph.kt:57-60, :87` | classic: shared axis X; обёртка выключена | feature |
| List-detail | нет | `ListDetailPaneScaffold` в маршруте списка (classic), общий `EditorEntry`, заглушка | feature |

## 5. Срезы

Порядок: **Chunk 0** (оркестратор) → **Chunk 1** вертикальный срез: 1a data ‖ 1b ui (файлы не пересекаются, 1b не
ждёт типов 1a) → 1c feature (после приёмки обоих) → **оркестратор: golden `AppearanceScreenScreenshotTest`, скрины
всех экранов в classic на устройстве, правка реестра §4** → **Chunk 2a** (ui) → **Chunk 2b** (ui) ‖ **Chunk 3**
(feature; зоны `core/ui` и `ui/notes` не пересекаются, 3 ждёт только 2a) → **Chunk 4 → 5 → 6** (feature, одна сессия
через `--resume`; 4 и 5 — после приёмки 2b) → **Chunk 7** (qa: instrumented телефон — после Chunk 3, планшет — после
Chunk 6) → финал. После каждого среза — сессия `review` (гейты шага 6) и golden оркестратора (D5a).

### Chunk 0 — оркестратор: зависимость adaptive

- [ ] `gradle/libs.versions.toml`: `compose-material3-adaptive-layout = { module = "androidx.compose.material3.adaptive:adaptive-layout" }`,
      `compose-material3-adaptive-navigation = { module = "androidx.compose.material3.adaptive:adaptive-navigation" }` (без версии — BOM).
- [ ] `app/build.gradle.kts`: `implementation(libs.compose.material3.adaptive.layout)`, `implementation(libs.compose.material3.adaptive.navigation)`.
- [ ] `gw.sh :app:compileDebugKotlin` зелёный; `gw.sh :app:dependencies --configuration debugRuntimeClasspath` —
      версии adaptive и material3 (1.5.0-alpha18 не понизился). Не собирается — стоп, вопрос пользователю.
- [x] База Roborazzi: `gw.sh :app:verifyRoborazziDebug` целиком на неизменённом UI → всего 1851, упало 6 — все в
      `SettingsScreenshotTest` (старый долг: версия в golden). Записано в `.claude/local/classic-material-ref/baseline-verify.txt`;
      «без изменений» далее = красный только `SettingsScreenshotTest` (6).
- [x] **Сделано оркестратором 2026-12-01:** две строки в `libs.versions.toml`, две в `app/build.gradle.kts`;
      `compileDebugKotlin` — BUILD SUCCESSFUL; `adaptive-layout -> 1.2.0`, `adaptive-navigation -> 1.2.0`,
      `material3:1.5.0-alpha18` (не понизился).

### Chunk 1a — data: префа

Зона: `core/preferences/**`, `test/fakes/**`, тесты `core/preferences` в `app/src/test`, приватные fake `UserPreferences`
в тестах (`SettingsViewModelTest`, `NotesListViewModelTest` и др. — найти все реализации через граф).

- [ ] `UserPreferences`: `classicMaterial: Flow<Boolean>`, `cachedClassicMaterial`, `setClassicMaterial(Boolean)` (KDoc
      как у соседей); `UserPreferencesRepository`: ключ `classic_material`, дефолт `false`, кэш по образцу `cachedAmoled`.
- [ ] Все fake-реализации получают поле (дефолт `false`).
- [ ] Тест репозитория: дефолт `false`, запись → чтение, `cachedClassicMaterial` после сбора.

**Готово, когда:** компилируется; `gw.sh :app:testDebugUnitTest --tests 'app.tessera.core.preferences.*'` с числами;
весь `:app:compileDebugUnitTestKotlin` зелёный (fake не забыт).

- [x] **Принято оркестратором 2026-12-01:** дифф по образцу `amoled` (ключ `classic_material`, дефолт `false`, кэш);
      4 реализации `UserPreferences` (прод + 3 fake), в androidTest реализаций нет; без KDoc (глобальное правило
      `~/.claude/CLAUDE.md` «комментарии не писать» сильнее правил репо);
      прогон оркестратора `UserPreferencesRepositoryTest` + `SettingsViewModelTest` + `NotesListViewModelTest` → всего 34, упало 0.

### Chunk 1b — ui: тема classic

Зона: `core/ui/theme/**` и тесты `app.tessera.core.ui.theme.*`.

- [ ] `ClassicMaterial.kt`: `val LocalClassicMaterial = staticCompositionLocalOf { false }` + KDoc.
- [ ] `TesseraTheme(…, classic: Boolean = false)` в обеих перегрузках; ветка classic по D2/D3 (обычный `MaterialTheme`,
      `MotionScheme.standard()`, `Shapes()`, `Typography()`, схема по D3, `runCatching` → эталон, `LocalClassicMaterial`).
- [ ] Compose-тест (Robolectric) `ClassicThemeTest`: classic + `dynamicColor = false` → `MaterialTheme.typography == Typography()`,
      `shapes == Shapes()`, `motionScheme` — `MotionScheme.standard()` (сравнение спеков), `colorScheme.primary ==
      lightColorScheme().primary` (и dark), `LocalClassicMaterial.current`; `classic = false` → `TesseraTypography`, флаг `false`.

**Готово, когда:** компилируется; тесты `app.tessera.core.ui.theme.*` с числами; `verifyRoborazziDebug` полностью —
нет новых красных против базы (вне classic ничего не поменялось).

- [x] **Принято оркестратором 2026-12-01** (после доработки msg-ui-1): ранний `return` вызывал `content` в разных местах
      дерева — живое переключение сбросило бы `NavController` и всё состояние; исправлено `movableContentOf`, тест
      «состояние переживает смену classic» проверен на падение. `ClassicThemeTest` 6 (вкл. `MotionScheme.standard()`);
      `core.ui.theme.*` → 69/0; verify `core.ui.*` → 152/0; полный verify до доработки → 1857/6 (только база).

### Chunk 1c — feature: переключатель и точки входа

Зона: `ui/settings/**`, `MainActivity.kt`, `ui/share/ShareReceiverActivity.kt`, `res/values{,-ru}/strings.xml`,
`core/ui/UiTestTags.kt` (только новые константы, D5b), тесты этих пакетов.

- [ ] `SettingsState.classicMaterial`, `SettingsViewModel.setClassicMaterial` (пятиарный `combine` занят — перегруппировать
      пары, как сделано для градиента/анимации); тест VM.
- [ ] `AppearanceScreen`: первая строка «Классический Material You» (`Icons.Rounded.AutoAwesome`, Switch, `labeled`,
      тест-тег `UiTestTags.AppearanceClassicRow`); в classic скрыть строки градиента / анимации / зерна и ползунки.
- [ ] `ThemePickerSheet(classic: Boolean = false)`: в classic — режим + стиль (SDK ≥ 31, без условия `dynamicColor`),
      скрыть палитры, dynamic, AMOLED, `ThemePreviewCard`.
- [ ] `MainActivity` и `ShareReceiverActivity`: собрать `classicMaterial` (как прочие префы, `cachedClassicMaterial`),
      `TesseraTheme(classic = …, dynamicColor = if (classic) true else dynamicColor)`; `GrainOverlay` в classic —
      `enabled = false, gradientEnabled = false`.
- [ ] Строки `settings_classic_material_title` / `_subtitle` en + ru (спека §9).
- [ ] Тесты: VM; Compose-тест `AppearanceScreen` — classic скрывает строки фона; `ThemePickerSheet` classic — нет палитр.

**Готово, когда:** компилируется; тесты `app.tessera.ui.settings.*` с числами; `verifyRoborazziDebug --tests
'app.tessera.ui.settings.AppearanceScreenScreenshotTest'` — ожидаемо красный (строка переключателя в выкл.), список в
отчёт; остальные классы `ui/settings` без изменений; в `app.tessera.ui.*` нет новых `Color(0x…)`.

- [x] **Принято оркестратором 2026-12-01:** дифф `MainActivity` / `ShareReceiverActivity` / `SettingsViewModel` (третий
      элемент в паре градиент/анимация) / `ThemePickerSheet` просмотрен; verify `ui.settings.*` → 35, упало 9 = 3
      `AppearanceScreenScreenshotTest` (строка переключателя — compare light/dark просмотрены, только новая строка) + 6
      база `SettingsScreenshotTest`; **golden записаны оркестратором** (`appearance_{light,dark,gradient_off_light}`);
      повторный verify `AppearanceScreenScreenshotTest` + `AppearanceClassicTest` + `SettingsViewModelTest` → 19/0.

- [x] **review-1 (2026-12-01):** блокеров нет. R1-1 мигание на холодном старте (`cachedClassicMaterial` = false в новом
      процессе) — проверка оркестратора на устройстве; R1-2 полный verify после `movableContentOf` — в DoD 2a; R1-3 тест шторки
      без ассертов dynamic/превью и позитивного контроля, R1-6 тест «значения не меняются» — feature перед Chunk 3; R1-4
      устаревшие комментарии `SettingsViewModel.kt:66-68`, `ThemePickerSheet.kt:45-49` — в отчёт (правило «комментарии не
      трогать»); R1-5 тест дефолта — как у соседей, принято.

**После Chunk 1 — оркестратор:** просмотр compare и golden `AppearanceScreenScreenshotTest` (D5); сборка на
`emulator-5554`, classic вкл, скрины 01–12 (что уже доступно), правка §4.

- [x] **Сделано 2026-12-01** на `emulator-5580` (`Pixel_9_Pro`): живое переключение в «Оформлении» — экран остался открытым
      (состояние сохранено), шрифт Roboto, фон сплошной, строки фона скрыты; список/дровер (сборка посреди 2a) — уже
      `OutlinedCard`, `TopAppBar`, `ModalDrawerSheet`; нижняя плашка — до Chunk 3. Реестр §4 подтверждён, правок нет.
      Скрины — `.claude/local/classic-material-ref/orch/`. R1-1 на холодном старте не снят (старт 32 с под нагрузкой) — в Chunk 7.

### Chunk 2a — ui: резолвер цветов и компоненты списка

Зона: `core/ui/**` и тесты `app.tessera.core.ui.*` (Roborazzi — без golden).

- [ ] `AccentRoles.kt`: `data class AccentRoles(accent, onAccent, container, content, cardTint)`, `@Composable
      accentRoles(color: AccentColor)`, `accentRoles(seed: Color)`; чистая функция `classicAccentRoles(seed, primary,
      dark)` для unit-тестов. Тесты: вне classic равенство нынешним значениям; контраст ≥ 4.5:1 (10 `AccentColor` +
      8 `UserColors` + несколько хэш-цветов тегов × light/dark).
- [ ] `TagColors.kt`: сигнатуры `chipColors()` / `cardTint()` / `rememberTagChipColors` прежние, внутри — резолвер (D6).
- [ ] Ветки по реестру §4: `TesseraTopBar` (+ `scrollBehavior: TopAppBarScrollBehavior? = null`; `centerTitle` →
      `CenterAlignedTopAppBar`, иначе `TopAppBar`), `TesseraNoteCard` (+ `highlighted: Boolean = false`), `TesseraPopup`,
      `TesseraChipRow` + `TagChip`, `TesseraDrawerShell` + `TesseraDrawerItem`. Каждая — штатный компонент со штатными
      `*Defaults` (D5); отклонения — только спека §7.
- [ ] Roborazzi `ClassicShowcaseScreenshotTest` (light/dark, `TesseraTheme(classic = true, dynamicColor = false)`):
      компоненты среза в основных состояниях (карточка: обычная / закреп / выбрана / подсвечена / с цветом папки).

**Готово, когда:** компилируется; тесты `app.tessera.core.ui.*` с числами; `verifyRoborazziDebug` полностью — нет новых
красных против базы, кроме `ClassicShowcaseScreenshotTest` без golden — в отчёт.

- [x] **Принято оркестратором 2026-12-01** (review-2 параллельно): `core.ui.*` → 167/0 (`AccentRolesTest` 5: равенство вне
      classic, контраст ≥ 4.5 для 10 + 8 + 5 цветов); полный verify → 1881/17 = 6 база + 10 витрина без golden + 1
      `AccessibilityAuditTest` (Switch строки classic из 1c не внесён в документированные цели — к feature); actual витрины
      просмотрены (карточки 6 состояний light/dark, TopBar обычный/центр, попап-лист с ручкой, дровер, чипы); **golden
      `ClassicShowcaseScreenshotTest` (10) записаны оркестратором**; `TesseraTopBarIconButton` без 48dp — только в classic.

### Chunk 2b — ui: остальные общие компоненты

Зона: та же. Идёт параллельно с Chunk 3.

- [ ] Ветки: `TesseraBottomSheet` + `TesseraSheetItem` (`ListItem`, прозрачный фон §7), `TesseraDialog`,
      `TesseraInputField` / `TesseraTextField` (`OutlinedTextField`, placeholder → `label`), `MembersSheet`,
      `MemberAvatarStack` (`accentRoles(seed)`).
- [ ] `ClassicShowcaseScreenshotTest` дополняется компонентами среза.

**Готово, когда:** как у 2a.

- [x] **Принято оркестратором 2026-12-01:** `core.ui.*` → 177/0; verify `core.ui.*` → 177, упало 10 — только новые кейсы витрины
      без golden; actual просмотрены (пункты шторки `ListItem`, «Удалить» — роль `error`; штатный `AlertDialog`;
      `OutlinedTextField` с label; участники `ListItem` + роль текстом; стек аватаров); **golden витрины дописаны
      оркестратором** (класс 20/0). Аватары вне classic — без резолвера, как было.

### Chunk 3 — feature: список, поиск, дровер

Зона: `ui/notes/**`, `res/**`, тесты `app.tessera.ui.notes.*`.

- [ ] `NotesListScreen` classic: `TesseraTopBar` с действиями (поиск → `onExpandSearch`, вид, теги) и
      `scrollBehavior` (`enterAlwaysScrollBehavior`); `ExtendedFloatingActionButton` «Заметка» в `Scaffold.floatingActionButton`
      (`expanded` по направлению скролла, `contentDescription` = `create_note`, тест-тег `CreateNoteFab`); контекстный
      TopAppBar выделения (× · `notes_selection_count` · переместить · удалить/восстановить · выбрать все); без
      `hazeSource`, без `TesseraBottomActionBar` / `SelectionFloatingToolbar`; штатный `SnackbarHost` без отступа 96dp;
      список без нижнего отступа под плашку; поля 16dp (compact) / 24dp (medium+), промежуток 8dp; заголовки дат —
      `titleSmall` `onSurfaceVariant`.
- [ ] `TesseraSwipeableNoteCard` (цвета уже из ролей схемы — проверить), `DrawerFolderRow`, `SearchScreen`,
      `AppearancePopup`, `FolderPickerPopup` — ветки по §4.
- [ ] Проверить: прямые `AccentColor.container/content/cardTint(dark)` в `ui/notes/**` (мимо `TagColors`) → `accentRoles`.
- [ ] Строка `notes_create_note_extended`.
- [ ] Тесты: Compose-тест classic — FAB есть, плашки нет, выделение показывает контекстную панель с действиями;
      Roborazzi `ClassicNotesListScreenshotTest` (список, плитка, выделение, пусто, снекбар), `ClassicSearchScreenshotTest`,
      `ClassicDrawerScreenshotTest` — light/dark, без golden.

**Готово, когда:** компилируется; тесты `app.tessera.ui.notes.*` с числами; verify старых классов `ui/notes` без изменений;
в `app.tessera.ui.*` нет новых `Color(0x…)`.

- [x] **Принято оркестратором 2026-12-01:** unit `ui.notes.*` + `ui.settings.*` → 163/0 (`ClassicNotesListTest` 6; R1-3, R1-6
      закрыты, ассерты R1-3 проверены на падение); прогон оркестратора verify `ui.notes.*` + `ui.settings.*` + `AccessibilityAuditTest`
      → 171, упало 24 = 17 новых `Classic*` + 6 база + 1 `AccessibilityAuditTest` (к feature, msg-feature-2); старые классы
      `ui/notes` зелёные; actual просмотрены (список/плитка/выделение/снекбар/пусто, поиск, дровер); **golden
      `ClassicSearchScreenshotTest` (4) и `ClassicDrawerScreenshotTest` (3) записаны оркестратором**; `ClassicNotesListScreenshotTest`
      — после правки меток тегов в узкой карточке (ui, msg-ui-4). Решения: поиск — `SearchBarDefaults.InputField` в композиции (§7),
      «Восстановить» в шапке корзины, «Удалить» без красного.
- [x] **Правки review-2 приняты 2026-12-01 (msg-ui-4):** `core.ui.*` → 186/0; verify `core.ui.*` → 186, упало 8 — только витрина
      (cards/popup/sheet изменились по задумке, cardsNarrow новые); кадры просмотрены; **golden витрины (22) перезаписаны
      оркестратором**. `TesseraPopupWidthTest` проверен на падение до правки; тест R2-2 до правки не падает (гонка
      Press/onClick под Robolectric не воспроизводится) — проверка на устройстве в Chunk 7.
- [x] **Правки review-3 у ui приняты 2026-12-01 (msg-ui-5):** роль участника — `TextButton` + стрелка / штатный текст,
      «Remove» без `error`, пустое превью в classic скрыто; `core.ui.*` → 186/0; verify — изменились только members/cards,
      кадры просмотрены, **golden витрины перезаписаны оркестратором**. Дальше msg-ui-6: `minHeight` поля в classic (шаринг).
- [x] **review-3 (2b + 3, 2026-12-01):** R3-1 блокер — шапка выделения свёрнута после прокрутки (`canScroll`/сброс
      `heightOffset`, тест) → feature; R3-2 блокер — роль участника: кликабельная роль → `TextButton` (+ `ArrowDropDown`),
      некликабельная — штатный текст `trailingContent` → ui; R3-3 → цвет пользователя на поверхности = роль `accent`
      (дровер, превью папки, популярные теги поиска + точка у тега без иконки) → feature; R3-4 порядок `nestedScroll` FAB → feature;
      R3-5 тесты «восстановить» и FAB при поиске → feature; R3-6 «Remove» участника без `error` → ui; пустая строка превью
      карточки → ui; `ClassicPopupBlock.kt` в корне `ui/` — решить на ревью Chunk 4; `minHeight` поля шаринга — в Chunk 5.
- [x] **review-2 (2a, 2026-12-01):** R2-1 блокер (лимит 640dp попапа не работал), R2-2/R2-3 (чип: клик после отмены долгого
      нажатия, семантика `onLongClick`), R2-4 → вариант (а): хост попапа в classic без своих полей, R2-5 → `tonalElevation 0dp`
      как `ModalBottomSheet`, R2-6 цвет заголовка выбранной карточки — всё в msg-ui-4; R2-7 устаревшие комментарии — в отчёт.

### Chunk 4 — feature: редактор

Зона: `ui/editor/**`, `res/**`, тесты `app.tessera.ui.editor.*`.

- [ ] `NoteEditorScreen` classic: `TesseraTopBar(centerTitle = false)` (← `Icons.AutoMirrored.Rounded.ArrowBack` без
      `primary`-тинта, заголовок — путь папки), «ещё» — штатный `DropdownMenu`, три `AlertDialog` — штатные кнопки; без
      `hazeSource` и стеклянной пилюли; `BottomAppBar(windowInsets = WindowInsets(0))` для панели форматирования и таблицы.
- [ ] `EditorFormatBar` classic: `IconToggleButton` + Material-иконки (FormatBold, FormatItalic, FormatUnderlined,
      FormatStrikethrough, FormatListBulleted, FormatListNumbered, CheckBox, Title, Code, Link, Image, TableChart —
      сверить имена в `material-icons-extended` 1.7.8), горизонтальный скролл.
- [ ] `rememberEditorStyle` classic: `Typeface.DEFAULT` (тело, заголовки, карточка ссылки), headlineSmall / titleLarge /
      titleMedium / bodyLarge, интервал по `lineHeight`, чекбокс 18dp угол 2dp; `OverlayTheme` несёт флаг, `motionScheme` —
      только в classic.
- [ ] Дата правки (D9a): `Text` bodySmall onSurfaceVariant над `NoteBody`, под `TagChipsExpandable`; Compose-тест — в
      classic дата видна в теле, в шапке её нет.
- [ ] `MarkdownFormatMenu`, `LinkPopup`, `TagPickerPopup`, `TagChipsExpandable` (`InputChip`) — ветки по §4; Lucide → Material.
- [ ] Тесты: Compose-тест classic — нет стекла, панель форматирования — `BottomAppBar`; Roborazzi
      `ClassicNoteEditorScreenshotTest`, `ClassicNoteBodyScreenshotTest` (заголовки, чекбоксы, карточка ссылки, таблица),
      попапы редактора — light/dark, без golden.

**Готово, когда:** компилируется; тесты `app.tessera.ui.editor.*` с числами; verify старых классов редактора без изменений;
в `app.tessera.ui.*` нет новых `Color(0x…)`.

- [x] **Принято оркестратором 2026-12-01 (после msg-feature-3):** R3-1…R3-5 закрыты (R3-1 проверен мутацией); типографика тела
      classic — высота строки по стилю (`ClassicLineHeightTest` 2), вес заголовков из типографики; `TableActionsBar` штатный;
      `TagPreview` classic; unit editor+notes → 1067/0; verify → 1067, упало 42 — только `Classic*`; старые `NoteBody*`,
      `NoteEditor*`, `NotesList*` зелёные; кадры просмотрены; **golden 32 кадров (дровер, поиск, попапы списка, редактор, тело,
      попапы редактора) записаны оркестратором**; `ClassicNotesListScreenshotTest` — после правки меток в плитке (msg-ui-7).
- [x] **Сдан 2026-12-01, доработки (msg-feature-3):** unit editor+notes+audit → 1070, упало 1 (свой тест, переписан, 3/0);
      verify editor+notes → 1062, упало 35 — все новые `Classic*` без golden, старые классы зелёные; кадры просмотрены.
      Доработки: высота строки по стилю шкалы M3 и вес заголовков без принудительного bold (движок, только classic),
      `TableActionsBar` штатные `IconButton` без красного, `TagPreview` classic, `contentPadding` ряда цветов, фикстура Title.
      Принято: `ClassicPopupBlock` в `ui/`, тап по `InputChip` удаляет тег. Golden — после доработок.

### Chunk 5 — feature: настройки, шторки, шаринг, переходы

Зона: `ui/settings/**`, `ui/share/**`, `ui/navigation/**`, `res/**`, тесты этих пакетов.

- [ ] `SettingsGroup` / `SettingsRow` / `SettingsDivider` classic: подзаголовок (titleSmall, primary, 16dp, без
      верхнего регистра) + `ListItem` (прозрачный фон не нужен — фон экрана; штатный), без карточки.
- [ ] `SettingsScreen`, `AppearanceScreen`, `LicensesScreen` classic: `LargeTopAppBar` со штатными цветами и штатным
      стилем заголовка (без `headlineLarge`).
- [ ] `ThemePickerSheet` (свотчи стиля — исключение §7 как точки цвета), `LanguagePickerSheet`, `EmptyTrashDialog`,
      `AccountSwitchDialog` — штатные.
- [ ] `ShareSheet` classic: штатный `ModalBottomSheet`, `ListItem`, `OutlinedTextField`.
- [ ] `NotesNavGraph`: в classic переходы — shared axis X (новая функция рядом с `TesseraTransitions`, длительность и
      кривая из `MaterialTheme.motionScheme`/`StandardMotionTokens`); `ScreenMotionWrapper` в classic — без эффектов.
- [ ] Тесты: Roborazzi `ClassicSettingsScreenshotTest`, `ClassicAppearanceScreenshotTest` (вкл/выкл), шторка темы,
      `ClassicShareSheetScreenshotTest` — light/dark, без golden; unit на выбор переходов по флагу, если вынесено в функцию.

**Готово, когда:** компилируется; тесты пакетов с числами; verify старых классов настроек без изменений (кроме
`AppearanceScreenScreenshotTest`, уже перезаписанного после 1c); в `app.tessera.ui.*` нет новых `Color(0x…)`.

- [x] **Принято оркестратором 2026-12-01:** unit settings+share+navigation+audit → 71/0 (`TransitionStyleTest` 3, `ClassicSettingsTest` 3);
      verify settings+share → 56, упало 18 = 6 база + 12 новых без golden; старые классы зелёные; кадры просмотрены (настройки вошёл/
      не вошёл, оформление, шторка темы, лицензии, шаринг); **golden 12 кадров записаны оркестратором**. Переходы — tween 300мс из
      `MotionTokens` (shared axis 30dp, fade 35/65), `destructive` без красного — приняты. review-5 — параллельно.
- [x] **review-5 (Chunk 5, 2026-12-01):** блокеров нет; R5-1 значение/шеврон строк настроек — штатный `trailingContent`; R5-2 + R4-7 —
      единое правило выбора: прозрачный фон + trailing `Check` + `selectable(RadioButton)`; R5-3 `ScreenMotionWrapper` без раннего
      `return` (прокрутка переживает смену classic); R5-4 порядок объявлений в `Transitions.kt`; R5-5 один помощник отступа;
      R5-6 многоточие у подписи свотча; аккаунт в настройках → `ListItem` + кнопка по тексту — всё в msg-feature-6 (после Chunk 6).
- [x] **Метки тегов в плитке (msg-ui-7) приняты 2026-12-01:** причина — ряд меток делил ширину с датой; `core.ui.*` → 190/0;
      **golden витрины и `ClassicNotesListScreenshotTest` (10) записаны оркестратором** после просмотра плитки.
- [x] **review-4 (Chunk 4, 2026-12-01):** блокеров нет; R4-1 разовые кнопки панели → `IconButton` (+ закреп `IconToggleButton`), R4-2
      заголовки попапов без SemiBold, R4-3 кнопки подвала без weight, R4-4 метка `InputChip` 18dp, R4-5 тесты, R4-6 `Paint`, R4-7
      активный пункт меню — `Check` — всё в msg-feature-5 (часть А).

### Chunk 6 — feature: планшеты (list-detail)

Зона: `ui/navigation/**`, `ui/notes/**`, `ui/editor/**`, `res/**`, тесты этих пакетов.

- [ ] Общий `EditorEntry(noteId, isDraftEntry, onClose, …)` из тела `editorDestination` (поведение маршрута не меняется).
- [ ] `NoteEditorViewModel.flushAndLeave(): Job` (маршрут игнорирует результат); unit: после `join()` архив /
      восстановление из корзины / удаление не откатываются записью.
- [ ] Маршрут списка в classic: `ListDetailPaneScaffold` + навигатор (D11); две панели — открытие в панели (FAB тоже),
      одна — прежний маршрут; панель деталей — вложенный `NavHost` с `editor/{noteId}?fromDraft=`; заглушка
      (`Icons.Rounded.Description` 48dp + `editor_no_note_selected`); подсветка открытой карточки (`highlighted`).
- [ ] Один `BackHandler` редактора → IME → `flushAndLeave()` → `navigator.navigateBack()`; смена заметки — flush старой.
- [ ] Закрытие панели и смена заметки **снимают запись редактора pop'ом вложенного `NavHost`** (`popBackStack(…, inclusive = true)`)
      — иначе `NoteEditorViewModel` живёт в хранилище маршрута списка без `onCleared`. Unit/Compose-тест: после закрытия
      панели VM очищена (`onCleared` вызван / `ViewModelStore` пуст).
- [ ] `closeDetail()` перед действиями списка над открытой заметкой и перед уходом с маршрута списка (спека §6);
      leave — закрытие по `state.left` / `LeaveWaitMs`, только если заметка ещё открыта.
- [ ] Строка `editor_no_note_selected`.
- [ ] Тесты: unit порядка (VM / хост); Compose-тесты смены ширины (`DeviceConfigurationOverride` / `@Config` qualifiers):
      expanded → compact с открытой панелью — одна панель деталей, «назад» — к списку; compact → expanded с открытым
      маршрутом `editor/…` — маршрут остаётся; выбранная заметка переживает пересоздание (`StateRestorationTester`);
      Roborazzi `ClassicListDetailScreenshotTest` (expanded, `@Config(qualifiers = "w1280dp-h800dp")`: заглушка и открытая
      заметка) — без golden.

**Готово, когда:** компилируется; тесты `app.tessera.ui.*` с числами; телефонный поток classic и не-classic не изменился
(verify старых классов + Compose-тесты Chunk 3); в `app.tessera.ui.*` нет новых `Color(0x…)`.

- [x] **Принято оркестратором 2026-12-01 (вместе с правками review-4, msg-feature-5):** `EditorEntry`, `ListDetailHost`
      (`ListDetailPaneScaffold`, вложенный `NavHost`, `closeDetail()` = flush → `join()` → назад, `ListHostActions` защищают действия
      над открытой заметкой и уход со списка), `flushAndLeave(): Job`; unit `app.tessera.ui.*` → 1157/0 (`NoteEditorFlushAndLeaveTest` 4,
      `ClassicListDetailTest` 9: заглушка, открытие, черновик, смена заметки с pop и очисткой VM, порядок close → действие, уход со
      списка, expanded↔compact, восстановление); verify → 1157, упало 27 = 6 база + 4 новых list-detail + 17 изменившихся `Classic*`
      (часть А); кадры просмотрены; **golden 23 кадров записаны оркестратором**. Допущение принято: смена папки/раздела закрывает панель
      всегда. Не проверено на устройстве — планшетная часть Chunk 7.
- [x] **Правки review-5 + R4-8..10 приняты 2026-12-01 (msg-feature-6):** unit `app.tessera.ui.*` → 1159/0 (`ScreenMotionWrapperTest`:
      прокрутка переживает смену classic; цитата в конце текста = 30 ±1); verify → 1159, упало 16 = 6 база + 10 изменившихся `Classic*`
      (настройки — штатный trailing и аккаунт `ListItem`, лицензии — шеврон 24dp, тело — цитата); кадры просмотрены; **golden 16
      перезаписаны оркестратором**.
- [x] **review-6 (Chunk 6 + правки, 2026-12-01):** R6-0 БЛОКЕР — без сети `closeDetail()` висит на удалении опустевшей заметки
      (Firestore `await`) → ожидание с пределом `LeaveWaitMs`; R6-1 ручка снимается только своя; R6-2 пин/тег из списка → `flushNote`
      без закрытия; R6-3 `Mutex` навигации панели; R6-4 тест ожидания хостом + VM-тест; R6-5 «назад» сначала выделение/поиск списка;
      R6-6 высота строки блока перед пустым последним абзацем; R6-7 превью папки неинтерактивно; R6-8 спиннер и аватар аккаунта;
      мёртвое условие `NoteEditorScreen.kt:332` — всё в msg-feature-7.
- [x] **Правки review-6 приняты 2026-12-01:** R6-0 `flushAndLeaveBounded(LeaveWaitMs)` + тест с незавершающимся удалением; R6-1, R6-6
      проверены мутацией; R6-2 `flushNote` (+ `flush(): Job`); R6-3 `Mutex`; R6-4 ворота в пробе + VM-тест архива; R6-5 `backEnabled`;
      unit `app.tessera.ui.*` → 1168/0; verify → 1168, упало 10 = 6 база + 4 `ClassicSettings*` (аватар 40dp, compare просмотрен);
      **golden перезаписаны оркестратором**.

### Chunk 7 — qa (устройство `emulator-5580` = AVD `Pixel_9_Pro` API 36, `ANDROID_SERIAL=emulator-5580`; `Pixel_8_API_35` на машине нет; `emulator-5570` — чужой, WinScore)

- [x] On-device тесты (`app/src/androidTest`) по инвариантам спеки §8: переключатель в «Оформлении» → список с
      TopAppBar 64dp (замер по экрану), есть FAB, нет плашки; выключение возвращает плашку; значение переживает
      `am kill` / пересоздание процесса; планшетная ширина (`wm size 2560x1600`, `wm density 320`) — открытие заметки в
      панели деталей, «назад» закрывает панель, правка сохранена; удаление открытой заметки свайпом на двух панелях —
      заметка не воскресает; `wm size` туда-обратно (планшет ↔ телефон) с открытой заметкой и поворот — заметка
      остаётся открытой, правка цела. Планшетная часть — после приёмки Chunk 6.
- [x] Скрины 01–12 из §1 на настоящем устройстве: light/dark × 4 стиля схемы (Android 12+) + эталонная схема
      (dynamic недоступен — через `TesseraTheme`-тестовый экран или AVD < 31, если есть); `font_scale 1.3`; планшет.
- [x] `docs/superpowers/qa/classic-material-design-diff.md`: «Уже принято, не баг» (исключения спеки §7) + таблица
      «элемент · токен M3 (значение из `.claude/local/classic-material-ref/m3/tokens`) · факт (замер по скрину) ·
      серьёзность · зона · статус».
- [x] Регрессия выкл.: те же экраны с выключенным classic выглядят как на `master` (скрины рядом).
- [x] **Этап 1 (телефон) принят 2026-12-01:** `ClassicMaterialAppTest` gw 4/0 (переключатель живой и в ту же активити, панель
      64.0dp, ExtendedFAB 56dp, без плашки; пересоздание и новый запуск; R2-2 три сценария; попап-лист с навбаром внутри и на панели
      форматирования при жестовой и кнопочной навигации); `ClassicShotsTest` 8 комбинаций × 5 групп 40/40, ×1.3 6/6, «выкл» —
      по группам; design-diff — 28 строк сверки с токенами без расхождений. Находки: Н1 (высокая) поле поиска растёт на IME; R1-1
      подтверждён (хром Tessera 1–2 с на холодном старте); Н3 обводка чекбокса; Н4 подпись панели таблицы — к feature (msg-feature-8);
      Н2 (дровер 16sp) — штатный `NavigationDrawerItem`, принято.
- [x] R2-2 на устройстве: classic, долгое нажатие на тег-чип → увести палец за чип → быстрый тап по тому же чипу → фильтр
      переключился (клик не потерян).
- [x] R1-1: classic вкл → `am force-stop` → `am start` → `screenrecord` (с запасом: холодный старт под нагрузкой до 32 с) —
      есть ли кадр в обычном оформлении Tessera до перехода в classic. Есть — в отчёт с кадрами (решение оркестратора).
- [x] Instrumented-тесты работают с настоящим DataStore: тест, включивший classic, сбрасывает его в `@After` (иначе
      все следующие классы пойдут в classic).
- [x] Вернуть устройство: `wm size reset`, `wm density reset`, `font_scale 1.0`, тема, classic выкл.

- [x] **Находки QA-1 исправлены и приняты 2026-12-01 (msg-feature-8):** Н1 поле поиска — только верх/бока инсетов, низ у
      содержимого (`ClassicSearchInsetsTest`, мутацией); R1-1 — `rememberClassicMaterial` (null до первой эмиссии, последнее значение в
      `rememberSaveable` для пересоздания), обе активити не компонуют тему до эмиссии (`ClassicFlagTest`); Н3 обводка невыбранного
      чекбокса `onSurfaceVariant`; Н4 отступы панели таблицы 12dp (мутацией). Полный unit `app.tessera.*` → 2015/0; verify `ui.*` →
      1173, упало 10 = 6 база + 4 (чекбокс), кадры просмотрены, **golden перезаписаны оркестратором**.

- [x] **Этап 2 (планшет) принят 2026-12-01:** gw `ClassicMaterialAppTest,ClassicTabletAppTest` → 22, упало 1 (по XML: планшет
      16/16, телефон 5/6 — красный R5-3, продукт); планшет: две панели, заглушка, подсветка (пиксель = `surface_container_highest`),
      правка сохраняется на «назад»/смене/уходе в Настройки, черновик, R6-1 ×4, R6-2 ×2, R6-5, R6-3, R6-0 (офлайн, 1274 мс), попапы в
      своей панели, смена ширины, поворот, смерть процесса. Находки → msg-feature-9: R5-3 прокрутка не переживает classic в реальном
      приложении; Н5 дровер в двух панелях модален только над списком; Н6 «назад» сначала дровер; предиктивный «назад» — crossfade.

- [x] **Находки QA-2 исправлены (msg-feature-9, 2026-12-01):** R5-3 — состояния прокрутки подняты в `NotesListHost` (мутацией);
      Н5 — scrim над деталью при открытом дровере (мутацией); Н6 — `backEnabled` учитывает дровер (мутацией); pop — crossfade без
      паузы (`TransitionStyleTest`); unit `app.tessera.*` → 2020/0; verify → 1178, упало 6 (база). Побочный эффект — прокрутка
      переживает смену папки/вида (регрессия вне classic) → msg-feature-10: ключ состояния по папке/разделу/виду.

- [x] **Ключи прокрутки как master приняты 2026-12-02 (msg-feature-10/11):** `listStateKey = state::class`, `gridStateKey = state::class +
      viewMode`; classic не в ключе; `NotesListHostTest` (мутацией там, где ловится); unit `app.tessera.*` → 2023/0; verify → 1181,
      упало 6 (база). Код заморожен; дальше — этап 3 QA и финальное ревью (новая сессия) параллельно.

- [x] **Финальное ревью (новая сессия, 2026-12-02):** F1 БЛОКЕР — в двух панелях пересоздание активити снимает запись редактора
      (`popUpTo` в `LaunchedEffect(contentKey)`), пустая заметка удаляется навсегда; F2 (вне classic) — прокрутка не восстанавливается
      после смерти процесса (`rememberSaveable(state::class)` на кадре `Loading`); F3 удаление папки мимо `guardLeave`; F4
      `ClassicPopupBlock` → `core/ui/components`; T1–T7 тесты, не способные упасть → msg-feature-12. T6 (смерть процесса) — qa/оркестратор.

- [x] **Находки финального ревью исправлены 2026-12-02 (msg-feature-12):** F1 — навигации нет, если вложенный `NavHost` уже показывает
      `contentKey` (T1: проба VM та же и не очищена — тест был красным до правки, зелёный после; + instrumented
      `recreatingWithAClearedNoteInThePaneDoesNotDeleteIt`); F2 — `key(contentShown)` / `key(contentShown, viewModeName)` +
      `rememberSaveable` (restoration-тест с кадром Loading, мутацией); F3 `guardLeave` для удаления папки; F4 `ClassicPopupBlock` в
      `core/ui/components`; T2–T5, T7. compile + androidTest-compile зелёные; unit `app.tessera.*` → 2023/0; verify → 1181, упало 6 (база).

- [x] **Этап 3 QA принят 2026-12-02:** подтверждены Н1, Н3, Н4, Н5, R5-3, предиктивный «назад», смена языка (одно пересоздание),
      шаринг в classic, кадры 09–11 без расхождений; классы фичи 25/26 (красный Н6). Регрессия «выкл»: 325 тестов в 71 классе, база 4,
      флак 1, вне базы 8 классов: `NativeEditorOpenCloseTest` (тап по ссылке уводит в Chrome — тест старше ссылок), `TesseraShowcaseScreenTest`
      (дубль узла и на master по коду), `NoteBodyTableGateTest` (нестабильный по базе), `NativeImageSizeTest`, `NativeEditorFlingTest`
      (движок вне classic не менялся) — по разбору не от classic; `TesseraPopupSwipeTest`, `BackgroundGradientTest`, `NativeTableKeyboardTest`
      — нужна база master (msg-qa-4). Находки: Н6 не исправлен (вложенный `NavHost` забирает «назад»); R1-1 → 1,3–3,6 с пустого окна у всех →
      смена подхода: синхронное зеркало флага (msg-data-1) + без гейта (msg-feature-13).

- [x] **Этап 4 QA (база master) принят 2026-12-02:** master `0433439` собран в отдельном worktree (удалён после); gw на master 42/5;
      `TesseraPopupSwipeTest`, `NativeTableKeyboardTest`, `NativeImageSizeTest`, `NativeEditorFlingTest`, `TesseraShowcaseScreenTest` —
      красные и на master с теми же числами; `BackgroundGradientTest` — нестабилен в обеих сборках (A/B ×2, замер удержания совпадает до
      пикселя). Итог регрессии «выкл»: красных от ветки нет; `NativeEditorOpenCloseTest`, `NoteBodyTableGateTest` — по разбору не от classic.
      Данные приложения возвращены (md5 совпали).

- [x] **R1-1 без ожидания и Н6 приняты 2026-12-02 (msg-data-1, msg-feature-13):** зеркало флага в `SharedPreferences` (`tessera_boot`),
      `cachedClassicMaterial` синхронно правильный; активити без гейта (`ClassicFlagTest` 2); вложенный `NavHost` панели — стек из одной записи,
      его «назад» выключен (`ClassicListDetailTest` с настоящим `ModalNavigationDrawer`, мутацией); unit `app.tessera.*` → 2026/0; verify → 1182,
      упало 6 (база). Закрытие дровера «назад» и холодный старт — на устройстве (этап 5 QA).
- [x] **Дельта-ревью (2026-12-02)** — блокеров нет. D1: classic-дровер без `drawerState` у `ModalDrawerSheet` — «назад» при открытом
      дровере закрывал приложение; D2: ручку панели снимала чужая запись при повторном открытии той же заметки; T-D1/T-D2 — тесты не могли упасть.
- [x] **Правки дельта-ревью приняты 2026-12-02:** D1 (msg-ui-8) `ModalDrawerSheet(drawerState = drawerState)` в classic, `ClassicDrawerBackTest` 2
      (мутацией), `core.ui.*` → 192/0, verify `core.ui.*` без изменений; D2 + T-D1 (msg-feature-14) владелец ручки — id записи, тест повторного
      открытия черновика (мутацией), `navigation.*` → 36/0, `app.tessera.*` → 2030/0; T-D2 + кэш в сеттере (msg-data-2) → 14/0 (мутацией).
- [x] **Этап 5 QA принят 2026-12-02** (итоговая сборка 09:21, все правки): gw `ClassicMaterialAppTest,ClassicTabletAppTest` → 26/0, в т.ч.
      `backClosesTheDrawerBeforeThePane` (на промежуточной сборке 08:52 — красный: приложение закрывалось); Н6 руками (планшет, телефон, жест);
      R1-1 холодный старт classic вкл/выкл ×2 — сплэш → сразу нужное оформление; первый старт без зеркала — Tessera ≈0,7 с, затем classic, зеркало
      записано; T6; шаринг холодным стартом ×2. Склейки просмотрены. Устройство и данные возвращены (md5 совпали).

### Chunk 7c — qa: перепроверка на итоговой сборке (после msg-feature-8 и этапа 2)

- [x] Пересъёмка и построчная сверка кадров 09–11 (настройки, шторки, шаринг) — после Chunk 5 и правок review-5/6.
- [x] Н1 поиск с клавиатурой (поле не растёт, история/результаты над клавиатурой); Н4 панель таблицы; Н3 чекбокс.
- [x] R1-1 холодный старт: classic вкл и выкл (нет кадра Tessera до classic; без classic — без регрессии); смена языка с classic вкл
      (пересоздание без пустого кадра и без цикла); окно шаринга.
- [x] Регрессия «выкл» на устройстве: существующие instrumented-классы редактора, списка и «Оформления» (`AppearanceAppTest`,
      `NativeAppTest` и др.) с classic выкл — зелёные; после прогона вернуть данные приложения из `qa/device-backup/app-data.tar`.
      Итог не «все зелёные»: 325 тестов, красные вне базы разобраны как не от classic (этапы 3–4); прогон был до F1/F2, зеркала, Н6, D1, D2 —
      на итоговой сборке повторно не гонялся.
- [x] **Chunk 7 и 7c закрыты этапами 1–5 QA (2026-12-02)** — итоги выше.

## 6. Строки

Новые (спека §9): `settings_classic_material_title`, `settings_classic_material_subtitle` (Chunk 1c);
`notes_create_note_extended` (Chunk 3); `editor_no_note_selected` (Chunk 6). Переиспользуются: `notes_selection_count`,
`create_note`, `search_hint`. Каждая — в `values` и `values-ru`.

## 7. QA и финал

Chunk 7 — выше. Финал — шаг 8 `feature-team`: `gw.sh :app:compileDebugKotlin :app:testDebugUnitTest --rerun` (числа,
флаки — повтор класса 3 раза); `gw.sh :app:verifyRoborazziDebug` целиком (19 старых классов без изменений; красное и на
базе — старый долг, не перезаписывать); on-device тесты фичи и главный сценарий руками через adb (вкл → список → редактор
→ настройки → выкл; планшетная ширина); новая сессия `review` по `git diff master...HEAD` + незакоммиченное; advisor; отчёт.

- [x] **Финал оркестратора 2026-12-02 (после всех правок):** compile + androidTest-compile зелёные; unit `--rerun` → 2030, упало 2 —
      `TypingPerfTest.theFirstKeyAfterAPauseOnAThousandParagraphsIsCheap` и `TesseraEditTextLinkTest.manyBareAddresses…` (замеры времени,
      load average 14–20 при работающем эмуляторе и параллельном ручном прогоне через adb; порог — медиана ≤ 40,0 мс, факт 40,12 мс);
      повтор двух классов ×3 с эмулятором 3/2/1, без эмулятора 0/0/1. Вне classic путь движка почти тот же: `classicScale?.let` пуст, но
      у каждого `BlockSpan` добавлен делегат `by lazy` (аллокация на спан). Полные прогоны на том же коде редактора — 2026/0 и 2030/0.
      Тихий прогон (без эмулятора и adb, load 4,5): unit `--rerun` → 2030/0, медиана первого символа 21,8 мс при пороге 40 — красные были от
      нагрузки. verify целиком → 2030, упало 6 — `SettingsScreenshotTest` (база, версия в golden). Устройство: классы фичи 26/0 (qa, итоговая
      сборка); главный сценарий руками — вкл в «Оформлении» → список → редактор → дровер + «назад» (дровер закрыт, приложение на месте) → выкл.

## 8. Открытые вопросы и кандидаты на уборку

- Открытых вопросов к пользователю нет (все решения — спека §1).
- Вне classic «назад» при открытом дровере закрывает приложение — так же на master `0433439` (этап 5 QA). Не трогали; отдельная задача,
  если нужно.
- Уборка (не в этой ветке): `TesseraSnackbarHost`, `NoIndication`, `brandRipple` (+ устаревший KDoc), объект `Motion`,
  `TesseraShape.noteCard` / `fabSmall` / `formatBarTop`, обвязка shared elements без читателей;
  `.claude/rules/tessera.md` — раздел «Редактор (Aztec)» устарел.
