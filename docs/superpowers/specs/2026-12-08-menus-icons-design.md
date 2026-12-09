# Меню группами и иконки Fluent Filled — дизайн

Дата: 2026-12-08. Ветка `feature/menus-icons`, worktree `~/.config/superpowers/worktrees/notes/menus-icons`.

## Запрос пользователя (дословно)

> эти первы два попапа и вообще все места где они ещё применяются нужно сделать как на 3м скрине
> и иконки внутри приложения хочу пример такими как на 4м скрине

Ответы на уточнения (2026-12-08):

- ветка: «Коммит обложки, потом новая ветка (Recommended)»;
- набор иконок: «похожие на то что в скрине но не от эпла сделай ресерч»;
- охват: «По всему приложению»;
- после ресёрча: «Fluent Filled (Recommended)».

## Источники

| # | Файл (`.claude/local/menus-icons-ref/user/`) | Что |
| --- | --- | --- |
| 1 | `01-editor-menu-now.jpg` | меню «⋯» редактора сейчас: один список, пункты разделены линиями |
| 2 | `02-folder-menu-now.jpg` | меню папки в боковой панели сейчас: три пункта без иконок |
| 3 | `03-target-grouped-menu.jpg` | образец: пункты собраны в отдельные скруглённые карточки-группы с зазором между ними, удаление — отдельной группой красным |
| 4 | `04-target-finder-icons.jpg` | образец стиля иконок: залитые мягкие силуэты (боковая панель Finder) |

Ресёрч наборов: `.claude/local/menus-icons-ref/icon-research/REPORT.md`, соответствия — `tables.md` там же
(нужные столбцы перенесены в приложение A). Макетов в `design/mockups` под эту фичу нет: видимое берётся
из скринов 3 и 4 и из этой спеки.

## Часть A. Меню группами

### Где

Все `DropdownMenu` приложения, в обоих скинах (Tessera и classic):

| Место | Файл | Группы |
| --- | --- | --- |
| «⋯» редактора | `ui/editor/NoteEditorScreen.kt` (`DropdownMenu` у `UiTestTags.EditorOverflow`) | 1) обложка: добавить/сменить, убрать; 2) доступ: сделать общей, управлять доступом, сделать личной, покинуть; 3) удаление: удалить, удалить у всех |
| меню папки | `ui/notes/components/DrawerFolderList.kt` (`FolderActionsMenu`) | 1) изменить, создать подпапку; 2) удалить |
| роль участника | `core/ui/tessera/MembersSheet.kt` (меню у `RoleBadge` в строке участника) | 1) роли; 2) удалить участника |
| роль приглашения | `core/ui/tessera/MembersSheet.kt` (`InviteSection`) | 1) роли |

Состав пунктов, их условия показа, порядок, тексты, тест-теги и действия не меняются. Меняется только вид и
разбиение на группы.

Панели на `TesseraPopup` (`core/ui/components/TesseraPopup.kt`) в объём не входят: `MarkdownFormatMenu` («Стиль»
абзаца), панель параметров поиска в `SearchScreen`, `TagPickerPopup`, `LinkPopup`, `AppearancePopup`,
`FolderPickerPopup`. Это модальные карточки с заголовком, размытием фона (Haze) и отступом от низа, а не меню
действий у кнопки. Поэтому новый компонент не расширяет `TesseraPopup`: у них разный контейнер и разная привязка.

### Требования

- **M1. Общий компонент.** Новый `TesseraMenu` в `core/ui/tessera/TesseraMenu.kt`. Строится на M3 expressive:
  `DropdownMenuPopup` + `DropdownMenuGroup` + `DropdownMenuItem` с формой пункта (есть в material3
  1.5.0-alpha18, проверено по `MenuKt`). Вход — список групп, группа — список пунктов. Пункт: текст, иконка
  (необязательная), действие, признак «опасный», тест-тег (необязательный). Пустые группы не рисуются.
  Экраны собирают списки сами, по своим условиям.
