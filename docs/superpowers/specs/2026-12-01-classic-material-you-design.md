# Классический Material You — переключатель оформления

Дата: 2026-12-01. Ветка `feature/classic-material`, worktree `~/.config/superpowers/worktrees/notes/classic-material`.

## 1. Что хотим (пользователь, дословно)

> «хочу сделать включение и выключени классического стиля material you при включении которого выключается текущее
> оформление и включается полностью material you который соблюдает все правила дизайн кода google абсолютно все»

Решения пользователя (2026-12-01, выбор в вопросах):
- версия — «M3 baseline (Рекомендую)»: классический Material You 2021–2024, не M3 Expressive;
- цвет — «Обои + стиль схемы»: схема из обоев, выбор Tonal Spot / Vibrant / Expressive / Fruit Salad остаётся;
- архитектура — «Ветки в компонентах (Рекомендую)»: одна кодовая база экранов, общие компоненты рисуют штатный M3-аналог;
- раскладка списка — ответ «вообще все приложение» (ни один из трёх вариантов не выбран). Читаем как «классика на всё
  приложение, по экранам не спрашивать». Раскладка ниже (§5) — **решение оркестратора по умолчанию**, пользователь видел её
  в утверждённом дизайне;
- дизайн — «Утверждаю + планшеты»: адаптивные раскладки M3 входят в объём;
- зависимость — «Разрешаю adaptive (Рекомендую)»: `androidx.compose.material3.adaptive` (layout + navigation), правка
  `libs.versions.toml` и `app/build.gradle.kts` одобрена;
- место работы — «Worktree (Рекомендую)»;
- холодный старт (2026-12-01, по находке QA R1-1) — «Чинить для всех (Рекомендую)»: убрать мелькание оформления Tessera до classic.
  Способ уточнён 2026-12-02 (оркестратор, по замерам QA): вместо ожидания DataStore — синхронное зеркало переключателя (§2).

## 1a. Решения оркестратора после утверждения (по ревью и QA, 2026-12-01)

- Хост попапа в classic — как `ModalBottomSheet`: без своих полей содержимого и `spacedBy`, `tonalElevation` 0dp, ширина ≤ 640dp по
  центру; не-`ListItem` содержимое отступает 16dp само (`classicPopupBlock`); подвал — 24/16dp, кнопки справа через 8dp, без растяжения.
- Цвет пользователя, нанесённый меткой на поверхность (иконка папки, точка тега, иконка тега в чипе), — роль `accent`.
- Выбор одного из списка (меню стиля абзаца, фильтры поиска, пикер заметки шаринга, тема, язык): фон `ListItem` прозрачный, отметка —
  trailing `Check` (или `RadioButton`), строка — `selectable(role = RadioButton)`.
- Роль участника: кликабельная — `TextButton` + `ArrowDropDown`, некликабельная — штатный текст `trailingContent`.
- Деструктивные действия в classic (меню, шторки, диалоги, строки настроек) — без цвета `error`.
- Разовые кнопки панели форматирования — `IconButton`, переключаемые — `IconToggleButton`; закреп в шапке редактора — `IconToggleButton`.
- Типографика тела редактора: высота строки по `lineHeight` стиля шкалы, вес из стиля (без принудительного bold у заголовков); отступы
  блоков (`titleSpace*`, `headingSpace*`) — прежние.
- Аккаунт в настройках — `ListItem` (аватар 40dp) + кнопка по тексту.
- Подпись пункта дровера — как рисует штатный `NavigationDrawerItem` (наследует `bodyLarge`).
- Планшет: закрытие панели ждёт запись с пределом `LeaveWaitMs` (не висит без сети); пин и тег из списка над открытой заметкой —
  `flushNote` (сдать правку и записать, панель не закрывается); навигация панели под `Mutex`; в двух панелях «назад» сначала
  выходит из выделения/поиска списка, потом закрывает заметку; смена папки/раздела закрывает панель всегда.
