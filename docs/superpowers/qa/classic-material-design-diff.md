# Классический Material You — сверка с M3 на устройстве (QA, этап 1: телефон)

Дата: 2026-12-01. Ветка `feature/classic-material` (незакоммиченное дерево на момент сборки, см. «Сборка»).
Устройство: `emulator-5580`, AVD `Pixel_9_Pro`, API 36, 1280×2856, `wm density` 480 (1 dp = 3 px), жестовая навигация.
Эталон: токены material3 1.5.0-alpha18 (`.claude/local/classic-material-ref/m3/tokens/*Tokens.kt`), спека §4. Макета нет.
Скрины: `.claude/local/classic-material-ref/qa/` (склейки) и `qa/raw/` (кадры), замеры узлов — `qa/raw/measure.txt`; скрипты замера и склеек — `qa/tools/` (`px.py`, `montage.py`, `ui.py`, `r11.py`, `matrix.sh`).

## Уже принято, не баг (спека §7)

| Что | Почему так | Как сделано |
|---|---|---|
| Попапы на хосте `TesseraPopup`, а не окно `ModalBottomSheet` | окно ломает фокус, IME и выделение в редакторе | внутренний хост с видом и токенами нижнего листа |
| Свайпы карточек | в M3 baseline нет свайп-действий списка | логика прежняя, цвета — роли схемы, формы — `Shapes()` |
| Стек аватаров участников | аналога нет | аватары 24dp, кольцо `surface`, гармонизированные цвета |
| Точки выбора цвета и сетка иконок (вид тега/папки) | в M3 нет color picker | круги 40dp, выбранный — кольцо `primary` 2dp, тач-таргет 48dp |
| Редактор таблиц | аналога нет | как есть, тема из `MaterialTheme` (`OverlayTheme`) |
| Отступ вложенных папок в дровере | M3-дровер плоский | +16dp на уровень внутри `NavigationDrawerItem` |
| Панель форматирования над IME | в baseline нет панели над клавиатурой | штатный `BottomAppBar` 80dp с `IconToggleButton`, `windowInsets = WindowInsets(0)` |
| Выбранная карточка | у `Card` в 1.5.0-alpha18 нет `checked` | `secondaryContainer` + `CheckCircle` |
| `ListItem` на тональных подложках | штатный фон `ListItem` дал бы полосы | `containerColor = Color.Transparent` |
| Попапы в двух панелях | хост заполняет родителя | в пределах своей панели (планшет — этап 2) |
| Подсветка открытой заметки (две панели) | у карточки нет состояния «активна» | фон `surfaceContainerHighest` (этап 2) |
| Поиск | окно `SearchBar` перекрыло бы попапы-фильтры | `SearchBarDefaults.InputField` + `SearchBarDefaults.colors()` в композиции, на весь экран |
| Хост попапа без своих полей | как у `ModalBottomSheet` | без полей и `spacedBy`; не-`ListItem` содержимое — 16dp само; подвал 24/16dp, кнопки справа через 8dp; `tonalElevation` 0dp |
| Метки тегов в карточке | в M3 нет мелкого чипа | `labelMedium`, `shapes.small`, роли `container`/`content` |
| Пользовательские цвета и иконки тегов/папок | данные пользователя | гармонизация к `primary` + тональные роли; иконки как есть |
| Фон окна на холодном старте (спека §10) | XML `windowBackground` до первого кадра Compose | брендовый при любой теме, вне объёма |

## Сборка и метод

- Две сборки рабочего дерева ветки (`gw.sh :app:assembleDebug :app:assembleDebugAndroidTest`):
  - 20:07 — матрица кадров и все замеры этой таблицы;
  - 22:02 — `gw.sh connectedDebugAndroidTest` (4/0), досъёмка «выкл» (кадры `off-*` групп c и d), adb-проверки после 22:02 и APK, оставленный на устройстве.
    В неё вошли свежие правки feature (Chunk 5).
- Chunk 1–4 приняты; Chunk 5 (настройки, шторки, шаринг, переходы) в работе у feature: расхождения на кадрах 09–11 помечены «Chunk 5», это не баг.
- Факт снят двумя способами: границы узлов семантики на экране (`ClassicShotsTest` пишет их в `measure.txt` рядом с каждым кадром) и
  пиксели скриншота (`screencap`, 1 dp = 3 px): высоты — по прогонам цвета вдоль столбца, радиус угла — по диагонали от угла
  (r = d / 0,293, точность ±1 dp), кегль — по высоте прописной буквы (Roboto: 0,711 em).
- Цвета Tonal Spot сверены с системными ресурсами (`cmd overlay lookup android android:color/system_*`): `dynamicLightColorScheme34` в
  material3 1.5.0-alpha18 берёт их как есть (`primaryContainer` = `system_primary_container_light` и т. д.).
- Значения light / Tonal Spot: primary `#495D92`, primaryContainer `#DAE2FF` / on `#314578`, secondaryContainer `#DDE2F9`, surface
  `#FAF8FF`, surfaceContainerLow `#F4F3FA`, surfaceContainer `#EEEDF4`, surfaceContainerHigh `#E8E7EF`, outline `#757780`,
  outlineVariant `#C5C6D0`, onSurfaceVariant `#45464F`, inverseSurface (= `system_surface_dark`) `#121318`.

## Таблица (light, Tonal Spot, шрифт 1.0)