- **M2. Вид группы** (по скрину 3; замер: внешние углы ≈16dp, углы у зазора ≈8dp, зазор ≈2dp — это значения
  M3 expressive по умолчанию):
  - каждая группа — отдельная карточка `DropdownMenuGroup(shapes = MenuDefaults.groupShape(index, count))`:
    у первой большие верхние углы, у последней — нижние, у стыков малые;
  - зазор между карточками — `MenuDefaults.GroupSpacing`;
  - фон карточки — `colorScheme.surfaceContainerHigh` в обоих скинах (решение О12); тень и тональный подъём — по
    умолчанию `DropdownMenuGroup`;
  - разделителей `HorizontalDivider` внутри меню нет: группу отделяет зазор;
  - форма пункта — `MenuDefaults.itemShape(index, count).shape` (индекс и число — внутри группы); по ней обрезан
    отклик нажатия.
- **M3. Пункт.** `DropdownMenuItem` в перегрузке с `shape` (expressive): высота, отступы и размер иконки — его
  значения по умолчанию (на сенсорном экране 48dp, иконка 20dp; решение О10). Иконка слева, если задана. Пункт без иконки — только текст,
  как сейчас у ролей.
- **M4. Опасный пункт** (удалить, удалить у всех, удалить участника, удалить папку) — текст и иконка
  `colorScheme.error` в обоих скинах. Меню папки уже такое; в classic меняются пункты удаления в редакторе
  и «удалить участника» (решение О3).
- **M5. Нажатие.** Компонент сначала закрывает меню (`onDismissRequest`), потом зовёт действие пункта.
  У удаления в редакторе дальше идут `haptics.tick()`, `handOverEdit()`, `onDelete()` в прежнем порядке.
  В `InviteSection` сейчас обратный порядок (`role = option; roleMenu = false`) — разницы для пользователя нет.
- **M6. Движение.** Появление и закрытие — встроенная анимация `DropdownMenuPopup` (масштаб и проявление
  от точки привязки). Компонент список не запоминает: что нужно зафиксировать на время закрытия, фиксирует экран,
  как сейчас `menuHadCover` в редакторе (на этом стоит тест
  `NoteEditorCoverLayerTest.the_menu_keeps_its_items_while_it_closes_after_removing_the_cover`).
- **M7. Привязка.** Меню привязано к той же кнопке, что и сейчас, и открывается там же.
- **M8. Доступность.** Каждый пункт — один фокус TalkBack с текстом; опасность не передаётся только цветом:
  текст пункта уже говорит «Удалить».

## Часть B. Иконки Fluent Filled

### Требования

- **I1. Набор.** Fluent UI System Icons, стиль Filled (Microsoft, MIT), исходник — npm `@fluentui/svg-icons@1.1.347`,
  файлы `<имя>_24_filled.svg` (где 24 нет — `_20_filled`). Глифы, которых нет во Fluent, — из MingCute
  в стиле fill (Apache-2.0): `bird`, `flower`, `list-minus`. Источник MingCute — официальный npm-пакет
  (`mingcute_icon` или `@mingcute/svg`, какой отдаёт эти файлы); пакет и версию исполнитель пишет в отчёт.
  Соответствия — приложение A.
- **I2. Без новой зависимости.** SVG разово конвертируются в Kotlin `ImageVector`, код коммитится.
  AAR Fluent (30 МБ drawable) и Gradle-плагины не берём. Сами SVG и скрипт конвертации в репозиторий не идут:
  они лежат в `.claude/local/menus-icons-ref/tools/` (скрипт) и `.claude/local/menus-icons-ref/svg/` (исходники).
- **I3. Где живут.** Объект `TesseraIcons`, пакет `app.tessera.core.ui.tessera.icons`, по свойству на глиф.
  - Имя свойства — PascalCase от ключа каталога, если глиф есть в каталоге `EntityIcon` (`TesseraIcons.Users`,
    `TesseraIcons.Pencil`), иначе от концепта из таблицы UI (`TesseraIcons.Close`, `TesseraIcons.Trash`).
    Один глиф — одно свойство.
  - Вектор строится один раз и кэшируется.
  - `defaultWidth` и `defaultHeight` — 24.dp у всех глифов, и у глифов `_20_filled` тоже.
  - `viewBox` переносится в `viewportWidth/Height`. Путь — из `d` SVG через `addPathNodes` (или эквивалент).
  - `fill-rule="evenodd"` переносится в `PathFillType.EvenOdd`.
  - Пути с `fill="none"` (служебная рамка MingCute `M24 0v24H0V0z…` и подобные) отбрасываются.