- Переходы shared axis X — tween 300мс по `MotionTokens` (сдвиг 30dp, fade 35/65), не пружины `MotionScheme`; назад (pop, в т.ч.
  предиктивный жест) — crossfade без паузы (входящий проявляется сразу), чтобы на середине жеста экран не был пустым.
- Планшет: открытый дровер папок модален на всё окно (scrim над обеими панелями, деталь не интерактивна); «назад» сначала закрывает
  дровер, потом выделение/поиск, потом заметку. Прокрутка списка переживает переключение classic.

## 2. Переключатель

- `UserPreferences`: `classicMaterial: Flow<Boolean>`, `cachedClassicMaterial: Boolean`, `setClassicMaterial(Boolean)`.
  DataStore-ключ `classic_material`, по умолчанию `false`. Только локально (Firestore не трогаем). Все fake-реализации
  `UserPreferences` (`test/fakes` и приватные в тестах) получают поле.
- `SettingsState.classicMaterial`, `SettingsViewModel.setClassicMaterial`.
- Экран «Оформление»: **первая** строка группы — «Классический Material You», подзаголовок «Стандартный стиль Google
  Material 3», trailing `Switch`, клик по строке переключает. Иконка — `Icons.Rounded.AutoAwesome`.
- Пока включён:
  - строки «Градиент фона», «Анимация фона», «Зернистость» и ползунки зерна скрыты; их значения в DataStore не меняются;
  - шторка темы (`ThemePickerSheet`): светлая / тёмная / авто + стиль схемы (только Android 12+; показывается
    независимо от сохранённого `dynamicColor`). Переключатель dynamic color, палитры WARM/NEUTRAL/SLATE/SAGE,
    `ThemePreviewCard` и AMOLED скрыты, значения не меняются.
- Переключение живое: приложение перерисовывается без пересоздания активити. Выключение возвращает прежний вид целиком.
- Обе точки входа темы читают префу и передают `classic`: `MainActivity` и `ShareReceiverActivity` (окно шаринга —
  свой вызов `TesseraTheme`). В classic обе передают `dynamicColor = true`.
- Холодный старт (решение пользователя 2026-12-01 «чинить для всех»; способ уточнён 2026-12-02 по QA): значение переключателя
  дублируется в `SharedPreferences` и доступно синхронно при создании репозитория — первый кадр сразу в правильном оформлении, без
  ожидания DataStore (ожидание первой эмиссии давало 1–3 с пустого окна на загруженном устройстве и отменено).

## 3. Тема (`core/ui/theme`)

`TesseraTheme(..., classic: Boolean = false)` — новый необязательный параметр с прежним дефолтом в **обеих** перегрузках
(`darkTheme` и `themeMode`). `classic = false` — ровно текущий код (MaterialExpressiveTheme и всё прочее), ни одного
изменения поведения.

`classic = true`:
- **Цвет.** `dynamicColor && SDK ≥ 31` → `ThemeStyle.TONAL_SPOT` = `dynamicLight/DarkColorScheme`, остальные стили —
  `styledDynamicColorScheme` (как сейчас). Иначе — эталонная схема M3: `lightColorScheme()` / `darkColorScheme()` без
  аргументов. Палитры Tessera и `amoled` не применяются. Запасная ветка `runCatching` (сбой dynamic) в classic падает
  на эталонную схему, не на брендовую. Точки входа в classic передают `dynamicColor = true`; параметр
  `dynamicColor = false` уважается — на нём детерминированные classic-golden Roborazzi.
- **Типографика** — `Typography()` (Roboto, шкала M3: Display 57/45/36, Headline 32/28/24, Title 22/16/14,
  Body 16/14/12, Label 14/12/11 sp).
