# Ссылки, карточки-превью и пикер иконок/эмодзи — план

> **Для ролей:** исполнение — командой сессий `feature-team` (оркестратор + data / ui / feature / qa / review).
> Каждая роль ведёт свой Chunk по TDD (`.claude/agents/android-senior.md`), шаги отмечает чекбоксами в отчёте.
> Коммитов нет — только по команде пользователя (rules «Стиль»).

**Цель:** ссылки на тексте и карточки-превью URL в редакторе; модалка оформления без стеклянного поля, с расширенным
набором иконок и пикером эмодзи; удаление `FloatingCapsule`.

**Архитектура:** формат — Markdown-диалект `notedoc` (`Mark.Link`, `NoteBlock.LinkCard`); движок — новый спан метки,
временный спан подсветки, объект-карточка по образцу картинки; метаданные — `LinkPreviewRepository` поверх Room-кэша
(v9) и OkHttp; модалка — существующие `TesseraInputField`, `TesseraChipRow`, `IconCell`/`DotSlot`.

**Стек:** Kotlin, Compose M3, свой `EditText`, Room, OkHttp, Coil, Hilt, JUnit5/Robolectric/Roborazzi.

Worktree: `/Users/vorislove/.config/superpowers/worktrees/notes/links-and-icon-picker`, ветка
`feature/links-and-icon-picker` (от `master` `ee8221b`). Граф: `Users-vorislove-.config-superpowers-worktrees-notes-links-and-icon-picker`.

---

## 1. Источники

- Спека: `docs/superpowers/specs/2026-11-20-links-and-icon-picker-design.md` (далее «спека»).
- Опора: `docs/superpowers/specs/2026-11-06-native-editor-design.md` §4–6, §11.
- Макет: **нет** (`design/mockups/screens` удалён в `f9d9a8e`). Все состояния — «без макета»: видимое по спеке (§4.4,
  §4.5, §6), сверка — скринами пользователю (light/dark).

| NN | Экран | Состояние | Источник |
| --- | --- | --- | --- |
| 01 | Редактор | текст со ссылкой и голым URL | спека §4.1–4.2 |
| 02 | Редактор | модалка «Ссылка»: новая / ошибка / существующая (с «Удалить») | спека §4.4 |
| 03 | Редактор | карточка: загрузка·заглушка / загружено / офлайн | спека §4.5 |
| 04 | Список | превью заметки со ссылкой и карточкой | спека §3.6 |
| 05 | Модалка папки | новая папка, вкладка «Иконки» | спека §6 |
| 06 | Модалка тега | вкладка «Эмодзи», категория, выбран эмодзи | спека §6 |
| 07 | Модалка «Добавить тег» | поле на `TesseraInputField` | спека §6 |

## 2. Спека против макета, как делаем

Макета нет — расхождений нет. Решения пользователя (2026-11-20) — спека §1, дословно по выбору:
эмодзи — «Свой набор в Compose»; вставка URL — «Строка → карточка, текст → ссылка»; карточка — «Компактная
горизонтальная»; Mac — «Только Android, Mac — отдельной задачей»; дизайн утверждён («да», 2026-11-20).

## 3. Решения D1…Dn

- **D1. Формат.** Markdown остаётся; `Mark.Link(url)` = `[текст](url)`, `NoteBlock.LinkCard(url)` = строка `<url>`
  (спека §3.2–3.3). Room заметок и `firestore.rules` не меняются. Голый URL — только подсветка при показе.
- **D2. Схемы.** Только http/https; ввод без схемы → `https://` (`normalizeLinkUrl`, спека §3.4). Превью — только https.
- **D3. Кэш превью.** Room: таблица `link_previews`, `NotesDatabase` 8 → 9, `Migration8To9`, `app/schemas/.../9.json`,
  `Migration8To9Test`. Свежесть 7 дней, неудачи не кэшируются. Не синхронизируется.
- **D4. Загрузка.** Отдельный `OkHttpClient` без интерцепторов Drive и cookies; https; только `text/html`; ≤ 256 КБ;
  таймауты 5/10/15 с; разбор без зависимостей (спека §5).
- **D5. Граница движок ↔ данные.** Интерфейс движка `LinkCardSource` (как `ObjectImageSource`), реализация хоста
  `NoteLinkCardSource` + фабрика (как `NoteObjectImageSourceFactory`) поверх `LinkPreviewRepository` и Coil.
