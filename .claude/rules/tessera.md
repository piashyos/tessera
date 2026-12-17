# Tessera — правила кода (читают роли команды, проверяет review)

Android, один модуль `:app`, пакет `app.tessera`. Kotlin + Compose (Material 3), Hilt, Room,
WorkManager, Firebase Auth/Firestore, Drive для картинок, Aztec для редактора.
Эталон — код рядом, а не общие практики. Правило расходится с соседним кодом — спроси, не выбирай молча.

## Слои

| Пакет | Что живёт | Нельзя |
| --- | --- | --- |
| `domain/model`, `domain/repository`, `domain/usecase` | модели, интерфейсы репозиториев, юзкейсы | импорт `data`, `ui`, Android/Room/Firebase |
| `data/local` (entity, dao, `NotesDatabase`, `MigrationNToN+1`) | Room | — |
| `data/repository`, `data/remote`, `data/drive`, `data/images`, `data/mapper` | реализации репозиториев, Firestore, Drive, маппинг entity/dto ↔ domain | отдавать entity/dto наружу |
| `sync/` | воркеры WorkManager (`@HiltWorker`) | UI |
| `core/di` | Hilt-модули | бизнес-логика |
| `core/ui/theme`, `core/ui/tessera`, `core/ui/components` | токены и общие компоненты `Tessera*` | данные, навигация, ViewModel |
| `core/text` | Markdown/HTML-конвертер, спаннеры, AutoTitle | Compose |
| `ui/<экран>` | `*Screen`, `*ViewModel` (`@HiltViewModel`, `StateFlow`), `*State`, `components/` | прямой доступ к DAO/Firestore |

Новый репозиторий — интерфейс в `domain/repository`, реализация в `data/repository`, биндинг в `core/di`.

## Дизайн-система

- Цвета — только `MaterialTheme.colorScheme.*` (палитры `TesseraBrand*/Neutral*/Slate*/Sage*` в `Theme.kt`).
  В пакете `app.tessera.ui.*` сырых `Color(0x…)` нет, и новых не появляется. Hex допустим только в `core/ui/theme`.
- Типографика — `MaterialTheme.typography.*` (`TesseraTypography`: Inter, PlayfairDisplay для заголовков).
- Отступы — `TesseraSpacing` (сетка 4dp). Скругления — `MaterialTheme.shapes` / `TesseraShape`.
  Движение — `TesseraMotion` / `MaterialTheme.motionScheme`. Литерал `dp` — только для размеров
  конкретного элемента (иконка, высота строки), как у соседей.
- Перед новым компонентом — поиск в `core/ui/tessera` и `core/ui/components` через codebase-memory.
  Есть похожий — бери или расширь **необязательным параметром с прежним дефолтом**.
  Правка общего компонента меняет все экраны.
- Источник визуала — `design/mockups/screens/*.html` (кадр 375×812, токены `tokens.css`) и спека
  в `docs/superpowers/specs/`. Figma — если дали ссылку.
- Тёмная тема и все палитры — каждое новое UI-место смотрится в light и dark.
- **Ничего не появляется из ниоткуда.** Элемент, который появляется, исчезает или сменяется по состоянию
  (тогл, выбор, загрузка, режим), анимируется, а не прыгает. Голый `if (state) { … }` вокруг видимого элемента — находка ревью.
  - Строки и блоки в колонке — `AnimatedVisibility` с `expandVertically + fadeIn` / `shrinkVertically + fadeOut`.
  - Смена одного содержимого на другое — `AnimatedContent` (проявление и `SizeTransform`).
  - Элементы `LazyColumn`/`LazyGrid` — `Modifier.animateItem()` со стабильным `key`.
  - Изменение размера контейнера — `animateContentSize`.
  - Спеки — `TesseraMotion.smoothSpring()` / `snappySpring()` или `MaterialTheme.motionScheme`.
  - Исключение — первый кадр экрана: сохранённое состояние стоит на месте сразу, без анимации входа.
  - Проверка — тест при остановленных часах (`mainClock.autoAdvance = false`): на промежуточном кадре элемент
    в дереве с неполной высотой или прозрачностью. На устройстве — `screenrecord` и раскадровка.