- **Формы** — `Shapes()`.
- **Движение** — обычный `MaterialTheme(colorScheme, motionScheme = MotionScheme.standard(), shapes, typography)`.
  Проверено по исходникам material3 1.5.0-alpha18: только `MaterialExpressiveTheme` ставит `LocalUsingExpressiveTheme`,
  обычный `MaterialTheme` даёт baseline. Classic-тема НЕ вкладывается в `MaterialExpressiveTheme`.
- **Флаг** — `LocalClassicMaterial = staticCompositionLocalOf { false }` в `core/ui/theme`, `TesseraTheme` ставит его.
  Компоненты и экраны читают только его, не префу. Отдельные композиции, которые сами ставят тему (`OverlayTheme`
  оверлея таблиц в редакторе), переносят флаг; `motionScheme` — только в classic (вне classic оверлей как сейчас).
- **Фон.** `MainActivity`: `GrainOverlay(enabled = false, gradientEnabled = false, …)` в classic — он рисует сплошной
  `colorScheme.background` (проверено), прозрачные `Scaffold` экранов показывают его. Нового кода фона нет.
- **Стекло и тени.** Haze (`hazeSource`/`hazeEffect`/`tesseraGlass`), `tesseraShadow`, `tesseraGlassShadow`,
  `Modifier.blur` в classic не применяются. Глубина — тональные поверхности и штатная elevation компонентов.
- **Пользовательские цвета** (теги, папки — `AccentColor`; аватары — `colorForUser`). Правило M3 «custom colors»:
  цвет гармонизируется к `primary` схемы (`com.google.android.material.color.MaterialColors.harmonize`, MDC уже в
  зависимостях), роли берутся тонами его тональной палитры (`com.google.android.material.color.utilities.TonalPalette`).
  - API: composable-резолвер в `core/ui/theme` — `accentRoles(color: AccentColor): AccentRoles`
    (`accent`, `onAccent`, `container`, `content`, `cardTint`) и перегрузка `accentRoles(seed: Color)` для аватаров
    (`colorForUser` отдаёт `Color`); читает `LocalClassicMaterial`, `colorScheme.primary` и светлоту схемы. Вне classic отдаёт ровно нынешние `container(dark)` / `content(dark)` / `cardTint(dark)`, `accent` =
    `content`, `onAccent` = `container`. Вызовы `AccentColor.container/content/cardTint` в UI переходят на резолвер
    (поведение вне classic не меняется — unit-тест на равенство).
  - Тоны в classic (light / dark): `accent` 40 / 80, `onAccent` 100 / 20, `container` 90 / 30, `content` 10 / 90,
    `cardTint` 95 / 20.
  - Аватары участников в classic: фон — `accent`, инициалы — `onAccent` того же гармонизированного цвета.
  - Теги без выбранного цвета (цвет от хэша имени, `rememberTagChipColors`) в classic — `accentRoles(seed)` от того же
    хэш-цвета.
  - Сигнатуры `AccentColor.chipColors()` / `cardTint()` в `TagColors.kt` остаются, внутри — резолвер: экраны `ui/**`
    компилируются без правок.
  - Unit-тест контраста: `content` к `container` и `onAccent` к `accent` ≥ 4.5:1 — 10 `AccentColor` + 8 цветов
    `UserColors` × light/dark.
- **Иконки.** Material Icons Rounded (как сейчас). Lucide в хроме (шеврон «назад» редактора, панель форматирования,
  меню markdown) в classic заменяется Material-аналогами. Иконки и эмодзи, выбранные пользователем для папок и тегов
  (`EntityIconView`), — данные, остаются.

## 4. Как проверяем «все правила»

1. Classic-ветка компонента = **штатный M3-компонент со штатными параметрами** (`*Defaults.*`, без своих цветов, форм,
   размеров, отступов, теней). Любое переопределение дефолта — **блокер ревью**, кроме строк таблицы исключений §7.