- **D6. Карточка — фиксированная высота 80dp** во всех состояниях: приход данных — только перерисовка.
- **D7. Открытие ссылки** — `ACTION_VIEW` в `try/catch` без `resolveActivity`; неудача — `Toast` `link_open_failed`
  (у редактора нет снекбара, глобальный не трогаем).
- **D8. Вставка URL → карточка** — только системное «Вставить» в пустой `Body` без выделения; `commitText` IME — текст.
- **D9. Модалка оформления.** Поле имени — `TesseraInputField`; вкладки — `TesseraChipRow` (contentPadding 0);
  эмодзи — свой набор (8 категорий, ~300, `hasGlyph`-фильтр); формат `lucide:`/`emoji:` прежний.
- **D10. Удаление `FloatingCapsule`** вместе с `capsuleScale*`, `CapsuleScaleTest`, токенами `Capsule*` в `Color.kt`.

## 4. Реестр компонентов (ресёрч до создания)

| Элемент | Запрос в codebase-memory · что нашлось | Решение | Роль |
| --- | --- | --- | --- |
| Поле ввода в модалках | `TesseraInputField\|TesseraTextField` → `core/ui/components/TesseraInputField.kt` (единый инпут, `surfaceContainerHigh`, `TesseraShape.input`), уже в `MembersSheet`, `ShareSheet` | берём `TesseraInputField` как есть | ui, feature |
| Стеклянная капсула | `FloatingCapsule` → только `AppearancePopup` (2 места) + превью; `capsuleScale` → только `CapsuleScaleTest` | удаляем | ui |
| Переключатель «Иконки / Эмодзи» | `TesseraChipRow\|SegmentedButton` → `core/ui/tessera/TesseraChipRow.kt` (`LazyRow` FilterChip, `contentPadding` параметр); сегментного в `core/ui` нет | берём `TesseraChipRow(contentPadding = 0)` | ui |
| Ячейка сетки иконки/эмодзи | `AppearancePopup.IconCell` (private, 44dp, `secondaryContainer` при выборе) + `EntityIconView` | берём `IconCell` + `EntityIconView(Emoji)` | ui |
| Ряд категорий эмодзи | `AppearancePopup.DotSlot` (private, 40dp, `selectable`, радио) — ряд цветов | берём `DotSlot` с эмодзи-образцом | ui |
| Набор эмодзи | `emoji\|Emoji` → только `EntityIcon.Emoji`, `isAcceptableEmoji` | новый `core/ui/tessera/EmojiCatalog.kt` (данные + `hasGlyph`-фильтр) — общего нет | ui |
| Набор иконок | `LucideIconSet` в `EntityIcon.kt` | расширяем; подпись рядом с ключом | ui |
| Кнопка «Ссылка» | `EditorFormatBar.FormatToggle` (private) | ещё один `FormatToggle` | feature |
| Модалка «Ссылка» | `TagPickerPopup` (`TesseraPopup` + поле + кнопка), `AppearancePopup` (футер Отмена/Сохранить, `TextButton` в шапке) | новый `ui/editor/components/LinkPopup.kt` на `TesseraPopup` + `TesseraInputField` по образцу двух соседей | feature |
| Спан ссылки | `MarkSpans.kt` (`MarkSpan`, `markSpanOf`) | новый `LinkMarkSpan` там же | feature |
| Подсветка голого URL | спанов-«временных» нет (поиск/замена — этап 5) | новый `AutoLinkSpan` в `engine/spans` | feature |
| Карточка-объект | `ObjectSpan`, `ImageObjects`, `ObjectImageSource`, `NoteObjectImageSource(+Factory)` | расширяем `ObjectSpan` блоком `LinkCard`; новый `LinkCardSource` по образцу `ObjectImageSource`; новый `NoteLinkCardSource(+Factory)` по образцу | feature |
| Загрузчик Coil | `coil` в `build.gradle.kts`; `TesseraImageLoader` — для `tessera-img` | Coil `ImageLoader` (без новых зависимостей) | feature |
| Превью-данные | `LinkPreview\|OkHttp` → OkHttp есть (Drive) | новые `LinkPreview`, `LinkPreviewRepository`, entity/DAO/fetcher/parser | data |

## 5. Срезы

Порядок: **волна 1** — Chunk 1 (data) ‖ Chunk 2 (ui) ‖ Chunk 3 (feature): зоны не пересекаются, новых доменных типов
друг у друга не ждут. Чужая ошибка компиляции во время волны — перезапуск позже, затем в отчёт. Затем Chunk 4 →
Chunk 5 (feature, последовательно; Chunk 4 — после приёмки Chunk 2, оба правят `strings.xml`; Chunk 5 — после приёмки
Chunk 1). Затем Chunk 6 (qa). После каждой волны/среза — сессия `review`.