## Строки и ресурсы

- Каждая новая строка — сразу в `res/values/strings.xml` и `res/values-ru/strings.xml`, в новом Compose-коде
  текст только через `stringResource`.
- Иконки — Lucide (`libs.icons.lucide`) или material-icons, как у соседей. Новый drawable — векторный.

## Данные

- Схема Room меняется только так: `version` в `NotesDatabase` +1, `MigrationNToN+1.kt`, экспортированная
  `app/schemas/.../N.json` в диффе и тест `MigrationNToN+1Test` (образец — `Migration6To7Test`).
- Firestore: правка формата документа → правка `firestore.rules` и тест в `firestore-rules-tests/`.
- Идентификаторы — value-классы домена (`NoteId`, `FolderId`, `UserId`), не голые String.

## Редактор (Aztec) — грабли

Перед правкой `ui/editor` или `core/text` прочитай в auto-memory: `aztec_blank_line_invariants`,
`aztec_heading_span_internals`, `aztec_async_image_sizing`, `aztec_image_intrinsic_sizing`,
`markup-goes-crazy-backspace-list-into-heading`. Конвертер HTML↔Markdown — круговой: любой новый тег
проверяется round-trip тестом в `MarkdownHtmlConverterTest`.

## Тесты

- Unit (JUnit5 + vintage, Robolectric, Turbine, MockWebServer) — `app/src/test`, рядом по пакету.
  Новая нетривиальная логика (ветвление, разбор, расчёт) — с тестом.
- Скриншоты Roborazzi — golden в `app/src/test/screenshots`. Проверка — `verifyRoborazziDebug --tests '<класс>'`.
  Golden пишет только оркестратор и только с фильтром (`recordRoborazziDebug --tests '<класс>'`; без фильтра
  перезапишутся все), после просмотра `app/build/outputs/roborazzi/*_compare.png`. Роль с красным verify
  отчитывается, а не перезаписывает.
- Instrumented (`app/src/androidTest`, `HiltTestRunner`) — для всего, что Robolectric маскирует:
  декод Bitmap/URI, жесты, IME, реальный Aztec. См. memory `robolectric_bitmapfactory_bounds_mode`.
- Robolectric `UnsatisfiedLinkError RenderNodeNatives` в полном прогоне — сначала перепрогон класса
  отдельно (memory `robolectric_native_graphics_flake`).
- Запрещено ради зелёного прогона: `@Ignore`, удаление/ослабление ассерта, `@Suppress`, перезапись golden.

## Релизная сборка

- `assembleRelease` / `bundleRelease` — только по команде пользователя.
- Перед ней сверь версию в `app/build.gradle.kts` (`defaultConfig`) с прошлой релизной сборкой —
  `versionCode` в `app/build/outputs/apk/release/output-metadata.json`. Текущий `versionCode` не больше
  прошлого, а правки с тех пор были — подними версию до сборки (от большего из двух):
  - `versionCode` +1 — всегда: Play не примет сборку с уже загруженным кодом;
  - `versionName` по semver: только фиксы — patch (`0.5.0` → `0.5.1`), новая фича — minor (`0.5.1` → `0.6.0`),
    major — только по слову пользователя.
- Файла нет — спроси пользователя, какая версия последней ушла в релиз.
- Команда на релизную сборку — это апрув правки этих двух строк, и только их.
- В отчёте: версия было → стало и путь к артефакту. Коммит бампа — `chore(release): 0.5.1 (16)`, по команде.

## Стиль

- Минимальный дифф в слое, которому изменение принадлежит. Баг чинится в общей функции, а не в одном вызове.
- Комментарии и плотность — как у соседей. Никаких абстракций, конфигов и зависимостей «на будущее».
- Новая зависимость, `libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml` — только по
  апруву пользователя (material3/Hilt ограничены — memory `material3_version_constraints`). Исключение —
  бамп версии перед релизной сборкой (раздел «Релизная сборка»).
- Попутный рефакторинг не делать — перечислить в отчёте как кандидат на уборку.
- Коммиты — Conventional Commits со скоупом (`feat(editor): …`, `fix(notes): …`), только по команде пользователя.