2. Эталонные числа — токены material3 1.5.0-alpha18
   (`https://dl.google.com/android/maven2/androidx/compose/material3/material3-android/1.5.0-alpha18/material3-android-1.5.0-alpha18-sources.jar`,
   `commonMain/androidx/compose/material3/tokens/*Tokens.kt`) и m3.material.io. Из памяти числа не берём.
3. Опорные значения (сняты из токенов):

| Элемент | Токен | Значение |
|---|---|---|
| Top app bar small | `AppBarSmallTokens` | 64dp, заголовок titleLarge, фон surface → surfaceContainer при скролле |
| Top app bar large | `AppBarLargeTokens` | 152dp, заголовок headlineMedium |
| FAB | `FabBaselineTokens` | 56dp, CornerLarge (16dp), primaryContainer |
| Extended FAB | `ExtendedFabPrimaryTokens` | 56dp, CornerLarge, labelLarge, иконка 24dp, Level3 |
| Card filled / outlined | `FilledCardTokens` / `OutlinedCardTokens` | CornerMedium (12dp); filled surfaceContainerHighest; outlined surface + outlineVariant 1dp |
| Navigation drawer | `NavigationDrawerTokens` | 360dp, пункт 56dp, индикатор CornerFull, labelLarge, заголовок секции titleSmall |
| Snackbar | `SnackbarTokens` | inverseSurface, CornerExtraSmall (4dp), bodyMedium, Level3 |
| Search bar | `SearchBarTokens` | 56dp, CornerFull, surfaceContainerHigh, bodyLarge |
| Filter chip | `FilterChipTokens` | 32dp, CornerSmall (8dp), labelLarge, иконка 18dp |
| Dialog | `DialogTokens` | surfaceContainerHigh, CornerExtraLarge (28dp), headlineSmall / bodyMedium |
| Bottom app bar | `BottomAppBarTokens` | 80dp, surfaceContainer, Level2 |
| Bottom sheet | `SheetBottomTokens` | surfaceContainerLow, CornerExtraLargeTop (28dp), ручка 32×4dp |
| Outlined text field | `OutlinedTextFieldTokens` | 56dp, CornerExtraSmall (4dp), outline 1dp |
| Checkbox | `CheckboxTokens` | 18dp, угол 2dp, state layer 40dp |

## 5. Экраны в classic