### Chunk 1 — data: превью ссылок

Зона: `domain/**`, `data/**`, `core/di/**`, `app/schemas/**`, `app/src/test/.../data/**`, `test/fakes/**`.

- [ ] `domain/model/LinkPreview.kt`, `domain/repository/LinkPreviewRepository.kt` (спека §5).
- [ ] `parseLinkPreview(html, baseUrl)` + тесты: og → twitter → `<title>`, site_name, image (относительный → абсолютный,
      только https), сущности, схлопывание пробелов, обрезка 300.
- [ ] Загрузчик (`data/remote`): https-only, финальный url https, `text/html`, ≤ 256 КБ, таймауты, без cookies,
      отдельный клиент; тесты на `MockWebServer` (не-HTML → null, большой body читается до лимита, редирект на http → null,
      таймаут → null). MockWebServer — http: тестируемый шов (параметр/фабрика клиента или флаг «разрешить http» только
      в тесте), прод-путь https-only проверяется отдельным тестом.
- [ ] Room: `LinkPreviewEntity`, `LinkPreviewDao`, `NotesDatabase` v9, `Migration8To9`, экспорт `9.json`,
      `Migration8To9Test` (по `Migration6To7Test`).
- [ ] `LinkPreviewRepositoryImpl`: свежесть 7 дней, неудача → старый кэш или null, никогда не бросает; тесты.
- [ ] Биндинг в `core/di`; фейк `FakeLinkPreviewRepository` в `test/fakes` для feature.

**Готово, когда:** компилируется; `gw.sh :app:testDebugUnitTest --tests 'app.tessera.data.*'` (+ пакет миграций) зелёные
с числами; `9.json` в диффе; ни entity, ни dto не выходят из `data`.

- [x] **Принято оркестратором 2026-11-20** (до review-гейта волны 1): дифф `NotesDatabase`/`core/di`/`Migration8To9`/
      fetcher просмотрен; `gw.sh :app:testDebugUnitTest --tests 'app.tessera.data.*'` → всего 230, упало 0
      (`Migration8To9Test` 1, `LinkPreviewFetcherTest` 12, `LinkPreviewParserTest` 10, `LinkPreviewRepositoryImplTest` 8).
- [x] **Ревью волны 1 (review-1) закрыто:** локальная сеть (предикат + `PublicOnlyDns`), линейный разбор HTML (тесты с
      таймаутом 2 с), отмена `Call`, суррогаты — `app.tessera.data.*` → всего 244, упало 0 (прогон оркестратора).

### Chunk 2 — ui: модалка оформления, удаление капсулы

Зона (расширена оркестратором): `core/ui/**`, `ui/notes/components/AppearancePopup.kt`,
`ui/editor/components/TagPickerPopup.kt`, `ui/editor/components/EditorFormatBar.kt` (только KDoc про капсулу),
`res/values{,-ru}/strings.xml` (ключи `appearance_tab_icons`, `emoji_category_*`, `icon_*`), тесты этих файлов в
`app/src/test` (в т.ч. `ui/notes/**`, `core/ui/**`); в `app/src/androidTest` — только правки компиляции ссылок на
удалённое поле эмодзи, если есть.

- [ ] Удалить `FloatingCapsule.kt`, `CapsuleScaleTest.kt`, `Capsule*` в `Color.kt`, строку KDoc в `EditorFormatBar`.
- [ ] `AppearancePopup`: имя папки → `TesseraInputField`; поле эмодзи и `lastGrapheme` удалить.
- [ ] `TagPickerPopup`: `Surface(20dp) + TesseraTextField` → `TesseraInputField` (тест-тег доступен тестам).
- [ ] `LucideIconSet` +≥45 иконок (проверены в `icons-lucide 1.1.0`): inbox, archive, file-text, notebook, pencil,
      clipboard-list, list-checks, target, trophy, rocket, zap, flame, sun, moon, cloud, umbrella, snowflake, mountain,
      tree-pine, flower-2, apple, pizza, cake, wine, shopping-bag, credit-card, piggy-bank, receipt, building-2,
      stethoscope, pill, activity, bike, tent, map, map-pin, globe, train-front, ship, headphones, film, tv, laptop,
      smartphone, wrench, lock, key, bell, mail, message-circle, phone, smile, cat, dog, fish, bird, sprout, brain,
      puzzle, guitar, mic, shirt, gem, sparkles. Старые 30 ключей и порядок — без изменений, новые после.
      Подпись `@StringRes` рядом с ключом, без `else`-подписи. Строки `icon_<key>` en/ru.