| Элемент | Токен M3 (значение) | Факт на устройстве | Серьёзность | Зона | Статус |
|---|---|---|---|---|---|
| Верхняя панель списка | `AppBarSmallTokens.ContainerHeight` 64dp; заголовок titleLarge 22/28 | 64,0 dp (список начинается на statusBar + 192 px; кнопка меню по центру: +32 dp); заголовок — узел 28 dp | — | ui | ок, тест `ClassicMaterialAppTest` |
| То же, classic выкл | (прежний Tessera) 56dp | 56,0 dp, плашка поиска и папок внизу есть | — | — | ок, тест |
| Extended FAB «Заметка» | `ExtendedFabPrimaryTokens`: 56dp, CornerLarge 16dp, primaryContainer, labelLarge, иконка 24dp | 56,0 dp; угол 15,9 dp; заливка `#DAE2FF` = primaryContainer, текст/иконка `#314578` = onPrimaryContainer; 16 dp от правого края и над навбаром; при прокрутке вниз сжимается в FAB 56×56 | — | feature | ок |
| Карточка заметки | `OutlinedCardTokens`: CornerMedium 12dp, surface, outlineVariant 1dp | угол 12,5 dp; контур 1 dp `#C5C6D0`; заливка `#FAF8FF` (без цвета папки); поля 16 dp, промежуток 8 dp | — | ui | ок |
| Заголовок группы дат | titleSmall, onSurfaceVariant (спека §5) | узел 20 dp (14/20) | — | feature | ок |
| Метки тегов в карточке | исключение §7: labelMedium, `shapes.small` | узел 16 dp (12/16) | — | ui | ок (§7) |
| FilterChip тегов над списком | `FilterChipTokens`: 32dp, CornerSmall 8dp, outlineVariant 1dp, labelLarge, иконка 18dp | 32,0 dp; угол 8,0 dp; контур `#C5C6D0` 1 dp; подпись 20 dp (14/20) | — | ui | ок |
| Snackbar | `SnackbarTokens`: inverseSurface, CornerExtraSmall 4dp, 48dp (одна строка), bodyMedium | 48,0 dp; угол ≈4 dp; `#121318` = inverseSurface; над FAB (ставит `Scaffold`); поля 12 dp | — | feature | ок |
| Шапка выделения | контекстный `TopAppBar` 64dp: × · «N выбрано» · действия | «2 selected», ×, переместить, удалить, выбрать все; карточки `secondaryContainer` + `CheckCircle` | — | feature | ок (§7 выбранная карточка) |
| Navigation drawer | `NavigationDrawerTokens`: 360dp, ModalContainer surfaceContainerLow, пункт 56dp, индикатор CornerFull secondaryContainer, labelLarge, заголовок секции titleSmall | ширина 360,0 dp; фон `#F4F3FA`; пункт 56 dp, отступы 12 dp (индикатор 336 dp); «Tessera»/«Folders» — 14 sp (titleSmall); **подпись пункта 16 sp**, не 14 | низкая | ui | находка Н2 |
| Вложенная папка | исключение §7: +16dp на уровень | «Projects» на 16 dp правее «Work» | — | feature | ок (§7) |
| Модальная шторка (действия заметки, язык, тема) | `SheetBottomTokens`: surfaceContainerLow, CornerExtraLargeTop 28dp, ручка 32×4dp onSurfaceVariant | фон `#F4F3FA`; угол 27,3 dp; ручка 32×4 dp `#45464F`, 22 dp от верха; scrim 32 % | — | ui | ок |
| Попапы на хосте `TesseraPopup` (папка, тег, теги, ссылка, markdown, фильтры поиска) | вид нижнего листа (как выше), на всю ширину ≤ 640dp, прижат к низу | 8 попапов (папка, тег, теги, ссылка, markdown, 3 фильтра поиска; 10 кадров): фон `#F4F3FA`, угол 27,3 dp, ручка 32×4 dp; ширина 1280 px (426 dp < 640); низ листа = низ экрана, кнопки подвала выше навбара (тест); над панелью форматирования — вплотную к её верху (тест) | — | ui | ок (§7) |
| Диалог (удалить папку) | `DialogTokens`: surfaceContainerHigh, CornerExtraLarge 28dp, headlineSmall, bodyMedium, кнопки TextButton primary | фон `#E8E7EF`; угол 27,3 dp; заголовок 32 dp (24/32), текст 20 dp/строка (14/20); отступ 24 dp; Cancel/Delete — штатные TextButton | — | ui | ок |
| Поле ввода в попапе | `OutlinedTextFieldTokens`: 56dp, CornerExtraSmall 4dp, outline 1dp, label bodyLarge | 56,0 dp; угол ≈4 dp; контур `#757780` 1 dp; label «Folder name» на рамке | — | ui | ок |
| Поиск | `SearchBarTokens`: поле 56dp, surfaceContainerHigh, bodyLarge; исключение §7 (InputField в композиции) | фон экрана `#E8E7EF`; кнопка ← по центру первых 56 dp; **разделитель на 80 dp под статус-баром, не на 56** | заметно | feature | находка Н1 |
| Строки поиска / фильтров | `ListTokens`: 56dp, иконка 24dp, bodyLarge | строки 56 dp, заголовки секций titleSmall | — | feature | ок |
| Верхняя панель редактора | `AppBarSmallTokens` 64dp, ← `ArrowBack`, заголовок titleLarge | 64,0 dp (тест), заголовок «Home» 28 dp (22/28), ←, закреп, ⋮ → `DropdownMenu` | — | feature | ок |
| Теги в редакторе | `InputChipTokens`: 32dp, CornerSmall 8dp, outlineVariant 1dp, иконка удаления 18dp | 32,0 dp; угол 8,0 dp; контур `#C5C6D0`; ✕ 18 dp | — | feature | ок |
| Текст редактора | спека §5: заголовок заметки headlineSmall 24, H titleLarge 22, подзаголовок titleMedium 16, тело bodyLarge 16, Roboto | прописные: 51 px → 24 sp; 47 px → 22 sp; 34 px → 16 sp (полужирный); 35 px → 16 sp; гарнитура Roboto; дата — bodySmall над телом | — | feature | ок |
| Чекбокс в редакторе | спека §5: геометрия `CheckboxTokens` (18dp, угол 2dp); токен цвета невыбранного контура — onSurfaceVariant | 18 dp, угол ≈2 dp, контур 2 dp — по спеке; невыбранный контур `#495D92` = primary, не `#45464F` | — | feature | геометрия ок; цвет — вопрос Н3 |
| Панель форматирования | исключение §7: `BottomAppBar` 80dp, surfaceContainer, `IconToggleButton` | 80,0 dp вплотную к клавиатуре (тест); фон `#EEEDF4` = surfaceContainer; ряд прокручивается, Link достижим после свайпа | — | feature | ок (§7) |
| Лист «Paragraph style» над панелью | вид нижнего листа, над панелью форматирования | низ листа = верх панели (тест), подвала нет, строки `ListItem` 56 dp | — | feature | ок |
| Оформление: LargeTopAppBar | `AppBarLargeTokens`: 152dp, headlineMedium 28/36 | 152,0 dp (до первой строки), заголовок 36 dp (28/36) | — | feature | ок |
| Оформление: строки | `ListTokens`: 1 строка 56dp, 2 строки 72dp, bodyLarge / bodyMedium, иконка 24dp, отступы 16dp | 56,0 / 72,0 dp; 24 dp / 20 dp строки текста; текст с 56 dp (16 + 24 + 16) | — | feature | ок |
| Switch | `SwitchTokens`: трек 52×32dp | 52×32 dp | — | feature | ок |
| Настройки: подзаголовки групп | titleSmall, primary, 16dp (спека §5) | «Account», «General», «Data», «About» — 20 dp (14/20), с 16 dp | — | feature | Chunk 5 (в работе) |
| Шторка темы, язык, шаринг | спека §5: `ModalBottomSheet` штатный, `ListItem`, `OutlinedTextField` | лист и ручка штатные (см. «Модальная шторка»); окно шаринга — лист на лаунчере, поля `OutlinedTextField` | — | feature | Chunk 5 (в работе), не сверялось построчно |
| Табличная панель над IME | исключение §7 (`BottomAppBar` 80dp) | 80,0 dp; подпись «Row» (labelMedium) в 4 dp от левого края (`BottomAppBarDefaults.ContentPadding` рассчитан на `IconButton` с 12 dp внутри); корзина у правого края обрезана, доступна прокруткой | низкая | feature | находка Н4 |