| Где | Классический вид |
|---|---|
| Список | `TopAppBar` (64dp): ≡ меню · заголовок = папка · действия: поиск, вид список/плитка, теги. `ExtendedFloatingActionButton` «Заметка» (иконка ＋) справа снизу, сжимается в FAB при скролле вниз (`expanded` по направлению скролла). Карточки — `OutlinedCard(modifier)` без `onClick` + `combinedClickable` (у `onClick`-варианта нет long press); закреплённая — иконка `PushPin` в карточке вместо полосы 3dp; выбранная — `secondaryContainer` + иконка `CheckCircle` (у `Card` в 1.5.0-alpha18 нет `checked`, исключение §7); цвет папки — фон `cardTint` из `accentRoles`. Теги внутри карточки — метки `labelMedium` на `container`/`content` формы `shapes.small`. Теги над списком — `FilterChip` со штатными цветами, цвет тега — `leadingIcon` (иконка тега, если задана, иначе точка 18dp цвета `accent`). Режим выделения — контекстный `TopAppBar`: × · «N выбрано» · действия (переместить, удалить / восстановить, выбрать все). Плавающих тулбаров нет. `Snackbar` штатный, `Scaffold` сам ставит его над FAB (без ручного отступа 96dp). Заголовки групп дат — `titleSmall`, `onSurfaceVariant` |
| Поиск | `SearchBar` в развёрнутом виде (`SearchBarDefaults.InputField`), история и подсказки — `ListItem`; фильтры даты и тега — §5 «Попапы» |
| Дровер | `ModalDrawerSheet` + `NavigationDrawerItem` (56dp, пилюля, активный — secondaryContainer, labelLarge, иконка 24dp). Подписи секций — titleSmall. Вложенные папки — отступ (исключение §7). Кнопка «ещё» у папки — `badge`-слот `NavigationDrawerItem` с `IconButton` |
| Редактор | `TopAppBar` (64dp): ← (`Icons.AutoMirrored.Rounded.ArrowBack`) · заголовок = путь папки (titleLarge, одна строка) · действия как сейчас + «ещё» → `DropdownMenu`. Дата правки (сейчас она в шапке, `EditorMeta`) — строкой `Text` bodySmall onSurfaceVariant над телом заметки, под рядом тегов (заголовок заметки — абзац внутри EditText, Compose-элемент между ним и текстом не встанет). Текст: ветка в `rememberEditorStyle()` — Roboto (`Typeface.DEFAULT` вместо Inter и Playfair, в т.ч. карточки ссылок); тело = bodyLarge (16/24), заголовок заметки = headlineSmall (24/32, вместо зашитых 26sp), заголовок H = titleLarge (22/28), подзаголовок = titleMedium (16/24); межстрочный интервал — по `lineHeight` стиля, без лишних 4dp; чекбокс — геометрия `CheckboxTokens` (угол 2dp). Стиль берётся при создании редактора: переключатель живёт на экране «Оформление», где редактора нет. Панель форматирования над клавиатурой — `BottomAppBar(actions = …)` с `IconToggleButton` (Material-иконки), при нехватке ширины — горизонтальный скролл. Контекстная панель таблицы — тот же `BottomAppBar` со своими действиями. Участники — `ModalBottomSheet` + `ListItem` (аватар — leading, роль — trailing + `DropdownMenu`) |
| Попапы (папка, вид тега/папки, выбор тегов, ссылка, меню markdown, фильтры поиска) | Вид модального нижнего листа M3: на всю ширину (макс. 640dp), прижат к низу, верх 28dp, `BottomSheetDefaults.DragHandle()`, `BottomSheetDefaults.ContainerColor`, scrim `BottomSheetDefaults.ScrimColor`, без размытия. Технически — тот же внутренний хост `TesseraPopup` (не окно `ModalBottomSheet`): в редакторе не теряются фокус, клавиатура и выделение (исключение §7). Строки внутри — `ListItem`, кнопки — `TextButton` / `FilledTonalButton` / `Button` по роли |
| Шторки (тема, язык, действия заметки, лицензии) | `ModalBottomSheet` со штатными цветами и ручкой; пункты (`TesseraSheetItem`) — `ListItem` (56dp, leading-иконка 24dp, bodyLarge) |
| Диалоги | штатный `AlertDialog`: кнопки — `TextButton` со штатным цветом (без `error` у «Удалить», без `onSurfaceVariant` у «Отмена») |
| Настройки / Оформление / Лицензии | `LargeTopAppBar` со штатными цветами (без прозрачного фона), заголовок — штатный headlineMedium. Группы — подзаголовок списка (titleSmall, primary, отступ 16dp) + `ListItem` (headline bodyLarge, supporting bodyMedium, leading-иконка 24dp, trailing `Switch` / значение + шеврон), без карточек-подложек и без верхнего регистра. Ползунки — штатный `Slider` |
| Поля ввода (шаринг, ссылка, приглашение, имя папки, поиск тегов) | `OutlinedTextField`; прежний placeholder становится `label` (тот же ключ строки) |
| Шаринг (`ShareSheet`) | `ModalBottomSheet` штатный, строки — `ListItem`, поля — `OutlinedTextField` |
| Раскладка | Поля окна и промежутки — по M3 layout: поля 16dp (compact) / 24dp (medium+), промежуток между карточками 8dp, отступы `ListItem` штатные. Число колонок плитки — как сейчас. Это не переопределение дефолтов компонентов |
| Навигация | Переходы между экранами — M3 shared axis X: вперёд — входящий экран сдвигается с +30dp и проявляется, уходящий сдвигается на −30dp и гаснет; назад — зеркально. Длительность и кривая — `MotionScheme.standard()` / `StandardMotionTokens`, не `TesseraTransitions`. `ScreenMotionWrapper` (затемнение, размытие, скругление под экраном) в classic выключен |