- [ ] `EmojiCatalog.kt`: `EmojiCategory` (8, с `@StringRes` и образцом), ~300 эмодзи ≤ Emoji 12, фильтр
      `Paint().hasGlyph`. Тесты: каждый проходит `isAcceptableEmoji`, нет дублей, у каждой категории ≥ 20.
- [ ] Раздел «Иконка»: `TesseraChipRow` вкладок; «Иконки» — как сейчас; «Эмодзи» — ряд категорий на `DotSlot`, сетка
      на `IconCell`: «Без иконки», сохранённый вне набора, категория. Начальная вкладка/категория по текущей иконке.
- [ ] Тесты: подписи Lucide уникальны и непусты; выбор эмодзи → `onSave(…, "emoji:…")`; эмодзи вне набора виден
      выбранным; вкладка открывается по иконке. Старые тесты поля эмодзи переписать под пикер (не ослаблять).
- [ ] Roborazzi: `AppearancePopup` обе вкладки light/dark, `TagPickerPopup`; golden не писать — в отчёт.

**Готово, когда:** компилируется; тесты `app.tessera.core.ui.*`, `app.tessera.ui.notes.*` с числами;
`verifyRoborazziDebug --tests` по скриншот-классам среза — список изменённых golden в отчёте; в `app.tessera.ui.*`
нет новых `Color(0x…)`.

- [x] **Принято оркестратором 2026-11-20** (до review-гейта): 94 иконки (30 старых без изменений), ~600 эмодзи в 8
      категориях; unit `app.tessera.core.ui.*` + `app.tessera.ui.notes.*` → всего 243, упало 0; verify 3 классов → 6
      ожидаемых падений, compare просмотрены (плоское поле 16dp, вкладки, категории, сетка; поле тега); **golden записаны
      оркестратором** (6 шт.: `appearance_popup_tag_{light,dark}`, `appearance_popup_folder_name_taken_{light,dark}`,
      `editor_tag_picker_{light,dark}`), повторный verify 26/0.

### Chunk 3 — feature: диалект `notedoc`

Зона: `core/text/**` и тесты; `ui/editor/engine/**` — только то, без чего не компилируется (ветки `when` по `Mark` и
`NoteBlock`: `Link` → простой `LinkMarkSpan`, `LinkCard` → объект-заглушка как у стадии 1).

- [ ] `normalizeLinkUrl`, `findUrls`, `singleUrlOrNull` + тесты (спека §3.4).
- [ ] `Mark.Link`, `NoteBlock.LinkCard`; нормализация правила 14–16 + тесты в `NoteDocNormalizeTest`.
- [ ] Инлайн-разбор ссылок, запись (ссылка снаружи, `\[` `\]`, `<url>` при несбалансированных скобках), запасная форма,
      `needsCheck` с `[`; тесты в `InlineMarkdownTest`.
- [ ] Блок-карточка в `NoteMarkdown` (чтение/запись), `- <url>` и инлайн `<url>` — литерал; тесты в `NoteMarkdownTest`.
- [ ] `NoteMarkdownPropertyTest`: генератор с `Link` и `LinkCard`, неподвижная точка; корпус — старые литералы
      `[a](b)` без схемы, `[x](javascript:…)`.
- [ ] `MarkdownPreview`, `AutoTitle`, `SmartSearch` — спека §3.6, тесты.

**Готово, когда:** компилируется; `--tests 'app.tessera.core.text.*'` и тесты движка `app.tessera.ui.editor.engine.*`
зелёные с числами (движок не сломан).

- [x] **Принято оркестратором 2026-11-20** (review-гейт Chunk 3 идёт параллельно с Chunk 4): `core.text` + `engine` →
      всего 841, упало 0 (прогон оркестратора); property-тест 200 000 документов — по отчёту роли. Перенесено в Chunk 4:
      `links = true` в engine-фаззинге (после правил `insertDoc`/typing attributes), линейный `scanLinks`.