- **I4. Цвет.** Зашитый в SVG `fill="#212121"` в код не попадает: заливка пути — `SolidColor(Color.Black)`, её
  перекрывает `tint` у `Icon`. Hex в сгенерированном коде нет. Комментариев в сгенерированном коде нет.
- **I5. Зеркалирование.** `autoMirror = true` ровно у глифов, которые сейчас берутся из `Icons.AutoMirrored.*`,
  и у шевронов влево/вправо и стрелки «назад».
- **I6. Охват.** Все иконки переходят на `TesseraIcons`: и Lucide (`com.composables.icons.lucide`), и Material
  (`androidx.compose.material.icons`).
  - Сейчас в `app/src/main` 123 глифа Lucide и 67 Material в 25 файлах.
  - Тесты тоже переходят. Восемь файлов импортируют иконки: `ClassicSettingsTilesTest`, `SettingsTilesTest`,
    `TesseraSwipeableNoteCardScreenshotTest`, `ClassicShowcaseScreenshotTest`, `TesseraBottomSheetTest`,
    `TesseraBottomActionBarTest`, `TesseraTopBarTest` (`src/test`) и `TesseraSwipeableNoteCardTest` (`src/androidTest`).
    Иконки только из тестов берут ближайший глиф набора: `Lucide.Pin` → pin, `Outlined.Add` → plus,
    `Outlined.Delete` → trash, `Outlined.Menu` → menu, `Rounded.Info` → info.
  - Гейт: после фичи ни в `app/src/main`, ни в `app/src/test`, ни в `app/src/androidTest` нет ни одного импорта
    из этих двух пакетов.
- **I7. Каталог `EntityIcon`.** Меняется только `ImageVector` за ключом. Ключи и хранимая строка `lucide:<ключ>`
  остаются: миграции данных нет, старые папки и теги показывают новые глифы.
- **I8. Скины.** В обоих скинах одни и те же глифы. Где скины сейчас различаются выбором иконки (например,
  `MoreVert` в classic и `MoreHoriz` в Tessera), различие сохраняется: `more_vertical` и `more_horizontal`.
- **I9. Размеры и оттенки.** Размеры (`Modifier.size`) и `tint` в местах вызова не меняются. Цвет иконок
  по-прежнему из `MaterialTheme.colorScheme`.
- **I10. Иконка ссылки в редакторе.** `res/drawable/ic_link.xml` (плитка ссылки в Aztec) рисуется обводкой.
  Путь заменяется на Fluent `link_24_filled`, атрибуты `stroke*` — на `fillColor`. Имя файла и место
  использования те же. Комментарий в файле про Lucide станет ложным: его не трогать, указать в отчёте.
- **I11. Лицензии.** Тексты в `app/src/main/assets/licenses/`: `FluentSystemIcons-MIT.txt` и
  `MingCute-Apache-2.0.txt`, по образцу `PlayfairDisplay-OFL.txt`. Экран «Лицензии» не меняется: он строится
  плагином oss-licenses по зависимостям.
- **I12. Зависимости.** После перехода не нужны три объявленные зависимости: `libs.icons.lucide`,
  `libs.material.icons.core`, `libs.material.icons.extended` (`app/build.gradle.kts`, блок `dependencies`).
  Удаление из `app/build.gradle.kts` и `libs.versions.toml` — только по апруву пользователя, отдельным шагом
  в конце, с полной компиляцией всех source set.

## Вне объёма

- Иконка приложения (`ic_launcher_*`), уведомления.
- Нижние шторки.
- Новые пункты меню, смена текстов, смена порядка.
- Цветные (не монохромные) иконки, как акцентный цвет в боковой панели Finder: оттенки остаются прежними.

## Проверка

- **Robolectric.**
  - `TesseraMenu`: пустая группа не рисуется; число карточек равно числу непустых групп; нажатие закрывает меню
    раньше действия; опасный пункт красится `colorScheme.error` в обоих скинах; тест-тег пункта доходит до узла.
  - `TesseraIcons`: каждый глиф строится без исключения, у каждого ненулевой viewport, `defaultWidth` 24dp и хотя
    бы один путь. Перебор — Java-рефлексией по геттерам объекта в тесте; отдельного списка глифов в проде нет.
  - `EntityIcon`: каждый ключ каталога даёт вектор из `TesseraIcons`.
  - Существующие тесты меню (`UiTestTags.EditorOverflow`, `UiTestTags.EditorDelete`, меню папки, `MembersSheet`)
    остаются зелёными без ослабления.