## Dark, стили схемы, шрифт ×1.3

| Что | Факт | Статус |
|---|---|---|
| Dark / Tonal Spot | фон `#121318` = surface; FAB `#314578` = primaryContainer; контур карточки `#45464F` = outlineVariant; дровер и попапы `#1A1B21` = surfaceContainerLow; диалог и поиск `#292A2F` = surfaceContainerHigh; панель форматирования `#1E1F25` = surfaceContainer; снекбар `#FAF8FF` = inverseSurface (`system_surface_light`) | ок, всё = системные `system_*_dark` |
| Vibrant / Expressive / Fruit Salad | применяются в light и dark: primaryContainer FAB light `#DAE1FF` / `#B0F2B6` / `#B3EBFF`, dark `#003FA4` / `#105225` / `#004E5F`; индикатор дровера и иконки следуют стилю | ок |
| Пользовательские цвета | карточки папок, метки и аватары — гармонизированные роли; в dark `cardTint` (тон 20) насыщенный зелёный/синий, по спеке §3 | ок (на заметку, вкус) |
| Шрифт ×1.3 | light: список, плитка (метки сворачиваются в «+1»), выделение, редактор, панель форматирования, лист markdown, оформление, шторка темы, настройки, шторка действий — без обрезаний и наложений, кроме FAB поверх нижней карточки (штатно); dark — просмотрен только список | ок (light), dark частично |
| Стили: что просмотрено | dark: все 4 стиля — список/плитка/выделение/снекбар/пусто, редактор и панели, 8 попапов, шторки и диалог (склейки `03-04-list-dark`, `07-editor-dark`, `08-popups-dark`, `09-sheets-dialogs-dark`); light: Tonal Spot все кадры, Vibrant и Expressive — список, дровер, редактор; light Fruit Salad — только пиксели FAB и фона, кадры сняты, построчно не смотрел | частично, см. «Не проверено» в отчёте |
| Таблица при открытии заметки | на кадре через ≈1,6 с после открытия таблицы нет в 3 из 8 classic-комбинаций (dark Vibrant, dark Expressive, light Fruit Salad); на следующем кадре она есть. Вне classic 0 из 4 | на заметку: выборка мала, похоже на тайминг под нагрузкой, не подтверждено |
| Classic выкл (регрессия) | сняты все группы a–e, light и dark: список, выделение, поиск, дровер и меню, попапы папки/тега/тегов/ссылки, лист markdown, диалог, стеклянная пилюля форматирования и табличная пилюля над IME, настройки, шторки, шаринг. Тёплая палитра, Playfair, стеклянная плашка, полоса закрепа, плавающий тулбар выделения, попапы-карточки на размытии, подписи групп капсом — как на кадрах `master` (`.claude/local/links-and-icon-picker/links-and-icon-picker-ref/qa/sheet-a-light.png`); склейки `regression-off-vs-on-*`, `regression-off-drawer-popups-editor` | ок, визуально (не пиксельно) |