- [x] Ревью волны 1 по Chunk 2 закрыто: `fieldModifier`, FE0F (74), «вне набора» от сохранённого, e2e
      `TagFolderAppearanceTest` на пикер, мелочи — `core.ui` + `ui.notes` → 249/0; golden
      `appearance_popup_folder_name_taken_{light,dark}` перезаписаны оркестратором (цветные образцы), verify 16/0.

### Chunk 4 — feature: ссылка в движке

Зона: `ui/**` (editor), `core/text/**`, `res/**`, тесты. Перед правкой — memory про движок/Aztec из rules.

- [ ] `LinkMarkSpan` (primary + подчёркивание из `EditorStyle`), `DocBinder` круг; `Link` вне typing attributes.
- [ ] `FormatState.link`.
- [ ] `AutoLinkSpan`: расстановка при загрузке и правках, не в `Mono`/`Code`/`Link`, не в Markdown.
- [ ] Тап по ссылке/голому URL → `onOpenLink` (редактор и чтение), без каретки; `ACTION_VIEW` + `Toast`.
- [ ] Кнопка в `EditorFormatBar`; `LinkPopup`; применить / изменить / вставить / удалить — одна запись undo.
- [ ] Строки §8 спеки (кроме ключей Chunk 2) en/ru.
- [ ] Тесты Robolectric: круг, набор на конце, `AutoLinkSpan` вне Markdown, применение/снятие + undo; Roborazzi
      `LinkPopup` (3 состояния) и панель с кнопкой.

**Готово, когда:** компилируется; `--tests 'app.tessera.ui.editor.*' 'app.tessera.core.text.*'` с числами; verify
скриншот-классов среза, изменённые golden — в отчёте.

- [x] **Принято оркестратором 2026-11-20** (review-гейт Chunk 4 идёт): `ui.editor.*` + `core.text.*` → всего 1111,
      упало 0 (прогон оркестратора; фазз-сиды 0..4 со ссылками, `TesseraEditTextLinkTest` 33, `LinkScanTest` 9);
      actual `LinkPopup` (existing light, error dark) и compare панели просмотрены; **golden записаны оркестратором**:
      `link_popup_{new,error,existing}_{light,dark}` (6 новых), `format_bar_native_{empty_light,active_light,active_dark}`.
      Уточнение спеки §4.1 (замена слова IME внутри ссылки сохраняет ссылку) — в правках feature-3.

### Chunk 5 — feature: карточка

Зона: как Chunk 4.

- [ ] `ObjectSpan` для `LinkCard`: отрисовка по спеке §4.5, высота 80dp всегда, состояния.
- [ ] `LinkCardSource` + `NoteLinkCardSource(+Factory)` (репозиторий + Coil, кэш в памяти, отмена), подключение как у
      картинок; перерисовка по приходу — механизм пришедшей картинки.
- [ ] Тап → открыть; долгое нажатие → выделить абзац карточки; Backspace/выделение — общие правила объекта;
      `plainOf` → url; `contentDescription`.
- [ ] Правило вставки (спека §4.6) в путях системного «Вставить».
- [ ] Тесты: круг с карточкой, вставка (пустой Body → карточка, иначе текст, наш фрагмент — как был), высота неизменна
      при приходе данных (Robolectric — измеренная высота строки), фейк репозитория; Roborazzi карточки (3 состояния).

**Готово, когда:** компилируется; тесты `app.tessera.ui.editor.*` с числами; verify; изменённые golden — в отчёте.

- [x] **Принято оркестратором 2026-11-20** (review-гейт Chunk 5 идёт): правки ревью Chunk 3 (8) и Chunk 4 (7) +
      карточка — `ui.editor.*` + `core.text.*` → всего 1163, упало 0 (прогон оркестратора, `--rerun`); verify 7 классов —
      33 зелёных, 6 новых без golden; actual карточки просмотрены (loaded light, loading dark) — по §4.5; golden
      `note_body_link_card_{loading,loaded,no_picture}_{light,dark}` записаны оркестратором. Добавлено: Coil карточек
      через `@LinkPreviewHttp` (безопасность `og:image`) — msg-feature-5.

### Chunk 6 — qa (устройство `emulator-5554`, `ANDROID_SERIAL=emulator-5554`)

- [ ] On-device тесты (`app/src/androidTest`) по инвариантам спеки §9 «On-device»: тап открывает (через
      `Instrumentation.ActivityMonitor` на `ACTION_VIEW`, без новых зависимостей), каретка не ставится; вставка URL в пустую
      строку → карточка, в текст → текст; высота карточки неизменна при приходе данных (PixelCopy/скрин); офлайн-карточка;
      выбор эмодзи/иконки сохраняется.