- **Roborazzi.**
  - новый `TesseraMenuScreenshotTest`: меню из трёх групп с опасным пунктом, light и dark, оба скина;
  - лист всех глифов `TesseraIcons` сеткой (тем же перебором), light и dark: визуальная сверка набора;
  - почти все существующие golden покраснеют из-за иконок. Пишет их только оркестратор, по классу, после просмотра
    `*_compare.png`.
- **На устройстве (qa).** Все четыре меню в обоих скинах, light и dark, рядом со скрином 3. Проход по экранам
  (список, боковая панель, редактор с панелью формата, настройки, шторки участников и обложки) в light и dark:
  нет пустых мест вместо иконок, нет «чёрных квадратов» (признак потерянного `evenodd` или служебной рамки),
  стрелки смотрят верно.
- **Смотреть на устройстве.** Фон карточек `surfaceContainerHigh` (О12) против боковой панели, шторки участников
  и редактора с обложкой в обоих скинах и темах; зазор 2dp между карточками различим.

## Решения оркестратора

| # | Дата | Решение | Почему |
| --- | --- | --- | --- |
| О1 | 2026-12-08 | Формы групп и пунктов, зазор — значения M3 expressive по умолчанию (`MenuDefaults.groupShape`, `itemShape`, `GroupSpacing`) | замер скрина 3 по пикселям: внешние углы ≈16dp, у стыков ≈8dp, зазор ≈2dp — совпадает с M3; в Tessera `shapes.small` = 8dp, `large` = 16dp. Первый вариант спеки (одинаковые углы и 4dp) снят после ревью |
| О2 | 2026-12-08 | Компонент принимает данные (список групп пунктов), а не слот-DSL | экраны и так строят пункты по условиям; индекс и число пунктов для формы считаются в одном месте |
| О3 | 2026-12-08 | Опасные пункты красные и в classic | один компонент на оба скина, как на скрине 3; пользователь просил «все места» |
| О4 | 2026-12-08 | Меню ролей без иконок, как сейчас | иконок ролей не было, придумывать новые — сверх запроса |
| О5 | 2026-12-08 | Меню папки получает иконки: изменить — `edit`, создать подпапку — `folder_add`, удалить — `delete` | на скрине 3 у каждого пункта иконка; остальные меню с иконками |
| О6 | 2026-12-08 | Пробелы Fluent: `bird`, `flower-2`, `list-minus` — из MingCute; `baby` — Fluent `teddy` | у MingCute точные силуэты; у Fluent для `baby` есть близкий глиф |
| О7 | 2026-12-08 | Сопоставление один к одному: где сейчас один глиф на два пункта («сделать общей» и «управлять доступом» — `Group`), остаётся один глиф (`people`) | без новых решений по смыслу иконок |
| О8 | 2026-12-08 | Скрипт конвертации и SVG не коммитятся, лежат в `.claude/local/menus-icons-ref/` | правило «никаких инструментов на будущее»; при надобности берутся оттуда |
| О9 | 2026-12-08 | Оттенки иконок не меняются | на скрине 4 важен стиль силуэтов; цвета задаёт тема Tessera |
| О10 | 2026-12-08 | Пункт меню — размеры expressive по умолчанию: иконка 20dp (было 24dp), высота на сенсорном экране 48dp (44dp M3 даёт только при мыши или стилусе) | так рисует `DropdownMenuItem` с `shape`; замер роли `ui` в Robolectric — шаг 48dp |
| О10а | 2026-12-09 | Уточнение О10 по устройству: шаг пунктов 48dp, узел пункта 44dp и с иконкой, и без; 4dp между пунктами вне узла. Иконка ограничена `MenuDefaults.LeadingIconSize` (20dp), а зазор между группами — явный `Spacer(MenuDefaults.GroupSpacing)`: `DropdownMenuPopup` в alpha18 не ставит ни то, ни другое. Значения M3 по умолчанию, не трогаем | report-qa-2: до фикса иконка 24dp растягивала узел до 48dp вплотную; сенсорную зону (`touchBoundsInRoot`) не мерили |
| О12 | 2026-12-08 | Фон карточек — `surfaceContainerHigh`, а не `surfaceContainerLow` по умолчанию | на кадрах `TesseraMenuScreenshotTest` карточки `surfaceContainerLow` сливались с фоном и в dark Tessera, и в light classic; на образце карточки светлее фона. Цвет внутри компонента, без параметра |
| О11 | 2026-12-08 | Тесты переводятся на `TesseraIcons` вместе с продом | иначе удаление зависимостей (I12) сломает компиляцию тестов |