## Находки

| № | Где | Что | Серьёзность | Зона | Скрин |
|---|---|---|---|---|---|
| Н1 | `ui/notes/components/SearchScreen.kt:240` | `windowInsetsPadding(SearchBarDefaults.fullScreenWindowInsets)` на самом `InputField`. `fullScreenWindowInsets` = `WindowInsets.safeDrawing`, в нём низ — навбар и клавиатура. Без клавиатуры разделитель на 80 dp под статус-баром вместо 56 dp; с клавиатурой поле растёт на её высоту: разделитель на 392 dp, под ним до клавиатуры 172 dp, фильтры и результаты зажаты. Нужен только верх (и бока) | высокая | feature | `qa/search-ime.png` |
| Н2 | `core/ui/tessera/TesseraDrawerShell.kt:142` | Подпись `NavigationDrawerItem` 16 sp (bodyLarge из `LocalTextStyle`), токен `NavigationDrawerTokens.LabelTextFont` = labelLarge 14 sp. Штатный `NavigationDrawerItem` в 1.5.0-alpha18 стиль подписи не ставит (проверено по исходнику) — решение: оставить штатное поведение или `Text(label, style = labelLarge)` | низкая | ui | `qa/06-drawer-light.png` |
| Н3 (вопрос) | `ui/editor/engine/spans/BlockSpans.kt:134`, `ui/editor/components/NoteBody.kt:397` | Невыбранный чекбокс в classic обведён `primary` (`#495D92`); токен `CheckboxTokens.UnselectedOutlineColor` = onSurfaceVariant (`#45464F`). Спека §5 требует от чекбокса только геометрию, она верна — «по токену или как есть», решение за оркестратором | — | feature | `qa/07-editor-light.png` |
| Н4 | `ui/editor/components/TableBlockEditor.kt:164-176` | Табличная панель в classic: подпись «Row» в 4 dp от края экрана, корзина обрезана правым краем (ряд прокручивается) | низкая | feature | `qa/07-editor-light.png` (кадр table-bar) |
| R1-1 | `MainActivity.kt:122-127` (`produceState(initialValue = cachedClassicMaterial)`) | Холодный старт с classic вкл: после сплэша ≈1–2 с видно обычное оформление Tessera (плашка, градиент), потом classic. Два прогона: 7,45→9,59 с и 7,17→8,75 с от начала записи. В новом процессе `cachedClassicMaterial` = false до первого чтения DataStore | заметно | feature | `qa/r11-cold-start.png`, `qa/raw/r11-*.mp4` |
| — | вне classic, было и раньше | Кадры 7,45–7,67 с того же старта: светлая тема при сохранённой тёмной (`cachedThemeMode` тоже пуст в новом процессе) — не от этой фичи | на заметку | — | `qa/r11-cold-start.png` |
| — | вне classic, было и раньше | Фильтр поиска «In folder» открывает попап с заголовком «Move to folder» и корзинами у папок — так же при classic выкл | на заметку | — | `qa/regression-off-vs-on-light.png` |

## Планшет (этап 2)

Устройство то же, `wm size 2560x1600` + `wm density 320`: окно 1280×800 dp, плотность 2,0 (1 dp = 2 px). Сборки 22:33, 22:58 (тесты по одному), 23:14 (gw), 23:30 (R6-2, окно VM)
— рабочее дерево с правками feature по Н1/Н3/Н4/R1-1 в работе. Склейки — `qa/12-tablet-*.png`, кадры — `qa/raw/tab-*.png`.