- [ ] Скрины состояний 01–07 из §1 плана: light/dark, все палитры, `font_scale 1.3`; офлайн ↔ онлайн; убийство процесса
      посреди сохранения со ссылкой. Отчёт `docs/superpowers/qa/links-and-icon-picker-design-diff.md` (без макета —
      таблица «состояние · ожидание по спеке · факт · серьёзность · зона · статус»).
- [ ] Вернуть устройство: `wm size/density reset`, `font_scale 1.0`, тема.

- [x] **Этап 1 (часть Б) — 2026-11-20:** `TagPickerPopupTest` 1/0, `TagFolderAppearanceTest` 5/0, `IconPickerTest` 7/0;
      76 скринов (light/dark, 4 палитры, ×1.3); находка «поле не видно в Neutral dark» → решение пользователя «тонкая
      обводка», сделано; Back в drawer закрывает приложение — старый баг вне фичи (кандидат).
- [x] **Этап 2 (часть А) — 2026-11-20:** последние прогоны классов — 18/0 (`LinkTapTest` 3, `LinkGboardTest` 3,
      `LinkPasteTest` 1, `LinkCardDeviceTest` 4, `LinkListTest` 1, `LinkA11yTest` 1, `LinkPopupAppTest` 5), скрины
      `LinkShotsTest` 10/10; реальные сайты, офлайн, смена темы, шрифт до 200 %. Найдено: меню выделения поверх модалки
      «Ссылка» (Cut вырезал слово) → исправлено (msg-feature-8); 403 Wikimedia на UA okhttp → один UA клиента (msg-data-4).
- [x] **Финальное ревью (новая сессия) — 2026-11-20:** 2 блокера (декод миниатюры без ограничения; «`» в адресе —
      квадратичный разбор), 4 заметно (числовые IPv4 и соединение на редиректе; `downCardPs`; `hasGlyph` на каждый вход;
      кадр панели) — все исправлены (msg-feature-7, msg-data-3, msg-ui-4), golden панели перезаписаны оркестратором.

## 6. Строки

Новые ключи — спека §8: `editor_link`, `link_url_hint`, `link_remove`, `link_invalid`, `link_open_failed`,
`link_card_description`, `link_cancel`, `link_save` (Chunk 4); `appearance_tab_icons`, `emoji_category_{smileys,
people,nature,food,activities,travel,objects,symbols}`, `icon_<key>` новых иконок (Chunk 2). Удаляется
`appearance_emoji`? — нет, остаётся подписью вкладки «Эмодзи».

## 7. QA и финал

- [x] **Финал оркестратора — 2026-11-21:** unit `--rerun` → всего 1851, упало 0 (флак `RenderNodeNatives` был в двух
      прогонах из пяти, перепрогон чистый); verify всего Roborazzi → 1851, упало 6 — только `SettingsScreenshotTest`
      (версия 0.4.1 в golden против 0.7.0; на master `ee8221b` тот же класс 6/8 красных — старый долг, не перезаписан);
      on-device фичи — 31 тест (`Link*` 23 + `IconPickerTest` 7 после правки замера рамки + `TagPickerPopupTest`/
      `TagFolderAppearanceTest`), `LinkShotsTest` реальные превью 1/0; руками через adb — выделение → «Ссылка» без меню
      выделения поверх модалки → `github.com` → ссылка, фокус вернулся; тап в просмотре → `ACTION_VIEW https://github.com`;
      превью списка без разметки. Второе финальное ревью — блокеров нет, 2 «заметно» исправлены (feature-9, ui-5).

Chunk 6 — выше. Финал — шаг 8 `feature-team`: полный прогон unit + verify всего Roborazzi, on-device руками
оркестратора, новая сессия `review` по всему диффу, advisor, отчёт.

## 8. Открытые вопросы и кандидаты на уборку

- Mac-клиент: ссылки и карточки (`tessera-mac`, `MarkdownInlineDoc.swift`) — отдельная задача (решение пользователя).
- `.claude/rules/tessera.md`: раздел «Редактор (Aztec)» и `MarkdownHtmlConverterTest` устарели (редактор нативный,
  тесты диалекта — `core/text/notedoc/*Test`).
- `ShareSheet`: самодельные поля в `TagsEditor`/`NotePickerPane` вместо `TesseraInputField`.
- Чек-лист релиза: старые Android-сборки в запасной форме экранируют `[` (спека §3.5) — обновить все устройства.
