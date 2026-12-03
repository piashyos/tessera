# Classic Material You — полировка (итерация 2) — план

**Цель:** убрать «топорность» classic: плитки без обводки на тонированном фоне, поиск-пилюля как в Keep, настройки плитками.
**Спека:** `docs/superpowers/specs/2026-12-03-classic-material-polish-design.md` (основа — спека 2026-12-01).
**Ветка:** `feature/classic-material-polish` от `master` `8465906`, worktree `~/.config/superpowers/worktrees/notes/classic-material`.

## 1. Источники

- Скриншот пользователя (Gradient Weather) и кадры Play: `.claude/local/classic-polish-ref/user-ref-gradient-weather.jpg`, `gw-montage.png`.
- Google Keep и Tomato (Play): `keep-tomato.png`. Текущее состояние classic: `current.png`.
- Токены M3 (androidx-main `ListTokens`): `ContainerShape` = `CornerLarge` 16dp, `ItemContainerExpressiveShape` = `CornerExtraSmall` 4dp,
  `SegmentedGap` = 2dp, `ItemSegmentedContainerColor` = `surface`.

## 2. Спека против референса

| Расхождение | Как делаем |
| --- | --- |
| У Gradient Weather крупные скругления блоков (~28dp), у сегментов — штатные 16/4 | Штатные токены 16/4 (стабильнее, совпадает со скрином пользователя по плиткам списка) |
| Keep: аватар справа в пилюле | Нет: аккаунт живёт в настройках, новых функций не добавляем |
| Keep: заметки разного цвета по выбору пользователя | Цвет — только от тега (`cardTint`), как сейчас |

Решения пользователя 2026-12-03 — дословно в спеке §1.

## 3. Решения

- P-D1 Поверхности classic — спека §2 (фон `surfaceContainer`, плитка `surfaceBright`, «это та» — `secondaryContainer`).
- P-D2 Пилюля только на корне «Все заметки»; в разделах и папках — `TopAppBar` с названием на `surfaceContainer`.
- P-D3 Тап по пилюле ведёт на существующий экран поиска (без раскрытия в месте).
- P-D4 Плитки настроек — `SegmentedListItem`; способ дать углы 16/4 — на выбор роли (спека §6), без нового общего компонента.
- Схема БД, Firestore, строки — без изменений.

## 4. Реестр компонентов

| Элемент | Ресёрч | Решение | Роль |
| --- | --- | --- | --- |
| Карточка заметки | `TesseraNoteCard` → `ClassicNoteCard` (`OutlinedCard`) | Меняем classic-ветку на `Card` (`surfaceBright`, `shapes.large`) | ui |
| Верхняя панель раздела на тонированном фоне | `TesseraTopBar` → `ClassicTopBar` (штатные цвета) | Необязательный параметр цвета контейнера, дефолт — прежний | ui |
| Пилюля поиска на списке | В `core/ui` нет; штатный `AppBarWithSearch` + `SearchBarDefaults.InputField` | Прямо в classic-ветке `NotesListScreen` (без нового общего компонента) | feature |
| Поле поиска на экране поиска | `SearchScreen` classic (через `TesseraInputField`) | Classic-ветка — `SearchBarDefaults.InputField` в пилюле `surfaceBright` | feature |
| Плитки настроек | `SettingsGroup` / `SettingsRow` / `SettingsDivider` (classic-ветки `ListItem`) | Classic-ветки → `SegmentedListItem`, зазор 2dp, без разделителей | feature |

## 5. Срезы

### Chunk P1 — ui: карточка и цвет панели

- [x] `ClassicNoteCard`: `OutlinedCard` → `Card` (`CardDefaults.cardColors(containerColor = …)`, `cardElevation` 0), форма и клип —
      `MaterialTheme.shapes.large`; цвет: `selected` → `secondaryContainer`, `highlighted` → `secondaryContainer`, `tint` → `tint`,
      иначе `surfaceBright`. Значок выбора — как сейчас.
- [x] `TesseraTopBar`: необязательный параметр цвета контейнера для classic (дефолт — прежние штатные цвета; вне classic не влияет).
- [x] Roborazzi `ClassicShowcaseScreenshotTest` (карточки) и `ClassicNoteCardTest` — обновить/дополнить; витрина: карточка на фоне
      `surfaceContainer` (обычная, с тегом-оттенком, выбранная, открытая).