| Элемент | Спека (§6, §7) / токен | Факт | Серьёзность | Зона | Статус |
|---|---|---|---|---|---|
| Две панели | expanded ≥ 840 dp → `ListDetailPaneScaffold`, две панели | при 1280 dp: список 0–360 dp, промежуток 24 dp, деталь 384–1280 dp (896 dp) | — | feature | ок, тест |
| Заглушка | `Icons.Rounded.Description` 48 dp + «Select a note», bodyLarge, onSurfaceVariant, по центру панели | по центру детали (центр 1664 px = середина 768–2560); значок — глиф 32×40 dp в боксе 48 dp, `#45464F` = onSurfaceVariant | — | feature | ок, тест |
| Открытие заметки | тап по карточке → редактор справа, список виден | деталь с 384 dp, список и карточки на месте, заглушки нет | — | feature | ок, тест |
| Подсветка открытой | фон `surfaceContainerHighest`; приоритет: выбрана > открыта > цвет папки > штатный | light: открытая `#E3E2E9` = `system_surface_container_highest_light`; карточка с цветом папки (`#EDF0FF`) при открытии тоже `#E3E2E9`; соседние — `#FAF8FF`. Dark (по кадру): `#33343A` = `system_surface_container_highest_dark` | — | feature | ок, тест (light), кадр (dark) |
| FAB «Заметка» | черновик открывается в панели деталей | FAB в панели списка, черновик — в детали; пустой черновик после «назад» карточки не даёт; с текстом — даёт | — | feature | ок, тест |
| Попап в панели | §7: в пределах своей панели | из редактора: карточка 640 dp по центру детали (1024–2304 px), scrim только над деталью; из списка: попап тега в пределах списка | — | ui | ок, тест |
| Панель форматирования | `BottomAppBar` над IME | на ширину детали; клавиатура Gboard в планшетной раскладке | — | feature | ок |
| Дровер папок | §6: модальный | лист 360 dp = ровно панель списка, scrim над деталью нет; при открытом дровере тап по детали даёт фокус редактору и клавиатуру | заметно | feature | находка Н5 |
| «Назад» при открытом дровере | Back сначала закрывает модальный дровер | один Back закрывает панель редактора, дровер остаётся открытым | заметно | feature | находка Н6 |
| Смена ширины, поворот, смерть процесса | §6 «Смена ширины» | expanded → compact: одна панель детали, Back к списку, правка цела; compact → expanded с маршрутом `editor/…`: маршрут на весь экран, Back — к двум панелям, правка цела; поворот (800 dp, одна панель) и обратно: та же заметка, правка цела; `am kill` с открытой панелью → после холодного старта та же заметка в панели, правка на месте | — | feature | ок (тесты + adb) |
| Защита действий над открытой заметкой (R6-1) | правка не теряется, действие не откатывается | открыть A, затем B; действие над B стартует, пока правки в БД ещё нет (проверено перед тапом); первое чтение — как только действие и правка оба в БД (≤ 6 с), второе — ещё через 3,5 с: архив / удаление на месте и правка в `content`. Шторка (архив, удалить), свайп (архив), выделение (удалить); удаление свайпом не гонял — тот же колбэк `guardNote` → `deleteNote` | — | feature | ок, 4 теста |
| Пин из шторки при печати (R6-2) | пин и правка сохраняются, панель открыта | два окна: правка ещё в буфере редактора (тап сразу) и правка уже в VM, но не записана (тап через 450 мс: эмит редактора 300 мс, автосохранение 500 мс; перед тапом проверено, что в БД её нет). В обоих `isPinned` и правка на месте через 3,5 с, панель открыта | — | feature | ок, 2 теста |
| «Назад» при выделении в списке (R6-5) | сначала снимает выделение | первый Back снимает выделение, панель с той же заметкой открыта; второй закрывает панель | — | feature | ок, тест |
| Два быстрых тапа (R6-3) | открыта вторая, один Back — к списку | второе касание через 148 мс после первого, его отпускание на +1043 мс (инъекция синхронная); открыта вторая, один Back → заглушка, редактора нет. Старт с заглушки: первый `navigateTo` успевает закончиться, гонка двух открытий не доказана | — | feature | прогнан, гонка не доказана, держит unit |
| Офлайн, очищенная заметка (R6-0) | панель не висит дольше `LeaveWaitMs` | без сети (wifi и data выкл) панель переключилась за 1274 мс. На эмуляторе вход не выполнен: удаление пустой заметки идёт локально (`PermanentlyDeleteNoteUseCase`), путь с `await` Firestore не исполнялся — его держит unit-тест | — | feature | прогнан, путь зависания не исполнен |

## Телефон, этап 2

| Что | Факт | Серьёзность | Зона | Статус |
|---|---|---|---|---|
| Переходы shared axis X | вперёд и назад — fade-through ≈300 мс по кадрам. Сдвиг 30 dp по кадрам (≈10–15 кадр/с) не различим: эмфатическая кривая проходит его почти весь за первые 105 мс, пока входящий экран прозрачен (`Transitions.kt:77-91`) — по коду соответствует спеке | — | feature | ок |
| Предиктивный «назад» (жест от края) на Настройках | переход идёт за жестом: Настройки гаснут. При удержании на середине экран почти пуст — список не проявляется до отпускания (fade-in входящего ждёт 105 мс прогресса) | на заметку | feature | вопрос |
| Предиктивный «назад» в редакторе | только системная стрелка, превью нет: «назад» забирает `BackHandler` редактора (`EditorEntry.kt:108`) ради сдачи правки | на заметку | feature | как на master |
| R5-3: прокрутка списка после включения classic | список прокручен до l-9 → Настройки → Оформление → вкл → назад: список снова сверху (l-23). Контроль без переключения — l-9 → l-9. 3 из 3 прогонов (2 `am instrument` + gw). Причина (classic-ветка с `ClassicListDetail`) — вывод по коду, не изолирован | заметно | feature | находка R5-3 |

## Итог этапа 2

- `gw.sh :app:connectedDebugAndroidTest` (классы `ClassicMaterialAppTest`, `ClassicTabletAppTest`; сборка 23:14 из рабочего дерева): всего 22,
  упал 1. По XML: `ClassicTabletAppTest` 16/16, `ClassicMaterialAppTest` 5/6 — падает `theListKeepsItsScrollWhenClassicIsTurnedOn` (R5-3, продукт).
  Позже добавлен 17-й планшетный тест (R6-2, окно VM) — 1/1 через `am instrument` на сборке 23:30.
- Планшет по §6 работает: две панели, заглушка, подсветка, черновик, смена ширины, поворот, смерть процесса, защита действий (R6-1, R6-2, R6-3, R6-5).
  R6-0 прогнан без входа: путь зависания (Firestore) не исполнялся.
- Новые находки: Н5 (дровер не модален для панели деталей), Н6 (Back при открытом дровере закрывает панель), R5-3 подтверждён на устройстве.