## 6. Планшеты и широкие окна (только classic)

**Зависимость.** `androidx.compose.material3.adaptive:adaptive-layout` и `:adaptive-navigation` без явной версии —
их ведёт `compose-bom` 2026.06.00 (там 1.2.0; проверено по pom BOM). Совместимость с material3 1.5.0-alpha18 /
AGP 8.13 / SDK 36 подтверждается компиляцией в первом срезе; не собирается — стоп и вопрос пользователю.

**Механизм.** В classic маршрут списка рисует `ListDetailPaneScaffold` с
`rememberListDetailPaneScaffoldNavigator<String>()`; ключ содержимого — маршрут вложенного редактора
`editor/{noteId}?fromDraft={…}` (строка, без `Parcelable`: плагина parcelize в проекте нет).
Две панели = `navigator.scaffoldDirective.maxHorizontalPartitions > 1` (на телефоне и medium-ширине — одна, на
expanded ≥ 840dp — две). Вне classic маршрут списка — ровно как сейчас.

- **Одна панель (compact, medium).** Заметка открывается прежним маршрутом `editor/{noteId}` — телефонный поток не
  меняется, переход — shared axis (§5).
- **Две панели (expanded).** Слева список, справа редактор выбранной заметки (`navigator.navigateTo(Detail, key)`).
  Пока ничего не выбрано — заглушка: иконка `Icons.Rounded.Description` 48dp + «Выберите заметку» (bodyLarge,
  onSurfaceVariant) по центру панели. FAB «Заметка» открывает черновик в панели деталей. Открытая заметка в списке
  подсвечена фоном `surfaceContainerHighest` (контейнер filled-карточки; исключение §7). Приоритет фона карточки:
  выбрана (`secondaryContainer`) > открыта (`surfaceContainerHighest`) > цвет папки (`cardTint`) > штатный. Дровер
  папок — модальный. Настройки, Оформление, Лицензии — на весь экран, как сейчас.
- **Редактор в панели** — та же логика, что у маршрута. Тело `editorDestination` выносится в общий composable
  (например `EditorEntry(noteId, isDraftEntry, onClose)`), его зовут и маршрут, и панель:
  - `NoteEditorViewModel` читает `noteId` из `SavedStateHandle` (как сейчас), поэтому в панели редактор живёт во
    вложенном `NavHost` с тем же маршрутом `editor/{noteId}` — один `ViewModelStoreOwner` на открытую заметку;
    `fromDraft` — аргумент навигации, уходит в `NoteEditorScreen(isDraftEntry = …)`, как сейчас;
  - `NoteEditorViewModel.flushAndLeave()` начинает возвращать `Job` записи (сейчас `Unit`; вызов маршрута результат
    игнорирует — поведение маршрута не меняется);
  - «назад» — **один** обработчик: `BackHandler` редактора (активен, только пока панель деталей открыта) → спрятать
    клавиатуру → `flushAndLeave()` → `navigator.navigateBack()`. Предиктивная анимация между панелями не используется;
    после expanded → compact тот же обработчик;
  - удаление: `viewModel.delete()` → закрыть; выход из общей заметки: `leave()`, закрыть по `state.left` или через
    `LeaveWaitMs`, только если эта заметка всё ещё открыта в панели;
  - смена заметки (тап по другой карточке, FAB): `flushAndLeave()` текущей → открыть новую.