## Приложение A. Соответствия

Имена — файлы `@fluentui/svg-icons` без `.svg`, если не сказано иное. «MingCute» — глиф MingCute в стиле fill
с этим именем (`<имя>_fill.svg` или `core-filled/<имя>`, по пакету). Все 165 имён Fluent сверены с набором при ревью.

### Каталог `EntityIcon` (ключ `lucide:` → глиф)

| ключ | глиф | ключ | глиф |
| --- | --- | --- | --- |
| `folder` | `folder_24_filled` | `house` | `home_24_filled` |
| `briefcase` | `briefcase_24_filled` | `book-open` | `book_open_24_filled` |
| `lightbulb` | `lightbulb_24_filled` | `star` | `star_24_filled` |
| `heart` | `heart_24_filled` | `shopping-cart` | `cart_24_filled` |
| `plane` | `airplane_24_filled` | `car` | `vehicle_car_24_filled` |
| `dumbbell` | `dumbbell_24_filled` | `utensils` | `food_24_filled` |
| `coffee` | `drink_coffee_24_filled` | `music` | `music_note_1_24_filled` |
| `camera` | `camera_24_filled` | `gamepad-2` | `games_24_filled` |
| `graduation-cap` | `hat_graduation_24_filled` | `code` | `code_24_filled` |
| `palette` | `color_24_filled` | `wallet` | `wallet_24_filled` |
| `calendar` | `calendar_24_filled` | `clock` | `clock_24_filled` |
| `flag` | `flag_24_filled` | `bookmark` | `bookmark_24_filled` |
| `tag` | `tag_24_filled` | `users` | `people_24_filled` |
| `baby` | `teddy_24_filled` | `paw-print` | `animal_paw_print_24_filled` |
| `leaf` | `leaf_one_24_filled` | `gift` | `gift_24_filled` |
| `inbox` | `mail_inbox_24_filled` | `archive` | `archive_24_filled` |
| `file-text` | `document_text_24_filled` | `notebook` | `notebook_24_filled` |
| `pencil` | `edit_24_filled` | `clipboard-list` | `clipboard_text_ltr_24_filled` |
| `list-checks` | `task_list_ltr_24_filled` | `target` | `target_24_filled` |
| `trophy` | `trophy_24_filled` | `rocket` | `rocket_24_filled` |
| `zap` | `flash_24_filled` | `flame` | `fire_24_filled` |
| `sun` | `weather_sunny_24_filled` | `moon` | `weather_moon_24_filled` |
| `cloud` | `cloud_24_filled` | `umbrella` | `umbrella_24_filled` |
| `snowflake` | `weather_snowflake_24_filled` | `mountain` | `mountain_trail_24_filled` |
| `tree-pine` | `tree_evergreen_20_filled` | `flower-2` | MingCute `flower` |
| `apple` | `food_apple_24_filled` | `pizza` | `food_pizza_24_filled` |
| `cake` | `food_cake_24_filled` | `wine` | `drink_wine_24_filled` |
| `shopping-bag` | `shopping_bag_24_filled` | `credit-card` | `payment_24_filled` |
| `piggy-bank` | `savings_24_filled` | `receipt` | `receipt_24_filled` |
| `building-2` | `building_24_filled` | `stethoscope` | `stethoscope_24_filled` |
| `pill` | `pill_24_filled` | `activity` | `pulse_24_filled` |
| `bike` | `vehicle_bicycle_24_filled` | `tent` | `tent_24_filled` |
| `map` | `map_24_filled` | `map-pin` | `location_24_filled` |
| `globe` | `globe_24_filled` | `train-front` | `vehicle_subway_24_filled` |
| `ship` | `vehicle_ship_24_filled` | `headphones` | `headphones_24_filled` |
| `film` | `video_clip_24_filled` | `tv` | `tv_24_filled` |
| `laptop` | `laptop_24_filled` | `smartphone` | `phone_24_filled` |
| `wrench` | `wrench_24_filled` | `lock` | `lock_closed_24_filled` |
| `key` | `key_24_filled` | `bell` | `alert_24_filled` |
| `mail` | `mail_24_filled` | `message-circle` | `chat_24_filled` |
| `phone` | `call_24_filled` | `smile` | `emoji_24_filled` |
| `cat` | `animal_cat_24_filled` | `dog` | `animal_dog_24_filled` |
| `fish` | `food_fish_24_filled` | `bird` | MingCute `bird` |
| `sprout` | `plant_grass_24_filled` | `brain` | `brain_24_filled` |
| `puzzle` | `puzzle_piece_24_filled` | `guitar` | `guitar_24_filled` |
| `mic` | `mic_24_filled` | `shirt` | `shirt_20_filled` |
| `gem` | `diamond_24_filled` | `sparkles` | `sparkle_24_filled` |