## Этап 3 (итоговая сборка)

Две сборки из рабочего дерева, 2026-12-02:
- 00:48 (`gw.sh :app:assembleDebug :app:assembleDebugAndroidTest`) — кадры 09–11, поиск, редактор, adb-проверки Н6, предиктивного «назад»,
  R1-1, смены языка.
- В 01:17 feature правил `ListDetailHost.kt`, `NotesNavGraph.kt`, перенёс `ClassicPopupBlock.kt` и импорты (F1–F4 финального ревью).
- 01:40 — gw-прогоны (классы фичи, регрессия, повтор, итоговый прогон классов фичи), одиночные прогоны, холодный старт окна шаринга.
  На момент этапа 3 совпадала с деревом: `git diff HEAD -- app/src/main | shasum` = `67facb6cdc18`. Она же стоит на устройстве.
  К этапу 4 feature менял дерево дальше (старт, Н6): хеш `f98b3ac5ceaf`.
- `MainActivity.kt`, `ShareReceiverActivity.kt` и экраны 09–11 после 00:48 не менялись (в `ShareSheet.kt` только импорт).
- В 01:17 менялись также `SearchScreen.kt` и попапы. Н1 и предиктивный «назад» повторены на 01:40 через adb. Файлы чекбокса (Н3) и табличной
  панели (Н4) не менялись.

Кадры — `qa/stage3/`, склейки — `qa/stage3-*.png`.

### Перепроверка находок

| Находка | Факт на итоговой сборке | Статус |
|---|---|---|
| Н1 поиск | разделитель под полем на 56 dp под статус-баром и без клавиатуры, и с ней (y = 324 px в обоих кадрах); фильтры, история и результаты над клавиатурой, light и dark. На 01:40 то же: y = 324 px с клавиатурой и без, верх экрана отличается только кареткой (`qa/stage3-final-search-0140.png`) | исправлено |
| Н3 чекбокс | контур невыбранного `#45464F` = onSurfaceVariant, 2 dp, угол ≈2 dp | исправлено |
| Н4 панель таблицы | «Row» с 16 dp от края (x = 48 px), `BottomAppBar` 80 dp | исправлено |
| Н5 дровер в двух панелях | scrim над панелью деталей (`#AAA8AD` поверх `#FAF8FF`); тап по scrim закрывает дровер, клавиатура не поднимается, панель открыта (тест `theDrawerIsModalOverBothPanes`) | исправлено |
| Н6 «назад» с дровером | дровер открыт поверх открытой панели → Back: дровер остаётся, панель деталей показывает заглушку. Повторено тестом и через adb без инструментации. Навигатор при этом считает заметку открытой: карточка остаётся подсвеченной, тап по ней ничего не открывает (другая открывается). Правка не теряется (сохраняется при уничтожении VM). Один раз после цепочки «Н6 → повторные открытия → смена ширины на compact» был тупик: на весь экран только заглушка, Back — выход из приложения; чистым повтором не воспроизвёлся | **не исправлено** (закрыто в этапе 5) |
| R1-1 холодный старт classic вкл | кадра обычного Tessera нет: сплэш → пустой фон окна → classic. Пустой фон 1,8 и 2,0 с (два прогона) | исправлено, но см. ниже (пустого фона нет с этапа 5) |
| Холодный старт classic выкл | сплэш → пустой фон окна 1,3 и 3,6 с → Tessera. Причина — `MainActivity.kt:159` (`classicOrNull ?: return@setContent`): до первого чтения префы не рисуется ничего при любом значении classic | **регрессия старта** (закрыто в этапе 5) |
| Предиктивный «назад» в Настройках | Настройки гаснут, список проявляется одновременно, пустого кадра нет. На 01:40 то же: на удержании жеста видны оба экрана (`qa/stage3-final-predictive-0140.png`) | исправлено |
| R5-3 | `theListKeepsItsScrollWhenClassicIsTurnedOn` зелёный в gw (прокрутка списка переживает включение classic) | исправлено |
| Смена языка при classic вкл | одно пересоздание (`wm_on_destroy_called` + `wm_on_create_called` по разу), цикла нет; ≈0,4 с чёрных кадров при пересоздании — так же при classic выкл (≈0,5 с), это пересоздание окна. Ожидания префы нет: `rememberClassicMaterial` держит значение в `rememberSaveable`. С master не сверено | ок |
| Окно шаринга в classic | `am start ACTION_SEND text/plain` → лист «Save to Tessera»: `surfaceContainerLow`, угол 28 dp, ручка 32×4 dp, `OutlinedTextField`, `ListItem`. Холодный старт (`am force-stop`, `LaunchState: COLD`, 2 прогона, screenrecord): лист сразу classic, кадра Tessera нет (`qa/stage3-share-cold.png`) | ок |

### Кадры 09–11 (light/dark × Tonal Spot, Expressive)