- **Закрытие панели хостом** (`closeDetail()` = `flushAndLeave()` → `join()` → `navigator.navigateBack()`) — перед:
  - действием списка над открытой заметкой (удалить, в архив, в корзину, восстановить, перенести, удаление в режиме
    выделения) и сменой папки / раздела, после которой её нет в списке — действие выполняется только после `join()`;
  - уходом с маршрута списка (Настройки и всё поверх): панель не остаётся висеть в бэкстеке без хозяина, пустой
    черновик удаляется как при «назад».
  Инвариант: поздняя запись редактора не отменяет действие списка (`baseline.copy(...)` не возвращает архив / корзину /
  удаление) — unit-тесты VM на архив, восстановление из корзины и удаление.
- **Смена ширины.** Expanded → compact с открытой панелью: scaffold показывает одну панель деталей, «назад» — к
  списку. Compact → expanded с открытым маршрутом `editor/…`: маршрут остаётся на весь экран до «назад», в панель не
  переносится. Выбранная заметка переживает поворот и пересоздание (сохраняемое состояние навигатора).
- **Выключение classic**: переключатель — на экране «Оформление», к этому моменту панель уже закрыта уходом с
  маршрута списка (выше). Отдельной логики нет.
- Попапы (`TesseraPopup`) в двух панелях — в пределах панели, из которой открыты (исключение §7).

## 7. Исключения (в M3 baseline нет штатного аналога; делаем на штатных токенах)

| Что | Почему | Как |
|---|---|---|
| Попапы на хосте `TesseraPopup` | `ModalBottomSheet` — отдельное окно: в редакторе ломает фокус, IME, выделение | Внутренний хост, вид и токены нижнего листа (§5) |
| Свайпы карточек | M3 baseline не описывает свайп-действия списка | Логика как есть; цвета — роли схемы (`errorContainer`, `tertiaryContainer` …), формы — шкала `Shapes()` |
| Стек аватаров участников | нет аналога | 24dp аватары, кольцо `surface`, гармонизированные цвета |
| Точки выбора цвета и сетка иконок (вид тега/папки) | нет M3 color picker | Круги 40dp, выбранный — кольцо `primary` 2dp, тач-таргет 48dp |
| Редактор таблиц | нет аналога | Как есть, тема — из `MaterialTheme` (уже `OverlayTheme`) |
| Отступ вложенных папок в дровере | M3 drawer плоский | +16dp на уровень внутри `NavigationDrawerItem` |
| Панель форматирования над IME | в baseline нет панели над клавиатурой | Штатный `BottomAppBar` (80dp) с `IconToggleButton`; `windowInsets = WindowInsets(0)` — над клавиатурой системные отступы уже учтены |
| Выбранная карточка | у `Card` в 1.5.0-alpha18 нет `checked` | `secondaryContainer` + `CheckCircle` |
| `ListItem` на тональных подложках (шторки, дровер, попапы) | штатный фон `ListItem` дал бы полосы на `surfaceContainerLow` | `ListItemDefaults.colors(containerColor = Color.Transparent)` |
| Попапы в двух панелях | хост `TesseraPopup` заполняет родителя | В пределах своей панели |
| Подсветка открытой заметки (две панели) | у карточки нет состояния «активна» | Фон `surfaceContainerHighest`, приоритет §6 |
| Поиск (решение 2026-12-01) | окно `SearchBar` / `ExpandedFullScreenSearchBar` перекрыло бы попапы-фильтры (они в основном окне) | `SearchBarDefaults.InputField` + `SearchBarDefaults.colors()` в композиции, на весь экран |
| Хост попапа (решение 2026-12-01) | как `ModalBottomSheet`: у листа нет своих полей содержимого | Без полей и `spacedBy`; не-`ListItem` содержимое — 16dp само; подвал — 24/16dp, кнопки справа через 8dp; `tonalElevation` 0dp |
| Метки тегов в карточке | нет мелкого чипа в M3 | `labelMedium`, `shapes.small`, роли `container`/`content` (§3) |
| Пользовательские цвета и иконки тегов/папок | данные пользователя | Гармонизация + тональные роли (§3); иконки как есть |