- [x] Витрина — light **и dark**: карточка на `surfaceContainer` — обычная, с тегом-оттенком, с чипами тегов, выбранная, открытая.
- Принято оркестратором 2026-12-03: `core.ui.*` 194/0; verify `core.ui.*` 194/6 — только `ClassicShowcaseScreenshotTest`
  (`cards_*`, `cardsNarrow_*` изменены, `tiles_*` новые), вне classic ни одного; гейт тёмных кадров пройден; golden (6) записаны
  оркестратором с фильтром класса. Пиксельный unit-тест цвета карточки невозможен под Robolectric NATIVE — покрыт кадрами `tiles_*`.
- Готово, когда: compile; `core.ui.*` unit с числами; verify `core.ui.*` — меняются только classic-кадры карточек (список в отчёте);
  вне classic ни одного изменения.
- **Гейт:** P2 не раздаётся, пока оркестратор не посмотрел тёмные кадры P1 (чип на плитке, оттенок против обычной, открытая против
  выбранной). Не годится пара `surfaceContainer`/`surfaceBright` в dark — правка спеки до P2.

### Chunk P2a — feature: фон и настройки плитками

- [x] Фон `surfaceContainer` у classic-экранов: список заметок, поиск, настройки, «Оформление», лицензии; панель списка на планшете.
      Верхние панели этих экранов — `surfaceContainer` (и в прокрутке). Разделы/папки списка — `TesseraTopBar` с новым цветом.
- [x] Настройки classic: `SettingsGroup`/`SettingsRow` → `SegmentedListItem` (спека §6), строки без нажатия — неинтерактивный `ListItem`
      в той же форме; аккаунт — одна плитка; «Оформление» и «Лицензии» — плитками; разделители в classic не рисуются.
- [x] Тесты: строка-переключатель в плитке переключает по тапу на всю плитку; неинтерактивная плитка не кликабельна (нет действия).
- Принято оркестратором 2026-12-03: способ углов — клип группы `shapes.large` поверх `segmentedShapes(1, 3)` (лицензии — `segment = index to size`);
  16/4/2dp на кадрах alpha18 подтверждены. Verify `ui.*` 1186/32: все 32 — скриншоты, 26 classic (список, плитки, выбор, пустой, снекбар,
  поиск, настройки, «Оформление», лицензии, list-detail) + 6 базовых `SettingsScreenshotTest`; вне classic ни одного. Golden записаны для
  `ClassicSettingsScreenshotTest` и `ClassicLicensesScreenshotTest` (8); список/поиск/list-detail — после P2b. На проверку review в P3:
  внутри плитки-переключателя остаётся `Switch` со своим `onCheckedChange` — две цели переключения для TalkBack.
- Готово, когда: compile; `ui.settings.*` + `ui.notes.*` unit с числами; verify `ui.*` — изменения только classic-кадров.

### Chunk P2b — feature: пилюля и поиск

- [x] `NotesListScreen` classic, корень «Все заметки»: `AppBarWithSearch` (спека §4) + `enterAlwaysSearchBarScrollBehavior`; меню →
      дровер; вид и теги — действия справа; тап → `onExpandSearch`.
- [x] `SearchScreen` classic: пилюля-поле (спека §5), результаты на тонированном фоне; `ClassicSearchInsetsTest` остаётся осмысленным
      (проверка на падение после замены поля).
- [x] Тесты (classic, Compose): тап по пилюле вызывает `onExpandSearch`, поле на списке не в фокусе и клавиатура не запрошена; после
      возврата пилюля свёрнута; семантика пилюли — кнопка/действие поиска с подписью `search_hint`, не редактируемое поле;
      меню в пилюле открывает дровер; в разделе (не корень) — заголовок раздела, пилюли нет.
- [x] Регрессии (тесты, где есть, иначе новый): R3-1 — после прокрутки контекстная панель выбора не свёрнута; **новый** — прокрутить
      до скрытия пилюли, долгий тап по карточке → контекстная панель видна; порядок nestedScroll у FAB; прокрутка переживает
      переключение classic и смерть процесса (R5-3, F2).
- Принято оркестратором 2026-12-03. Отступление (принято): пилюля списка — своя разметка (меню · подсказка `Role.Button` · вид/теги)
  внутри штатного `AppBarWithSearch`, не `SearchBarDefaults.InputField`: штатное поле в alpha18 берёт фокус, а с `canFocus = false`
  раскрывается только первый раз. Правка полей: `contentPadding` 8/4dp + внутренние 8/4dp компонента = пилюля вровень с карточками и
  пилюлей поиска (замер 48/1184 px, верх 24 px на обоих экранах). Проверки оркестратора: androidTest-compile зелёный; verify `ui.*`
  1190/24 — все скриншоты: 18 classic (список, поиск, list-detail) + 6 базовых; после правки полей verify `ui.notes.*` + list-detail
  145/18 — только те же classic. Golden записаны: `ClassicNotesListScreenshotTest` (10), `ClassicSearchScreenshotTest` (4),
  `ClassicListDetailScreenshotTest` (4).