| Элемент | Токен / спека §5 | Факт | Статус |
|---|---|---|---|
| Настройки, LargeTopAppBar | 152 dp, headlineMedium; при прокрутке — 64 dp, surfaceContainer | как на этапе 1, при прокрутке — свёрнутая панель с фоном | ок |
| Подзаголовки групп | titleSmall, primary, 16 dp, без капса | «Account», «General», «Data», «About»: строка 20 dp, цвет `#495D92` / `#B2C5FF` (primary light/dark), с 16 dp | ок |
| Строки настроек | `ListItem` 56 / 72 dp, иконка 24 dp, trailing — значение + шеврон / `Switch` | строка «Appearance» 56 dp; «Empty trash» с подписью «1 note in trash» | ок |
| Аккаунт (без входа) | — | `ListItem` с аватаром, подпись, `Button` «Sign in with Google». Вошедший вид не снят: на эмуляторе нет аккаунта | частично |
| Шторка темы | режим + стиль (§2), свотчи — исключение §7 | 4 свотча стиля с подписями, радио System/Light/Dark; палитр, AMOLED, dynamic нет | ок |
| Шторка языка | `ModalBottomSheet`, радио | System default / English / Русский | ок |
| Лицензии | LargeTopAppBar, `ListItem` с шевроном | «Debug License Info» | ок |
| Диалог «Очистить корзину» | `AlertDialog`: surfaceContainerHigh, 28 dp, кнопки TextButton штатного цвета | «Empty trash?», текст, Cancel / Delete all — без `error`; фон `#E8E7EF` / `#292A2F` | ок |
| Окно шаринга | `ModalBottomSheet`, `ListItem`, `OutlinedTextField` | фон `#F4F3FA` / `#1A1B21`, угол 27–28 dp; закрыть — ✕, сохранить — `FilledIconButton` ✓ | ок |

### Instrumented-регрессия «выкл» и классы фичи (итоговая сборка)

`gw.sh :app:connectedDebugAndroidTest` группами, XML — `qa/regression/`.

| Группа | `>> gw` | Красные |
|---|---|---|
| classic (`ClassicMaterialAppTest`, `ClassicTabletAppTest`) | 26, упало 2 | Н6 (продукт); `recreatingWithAClearedNote…` — харнесс, исправлен, на повторе зелёный |
| core (13 классов) | 45, упало 3 | `TesseraShowcaseScreenTest`, `TesseraPopupSwipeTest.withTheKeyboardUp…`, `NoteBodyTableGateTest.gate` |
| список/настройки (8) | 46, упало 5 | 3 × `NotesListScreenTest` (база), 2 × `BackgroundGradientTest.aHeldDrag…` |
| движок редактора (8) | 48, упало 1 | `NativeEditorFlingTest.aFastDrag…` |
| экран редактора (15) | 61, упало 1 | `NativeEditorOpenCloseTest.legacyNotes…` |
| картинки/таблицы (12) | 77, упало 4 | `NativeTableEditTest.withSeveralTables…` (база), `NativeImageSizeTest.aNarrowPicture…`, `NativeTableGestureTest.aDiagonalSwipe…` (на повторе зелёный), `NativeTableKeyboardTest.theKeyboardComingUp…` |
| кадровые (12) | 44, упало 0 | — |
| perf (3) | 4, упало 0, пропущен 1 | — |
| повтор красных | 51, упало 11 | красными остались все, кроме `NativeTableGestureTest` и `recreatingWithAClearedNote…`; добавился `NativeEditorFlingTest.aTouchOnTheMovingContent…` |
| итоговый прогон классов фичи | 26, упало 1 | только `ClassicTabletAppTest.backClosesTheDrawerBeforeThePane` (Н6); `ClassicMaterialAppTest` 6/6, `ClassicTabletAppTest` 19/20 |

Итог: классы фичи 25/26, красный только Н6 (продукт). Вне classic 325 тестов в 71 классе, в первом проходе 14 красных:
- база (красные и до classic): 3 × `NotesListScreenTest`, `NativeTableEditTest.withSeveralTables…`;
- флак, зелёный на повторе: `NativeTableGestureTest.aDiagonalSwipe…`;
- 9 тестов в 8 классах красные во всех трёх прогонах: первый проход, повтор, отдельный процесс на класс (`am instrument -e class`).

Разбор 8 классов:
- не от classic, 5 классов:
  - `NativeEditorOpenCloseTest` — тап «в текст» (`NativeEditorOpenCloseTest.kt:46` → `AppDriver.kt:108`) попадает по ссылке старой заметки,
    открывается Chrome;
  - `TesseraShowcaseScreenTest` — два узла «All Notes», та же пара в коде master;
  - `NoteBodyTableGateTest.gate` — нестабильный по базе;
  - `NativeImageSizeTest` и `NativeEditorFlingTest` — тесты движка на `DeviceEditor`, ветка этот код не меняла.
- без вывода, нужен прогон на master (вопрос в отчёте qa-3), 3 класса: `TesseraPopupSwipeTest` (ветка меняла `TesseraPopup.kt`),
  `BackgroundGradientTest`, `NativeTableKeyboardTest`. Закрыто в этапе 4: все три красные и на master, см. «База master (этап 4)».

### База master (этап 4)

master = `0433439` = HEAD ветки: все правки classic — незакоммиченное дерево, так что master — ровно база ветки. Сборка в отдельном
worktree (удалён после прогона), gw-прогон 6 классов одним процессом, затем A/B по одному классу (`am instrument`): master и ветка 01:40
поочерёдно, два круга. Логи — `qa/regression/master/`.