## 8. Тесты

- **Регрессия «выключен — как было»:** 18 из 19 существующих Roborazzi-классов и их golden не меняются
  (`classic = false` по умолчанию). Единственное задуманное изменение — `ui/settings/AppearanceScreenScreenshotTest`:
  строка переключателя видна и в выключенном состоянии; golden перезаписывает оркестратор после просмотра compare.
  Новый красный verify чужого класса (против списка красных на базе `master`) — блокер.
- **Unit:** DataStore-ключ (дефолт `false`, запись/чтение), `SettingsViewModel.setClassicMaterial`; `accentRoles` вне
  classic равен нынешним `container/content/cardTint`; контраст ролей classic (10 `AccentColor` + 8 `UserColors` ×
  light/dark); `TesseraTheme(classic = true)` даёт `Typography()`, `Shapes()`, `MotionScheme.standard()`, эталонную схему
  при `dynamicColor = false` и `LocalClassicMaterial = true` (Compose-тест читает `MaterialTheme.*`);
  `flushAndLeave()` возвращает `Job`, после его `join()` архив / восстановление из корзины / удаление из списка не
  откатываются записью редактора (§6).
- **Roborazzi classic** (новые классы, golden пишет оркестратор): витрина общих компонентов, список (список/плитка,
  выделение), поиск, дровер, редактор, настройки, оформление (с переключателем), шторка темы — light и dark. Expanded
  list-detail — один кадр.
- **Instrumented** (`app/src/androidTest`): переключатель в «Оформлении» → список перерисован (верхняя панель 64dp,
  есть FAB, нет стеклянной плашки); выключение возвращает плашку; значение переживает убийство процесса; expanded-эмулятор
  или `wm size` планшетный — открытие заметки в панели деталей, «назад» закрывает её.
- **QA на устройстве:** настоящие экраны в classic — light/dark × 4 стиля схемы × Android 12+ и эталонная схема,
  шрифт ×1.3, планшетная ширина. Таблица «элемент · токен M3 (значение) · факт · статус» в
  `docs/superpowers/qa/classic-material-design-diff.md`. Макетов нет — эталон §4.

## 9. Строки (en / ru)

| Ключ | en | ru |
|---|---|---|
| `settings_classic_material_title` | Classic Material You | Классический Material You |
| `settings_classic_material_subtitle` | Standard Google Material 3 style | Стандартный стиль Google Material 3 |
| `notes_create_note_extended` | Note | Заметка |
| `editor_no_note_selected` | Select a note | Выберите заметку |

Переиспользуются: `notes_selection_count` («%1$d selected» / «Выбрано: %1$d») — заголовок контекстной панели;
`create_note` — `contentDescription` FAB; `search_hint` — подсказка `SearchBar`.

## 10. Вне объёма

- Фон окна на холодном старте (XML `windowBackground`): до первого кадра Compose он брендовый при любой теме уже сейчас.
- M3 Expressive-компоненты (`HorizontalFloatingToolbar`, `ButtonGroup`, морфинг форм) — противоречат выбору baseline.
- Синхронизация переключателя между устройствами.

## 11. Кандидаты на уборку (не в этой ветке)

- Мёртвый код: `TesseraSnackbarHost`, `NoIndication`, `brandRipple` (KDoc «installed globally» устарел), объект `Motion`,
  неиспользуемые `TesseraShape.noteCard` / `fabSmall` / `formatBarTop`, обвязка shared elements (`SharedTransitionLayout`,
  `LocalSharedTransitionScope`, `LocalAnimatedVisibilityScope` без читателей).
- `.claude/rules/tessera.md`, раздел «Редактор (Aztec)»: редактор нативный (`specs/2026-11-06-native-editor-design.md`),
  `core/text` больше не спаннеры Aztec.