- Готово, когда: compile + androidTest-compile; `app.tessera.ui.*` unit с числами; verify `ui.*` — изменения только classic-кадров;
  тесты из спеки §8a переписаны на новый инвариант, не ослаблены.

### Chunk P3 — review (после P1+P2), qa (после приёмки)

- [x] review: гейты 1–4 по диффу ветки; особо — вне classic ни пикселя; доступность пилюли (роль, описание, фокус TalkBack).
      review-7 (2026-12-03): блокеров нет; вне classic без изменений. Приняты и исправлены: R7-1 плитка-переключатель — одна цель
      (`Switch` в classic без `onCheckedChange`/подписи, роль плитки `Role.Switch`); R7-3 сброс смещения пилюли при возврате на корень;
      R7-4, R7-5 — тесты. Отклонены: R7-2 (тесты плиток есть — неотслеживаемый `ClassicSettingsTilesTest`, `classic = true`),
      R7-6 (`NotesListHostTest` R5-3/F2 зелёный). Приёмка правок: verify `ui.settings.*`, `ui.notes.*`, `ui.navigation.*`,
      `AccessibilityAuditTest`, `ClassicNoteCardTest` — 245/6, красные только базовые `SettingsScreenshotTest`.
- [x] qa этап 6 (2026-12-03, сдан, правки приняты): instrumented §8a переписаны, новый `ClassicPolishAppTest` 5/5; classic-классы 32/2
      (F1 серая пилюля в прокрутке, F2 пилюля на планшете шире карточек — продукт); вне classic 12/0; TalkBack: пилюля — кнопка, плитка
      classic — одна остановка «Switch». В правку (feature, msg-feature-23): F1–F5, F7, F8, подложка статус-бара при скрытой пилюле, F6
      («Not selected» вне выбора) и наезд значка выбора на дату. F9 — без правки кода, уточнена спека §6 (заголовок вровень с иконкой).
      Приёмка правок (feature 1396/0; verify classic + 6 базовых): F4 — «О приложении»/«Синхронизация» вровень с соседями (кадр);
      значок выбора сначала увеличивал высоту карточки (регрессия, возвращено) — итог: значок 20dp в строке даты, высота карточки при
      выборе неизменна (тест, кадр 79dp у выбранной и обычной). Golden записаны: витрина, список, поиск, настройки, list-detail (50).
      Не проверено на устройстве после правок: подложка статус-бара, поля пилюли на планшете, F8 (повторного прогона qa не было).
- [ ] qa на `emulator-5580` (запустить: `~/Library/Android/sdk/emulator/emulator -avd Pixel_9_Pro -port 5580 -no-window &`): список
      (корень + папка), поиск с клавиатурой, настройки, «Оформление», лицензии; light/dark × 2 стиля схемы; ×1.3; планшет; on-device
      `ClassicMaterialAppTest`, `ClassicTabletAppTest` (пилюля могла сломать поиск кнопки поиска/заголовка в тестах — чинит qa в тестах).

### Итог 2026-12-03

- Полный `verifyRoborazziDebug --rerun` (вся unit-база + скриншоты, эмулятор выключен): 2054, упало 6 — только базовые
  `SettingsScreenshotTest` (долг до ветки); `compileDebugAndroidTestKotlin` зелёный.
- По команде пользователя влито в master и собран release; финальное ревью новой сессией и повторный прогон qa после правок этапа 6
  не делались (пользователь попросил влить сразу) — проверка на его телефоне.

## 6. Строки

Новых нет (`search_hint` переиспользуется).

## 7. QA и финал

Финал: полный unit `--rerun` (на тихой машине), verify целиком (вне classic без изменений; база — 6 `SettingsScreenshotTest`),
on-device классы фичи, главный сценарий руками, ревью новой сессией по диффу ветки, advisor, отчёт. Golden — оркестратор с фильтром.

## 8. Открытые вопросы и кандидаты на уборку

- Нет открытых вопросов.
- Уборка — как в плане 2026-12-01 §8.