### UI-иконки (сейчас → глиф)

| концепт | сейчас | глиф |
| --- | --- | --- |
| close | `Rounded.Close` | `dismiss_24_filled` |
| trash | `Rounded.Delete`, `Lucide.Trash2` | `delete_24_filled` |
| plus | `Rounded.Add` | `add_24_filled` |
| minus | `Rounded.Remove` | `subtract_24_filled` |
| check | `Rounded.Check` | `checkmark_24_filled` |
| circle-check | `Rounded.CheckCircle`, `Lucide.CircleCheck` | `checkmark_circle_24_filled` |
| pin | `Rounded.PushPin` | `pin_24_filled` |
| pin-off | `Outlined.PushPin` | `pin_off_24_filled` |
| arrow-back | `AutoMirrored.ArrowBack` | `arrow_left_24_filled` |
| chevron-right | `Rounded.ChevronRight`, `KeyboardArrowRight`, `Lucide.ChevronRight` | `chevron_right_24_filled` |
| chevron-left | `Lucide.ChevronLeft` | `chevron_left_24_filled` |
| caret-down | `Rounded.ArrowDropDown` | `caret_down_24_filled` |
| arrow-up | `Rounded.ArrowUpward` | `arrow_up_24_filled` |
| arrow-down | `Rounded.ArrowDownward` | `arrow_down_24_filled` |
| search | `Rounded.Search` | `search_24_filled` |
| settings | `Rounded.Settings` | `settings_24_filled` |
| image | `Rounded.Image`, `Lucide.Image` | `image_24_filled` |
| image-off | `Rounded.HideImage` | `image_off_24_filled` |
| user | `Lucide.User` | `person_24_filled` |
| more-horiz | `Rounded.MoreHoriz` | `more_horizontal_24_filled` |
| more-vert | `Rounded.MoreVert` | `more_vertical_24_filled` |
| menu | `Rounded.Menu` | `line_horizontal_3_24_filled` |
| unarchive | `Rounded.Unarchive` | `archive_arrow_back_24_filled` |
| note-add | `Rounded.NoteAdd` | `note_add_24_filled` |
| folder-move | `AutoMirrored.DriveFileMove` | `folder_arrow_right_24_filled` |
| folder-off | `Rounded.FolderOff` | `folder_prohibited_24_filled` |
| folder-add | — (новое, меню папки) | `folder_add_24_filled` |
| delete-forever | `Rounded.DeleteForever` | `delete_dismiss_24_filled` |
| restore-from-trash | `Rounded.RestoreFromTrash` | `delete_arrow_back_20_filled` |
| copy | `Rounded.ContentCopy` | `copy_24_filled` |
| block | `Rounded.Block` | `prohibited_24_filled` |
| table | `Rounded.TableChart` | `table_24_filled` |
| grid-view | `Rounded.GridView` | `grid_24_filled` |
| view-list | `AutoMirrored.ViewList` | `list_24_filled` |
| select-all | `Rounded.SelectAll` | `select_all_on_24_filled` |
| rotate-cw | `Rounded.Rotate90DegreesCw` | `arrow_clockwise_24_filled` |
| refresh | `Lucide.RefreshCw` | `arrow_sync_24_filled` |
| undo | `AutoMirrored.Undo` | `arrow_undo_24_filled` |
| redo | `AutoMirrored.Redo` | `arrow_redo_24_filled` |
| logout | `AutoMirrored.Logout` | `sign_out_24_filled` |
| download | `Lucide.Download` | `arrow_download_24_filled` |
| cloud-off | `Lucide.CloudOff` | `cloud_off_24_filled` |
| info | `Lucide.Info` | `info_24_filled` |
| alert-triangle | `Lucide.TriangleAlert` | `warning_24_filled` |
| wand-sparkles | `Lucide.WandSparkles` | `wand_24_filled` |
| sun-moon | `Lucide.SunMoon` | `dark_theme_24_filled` |
| scale | `Lucide.Scale` | `scales_24_filled` |
| languages | `Lucide.Languages` | `translate_24_filled` |
| panel-left | `Lucide.PanelLeft` | `panel_left_24_filled` |
| grip | `Lucide.Grip` | `re_order_dots_vertical_24_filled` |
| blend | `Lucide.Blend` | `shape_intersect_24_filled` |
| waves | `Lucide.Waves` | `water_24_filled` |
| pen-line | `Lucide.PenLine` | `pen_24_filled` |
| bold | `Rounded.FormatBold` | `text_bold_24_filled` |
| italic | `Rounded.FormatItalic` | `text_italic_24_filled` |
| underline | `Rounded.FormatUnderlined` | `text_underline_24_filled` |
| strikethrough | `Rounded.FormatStrikethrough` | `text_strikethrough_24_filled` |
| quote | `Rounded.FormatQuote` | `text_quote_24_filled` |
| heading | `Lucide.Heading` | `text_t_24_filled` |
| heading-1 | `Rounded.LooksOne`, `Lucide.Heading1` | `text_header_1_24_filled` |
| heading-2 | `Rounded.LooksTwo`, `Lucide.Heading2` | `text_header_2_24_filled` |
| heading-3 | `Rounded.Looks3`, `Lucide.Heading3` | `text_header_3_24_filled` |
| pilcrow | `Lucide.Pilcrow` | `text_paragraph_24_filled` |
| notes | `AutoMirrored.Notes` | `text_description_24_filled` |
| list-bulleted | `AutoMirrored.FormatListBulleted` | `text_bullet_list_24_filled` |
| list-ordered | `Rounded.FormatListNumbered` | `text_number_list_ltr_24_filled` |
| list-minus | `Lucide.ListMinus` | MingCute `list-minus` |
| format-clear | `Rounded.FormatClear` | `text_clear_formatting_24_filled` |
| align-left | `Rounded.FormatAlignLeft` | `text_align_left_24_filled` |
| align-center | `Rounded.FormatAlignCenter` | `text_align_center_24_filled` |
| align-right | `Rounded.FormatAlignRight` | `text_align_right_24_filled` |
| indent-increase | `AutoMirrored.FormatIndentIncrease`, `Lucide.IndentIncrease` | `text_indent_increase_ltr_24_filled` |
| indent-decrease | `AutoMirrored.FormatIndentDecrease`, `Lucide.IndentDecrease` | `text_indent_decrease_ltr_24_filled` |
| link | `Rounded.Link`, `Lucide.Link`, `ic_link.xml` | `link_24_filled` |

Material-иконки, совпадающие с каталогом, берут глиф каталога: `Rounded.Folder` → folder, `Group` → users,
`Description` → file-text, `Sell` → tag, `Archive` → archive, `Schedule` → clock, `Code` → code,
`Checklist` → list-checks, `PhotoCamera` → camera, `Lock` → lock, `Inbox` → inbox, `CalendarToday` → calendar.

Импорт, которого нет в этих таблицах, исполнитель сопоставляет по смыслу с глифом Fluent Filled и пишет строкой
в отчёт; оркестратор дописывает строку сюда.

Ловушки имён Fluent: `check` — банковский чек (галочка — `checkmark`), `phone` — смартфон (трубка — `call`),
`caret-right` — треугольник (шеврон — `chevron_right`), колокольчик — `alert`.