| Тест | Ветка 01:40 | master | Вывод |
|---|---|---|---|
| `TesseraPopupSwipeTest.withTheKeyboardUpACardWithAFooterKeepsItsHeightWhenTheBackdropIsTapped` | красный 3/3, «1435.0 px vs 1435.0 px» | красный, то же сообщение | не от classic |
| `NativeTableKeyboardTest.theKeyboardComingUpDoesNotThrowTheNoteToItsCaret` | красный 3/3, «min scrollY 4917 vs 5054» | красный, те же числа | не от classic |
| `NativeImageSizeTest.aNarrowPictureIsNotStretchedAndAFilePixelIsAScreenPixel` | красный 3/3, «1000x562, want 1256x706» | красный, те же числа | не от classic |
| `TesseraShowcaseScreenTest.showcaseRendersKeyCapsulesAndFab` | красный 3/3, два узла «All Notes» | красный, то же | не от classic |
| `NativeEditorFlingTest.aFastDragKeepsScrollingAfterTheFingerLifts` | красный 4/5 | красный 3/3 | не от classic |
| `NativeEditorFlingTest.aTouchOnTheMovingContentStopsItWithoutPlacingTheCaret` | красный 4/5 | красный 2/3 | не от classic |
| `BackgroundGradientTest.aHeldDrag…_light` / `_dark` | красный 4/5 / 4/5 | красный 1/3 / 2/3 | не от classic, тест нестабильный |

`BackgroundGradientTest`: в четырёх A/B-прогонах замер удержания одинаков до пикселя на обеих сборках (light 88,7 %, mean 1,42; dark 89,9 %,
mean 1,71). Пик «дыхания» тапа скачет между прогонами в обеих сборках: light 0,00–1,68, dark 0,92–2,51. Ассерт `held.mean < breath.mean`
(`BackgroundGradientTest.kt:156`) зависит от того, поймал ли кадр пик. В одном прогоне master пик не пойман вовсе (0 изменённых пикселей).

Итог: из 8 красных классов вне базы 6 красные и на master; `NativeEditorOpenCloseTest` и `NoteBodyTableGateTest` на master не гонялись,
по разбору не от classic. Регрессий ветки в instrumented-тестах «выкл» не найдено.

## Этап 5 (итоговая проверка на устройстве)

Правки feature к этапу: R1-1 без ожидания (зеркало флага `classic_material` в `shared_prefs/tessera_boot.xml`, первый кадр сразу с
правильным значением) и Н6. Дерево менялось во время этапа, поэтому сборок две:
- 08:52 — дерево `f79133f3f5a2` (правки до 08:40). На ней первый gw-прогон и первая серия ручных проверок.
- 09:21 — дерево `62a0e6fd5ec7` (ещё правки 09:03–09:05: `ListDetailHost.kt`, `TesseraDrawerShell.kt`, `UserPreferencesRepository.kt`).
  APK `6399d0b6…`. На ней повторены все ручные проверки и gw. Дерево не менялось до конца этапа: `find app/src/main -newermt '09:21:02'`
  пуст, в gw `compileDebugKotlin` и `packageDebug` UP-TO-DATE. Хеш `git diff HEAD` видит только отслеживаемые файлы, а новые файлы ветки
  (`ListDetailHost.kt`, `EditorEntry.kt`, `ClassicFlag.kt` и др.) не в git. Эта сборка стоит на устройстве.

Кадры — `qa/stage5-*-0921.png` (итоговая сборка) и `qa/stage5-*-0852.png` (первая), отдельные — `qa/stage5/`, XML — `qa/regression/stage5/`.

| Проверка | 08:52 (`f79133f3f5a2`) | 09:21 (`62a0e6fd5ec7`) |
|---|---|---|
| gw `ClassicMaterialAppTest` + `ClassicTabletAppTest` | всего 26, упало 1: `backClosesTheDrawerBeforeThePane` | **всего 26, упало 0**: Н6, F1 `recreatingWithAClearedNote…`, R5-3, Н5 зелёные |
| Н6, планшет: дровер поверх открытой заметки → Back | приложение закрывается (лаунчер; повторный старт WARM, панель не восстановлена). Так же над заглушкой; жест на планшете не проверял | дровер закрыт, заметка открыта, карточка подсвечена (`#E3E2E9` против фона `#FAF8FF`); второй Back — заглушка; тап по той же карточке открывает её; жест от края — то же |
| Н6, телефон: дровер → Back (кнопка и жест) | приложение закрывается | дровер закрыт, список на месте |
| R1-1, classic вкл, холодный старт ×2 | сплэш → classic | сплэш → classic; пустых кадров и кадров Tessera нет |
| R1-1, classic выкл, холодный старт ×2 | сплэш → Tessera | сплэш → Tessera; пустых кадров и кадров classic нет |
| Первый старт без зеркала (DataStore classic вкл, `tessera_boot.xml` нет) | сплэш → Tessera ≈2,5 с → classic; затем чёрный кадр — пересоздание для языка после переустановки | сплэш → Tessera ≈0,7 с → classic в том же запуске; зеркало записано (`classic_material=true`); следующий старт сразу classic |
| T6: переключение тапом → `am force-stop` → `am start` | вкл → classic, выкл → Tessera; зеркало пишется сразу при тапе | то же |
| Окно шаринга, холодный старт ×2 в classic | сразу лист classic | сразу лист classic (ручка, ✕, ✓, `OutlinedTextField`) |

На заметку:
- Время старта несравнимо с этапами 1 и 3. Параллельно шли unit-тесты оркестратора, load average хоста был 8–16. Сплэш держался 3,5–8 с,
  `TotalTime` — 4,2–11,5 с. Оценивалась только последовательность кадров.
- Back при открытом дровере **вне classic** закрывает приложение. На master 0433439 так же (проверено его APK): поведение старое, не от
  ветки. Решение Н6 касалось classic.
