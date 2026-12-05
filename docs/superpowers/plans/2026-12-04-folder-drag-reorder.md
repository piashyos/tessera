# План: перетаскивание папок в боковом меню

Спека: `docs/superpowers/specs/2026-12-04-folder-drag-reorder-design.md`.
Worktree `~/.config/superpowers/worktrees/notes/folder-reorder`, ветка `feature/folder-reorder` от `master` (`d8e45f7`).
Оркестратор — сессия `notes-a3`. Реестр сессий — `.claude/local/folder-reorder-sessions.md`.

## 1. Источники

- Спека (выше). Видео и скринов пользователя нет.
- Макета нет (`design/mockups/screens/` в репо нет). Эталон вида в покое — текущий ящик, golden
  `ClassicDrawerScreenshotTest`, `AppearanceScreenshotTest` (drawer), `NotesListScreenshotTest` (drawer).
  Вид при перетаскивании — по спеке, раздел «Жест».
- Базовая линия на `d8e45f7` (до правок): `verifyRoborazziDebug --tests ClassicDrawerScreenshotTest, AppearanceScreenshotTest,
  NotesListScreenshotTest, app.tessera.core.ui.tessera.*` — 141 тест, упало 0, 22 класса.

## 2. Спека против макета, как делаем

Макета нет, расхождений нет.

Решения пользователя (2026-12-04, дословно):
- На вопрос «Можно ли при перетаскивании менять уровень папки?» — «Уровни фиксированы (Recommended)».
- «ок запускай, сказал же не жди моего апрува».

## 3. Решения

- D1. `position: Double? = null` в `FolderEntity`, `Folder`, `RemoteFolder`. Room 9 → 10, `ALTER TABLE folders ADD COLUMN position REAL`,
  `Migration9To10.kt`, `DatabaseModule`, `app/schemas/app.tessera.data.local.NotesDatabase/10.json`, `Migration9To10Test`.
- D2. Порядок только у дерева: `List<Folder>.inDisplayOrder()` в `domain/model` (стабильная сортировка по
  `(position == null, position)` поверх алфавитного списка DAO). `FolderDao.observeAll` и `observeFolders()` не меняются.
- D3. `FolderPlacement(folderId, parentId, index)` и `List<FolderTreeNode>.withPlacement(p)` в `domain/model`; «структура» дерева —
  последовательность `(id, parentId)`.
- D4. `planFolderPositions` (чистая, `domain/usecase`), `ReorderFolderUseCase` (проверки уровня, родителя, `index`; no-op без записи),
  `FolderRepository.placeFolder(id, parentId, positions)` — одна транзакция, один `requestSync`.
- D5. Синк: `position` в `pushPendingFolders`; в `mergeRemoteFolders` — `remoteFolder.position ?: local?.position`.
  `firestore.rules` не меняются, тест в `firestore-rules-tests/rules.test.js`.
- D6. UI: `ColumnScope.DrawerFolderList` в `ui/notes/components/DrawerFolderList.kt`, плоский список с `key(folder.id)`, `LookaheadScope` +
  `animateBounds` (`TesseraMotion.smoothSpring()`), перетаскиваемый блок — `graphicsLayer` от lookahead-позиции.
  Слоты — чистые функции `ui/notes/components/FolderDragSlots.kt`.
- D7. Жест: инварианты спеки (п. 6–7 «Жест») — гейт, механизм (`PointerEventPass.Initial` после срабатывания) — предложение.
  Не держит инвариант — отчёт оркестратору; жесты `TesseraDrawerShell` роль не меняет. Виброотклик `HapticFeedbackType.LongPress`,
  как в `TesseraNoteCard`.
- D8. Подъём: масштаб 1 → 1.03 вокруг центра блока, `tesseraShadow(TesseraElevation.LevelN, shape пилюли)`, фон `surfaceContainerHigh`
  (выбранная — `secondaryContainer`), пружина `TesseraMotion.snappySpring()`; посадка — `snappySpring()`, раздвигание — `smoothSpring()`.
  Пилюля Tessera — `RoundedCornerShape(24.dp)` в `DrawerFolderRow`; пилюля classic — через параметры D13.
- D9. ViewModel — единственный владелец оптимистичного порядка: `MutableStateFlow` (очередь `List<FolderPlacement>` + `reorderTick: Int`),
  `Channel` с одним потребителем, снятие (no-op сразу; после записи свежее `observeFolderTree().first()` — не применено → снять;
  иначе на эмиссии базы, где применено), ошибка очищает очередь и сбрасывает ожидающие броски, снекбара нет.
  Секция держит превью после отпускания до `reorderTick` больше запомненного.
  `ReorderFolderUseCase` возвращает `Result<Unit>` и не отличает no-op от записи: no-op ViewModel определяет сама — дерево
  (база с предыдущими размещениями) `.withPlacement(p)` по структуре равно ему же → снять сразу (ревью Chunk 1, 2026-12-04).
  `moveFolder`, `onMoveFolder`, инъекция `MoveFolderUseCase` в ViewModel удаляются; `onReorderFolder` по цепочке
  `NotesNavGraph` → `NotesListScreen` → `TesseraNotesDrawer` → `DrawerFolderList`.
- D13. `TesseraDrawerItem` (`core/ui/tessera/TesseraDrawerShell.kt`) — новые последние параметры, решил оркестратор 2026-12-04:
  ```kotlin
  containerColor: Color? = null,
  pillModifier: Modifier = Modifier,
  ```
  classic: `NavigationDrawerItem(modifier = modifier.testTag(...).padding(start = indent).padding(ItemPadding).then(pillModifier),
  colors = if (containerColor != null) NavigationDrawerItemDefaults.colors(unselectedContainerColor = containerColor) else NavigationDrawerItemDefaults.colors(), …)`;
  Tessera: `pillModifier` сразу после `padding(start = indent)`, фон невыбранной — `containerColor ?: Color.Transparent`.
  При дефолтах вид пикселем не меняется.
- D14. Устройство QA: `emulator-5580` занят командой `table-cell-formatting` (их план D7), телефон — пользователя, `emulator-5570` — WinScore.
  QA поднимает свободный AVD `Small_Phone` (API 36, 720×1280 @320dpi, аппаратная клавиатура) на порту `5584`:
  `emulator -avd Small_Phone -port 5584 -no-window -no-snapshot-save`, и пинит каждый вызов `ANDROID_SERIAL=emulator-5584`.
  `MC3927_QA` (WinScore) и `Pixel_9_Pro` (5580, table-cell) не трогать. Решил оркестратор, 2026-12-04.
- D10. Доступность: `customActions` «Переместить вверх/вниз» по соседнему слоту.
- D11. Новых зависимостей нет. `libs.versions.toml`, `build.gradle.kts`, манифест не трогаем.
- D12. Фейки `FolderRepository` в тестах ui-пакетов (`NotesListViewModelTest.FolderRepoStub`, `NoteEditorViewModelTest.FakeFolderRepository`)
  получают `placeFolder` в срезе `data`, иначе тесты не компилируются. Разрешено `data` — только этот override (решил оркестратор, 2026-12-04).

## 4. Реестр компонентов

| Элемент | Поиск (codebase-memory) | Решение | Роль |
| --- | --- | --- | --- |
| Строка папки, скин Tessera | `DrawerFolderRow` (`ui/notes/components/TesseraNotesDrawer.kt:181`) | переносим в `DrawerFolderList.kt` без изменения вида, добавляем модификатор жеста и подъёма | feature |
| Строка папки, скин classic | `TesseraDrawerItem` (`core/ui/tessera/TesseraDrawerShell.kt:135`) → `NavigationDrawerItem`; переданный `modifier` лежит снаружи `ItemPadding` | расширяем необязательными параметрами с прежним дефолтом, чтобы фон, тень и масштаб подъёма легли на пилюлю, а не на область с отступом | ui |
| Меню «⋮» | `FolderActionsMenu` (`TesseraNotesDrawer.kt:282`) | переносим без изменений | feature |
| Тень подъёма | `tesseraShadow`, `TesseraElevation` (`core/ui/theme/Elevation.kt`) | берём | feature, ui |
| Виброотклик | `HapticFeedbackType.LongPress` в `TesseraNoteCard`, `TesseraChipRow` | тот же вызов | feature |
| Перетаскивание и анимация мест | `detectDragGesturesAfterLongPress`, `animateBounds`, `LookaheadScope`, `reorder` — в `app/src/main` нет | новый код в `DrawerFolderList.kt` + `FolderDragSlots.kt`; общий компонент не заводим (одно место) | feature |
| Пружины | `TesseraMotion.smoothSpring/snappySpring` (`core/ui/theme/Motion.kt`) | берём | feature |

Новых общих компонентов `Tessera*` нет. `TesseraDrawerItem` меняется только необязательными параметрами.

## 5. Срезы

### Chunk 1 — data: позиция, бросок, синк

Зона: `domain/**`, `data/**`, `core/di/**`, `app/schemas/**`, `firestore-rules-tests/**`, `app/src/test/java/app/tessera/{domain,data}/**`,
`app/src/test/java/app/tessera/test/fakes/**`; плюс override `placeFolder` в двух фейках ui-тестов (D12).

- [x] D1: поле, миграция 9 → 10, схема 10.json, `Migration9To10Test`.
- [x] D2: `inDisplayOrder`, `observeFolderTree` через неё; тест: позиции, хвост по алфавиту, `observeFolders` алфавитный.
- [x] D3: `FolderPlacement`, `withPlacement`, структура дерева (`displayStructure()`); тесты по спеке. Всё в `domain/model/FolderOrdering.kt`.
- [x] D4: `planFolderPositions` (`domain/usecase/FolderPositions.kt`), `ReorderFolderUseCase`, `placeFolder` (DAO `@Transaction place`),
      все фейки.
- [x] D5: push/merge с `position`; merge оставляет локальную позицию только при том же `parentId` (ревью); `rules.test.js` — свой describe.
- [x] Все места создания и копирования папок передают `position`. `FolderDao.observeAll` — `ORDER BY name COLLATE NOCASE, id`.
- [x] Комментариев в коде нет.

Принято оркестратором: компиляция main/unitTest/androidTest; `testDebugUnitTest` domain + data + ViewModel-тесты — 464/0, 48 классов.
Ревью: блокеров 0, заметно 1, мелочей 4 — все исправлены (тест без реальных часов, точность в ветке хвоста, describe папок,
ассерт по позициям, позиция при смене родителя в merge): domain + data 404/0, rules 38/38 (числа роли; перепрогон — при приёмке Chunk 3).

Готово, когда: `gw.sh :app:compileDebugKotlin :app:compileDebugUnitTestKotlin :app:compileDebugAndroidTestKotlin`;
`gw.sh :app:testDebugUnitTest --tests 'app.tessera.domain.*' --tests 'app.tessera.data.*'` — числа;
`cd firestore-rules-tests && npm test` — числа.

### Chunk 2 — ui: подъём на пилюле classic

Зона: `core/ui/**` и его тесты.

- [x] `TesseraDrawerItem`: параметры D13 ровно с этой сигнатурой. При дефолтах вид пикселем не меняется.
- [x] Тест (Robolectric) в `app/src/test/java/app/tessera/core/ui/tessera/`: в classic `containerColor` красит пилюлю
      (не область с `ItemPadding`), `pillModifier` получает размер пилюли. Итог: `ClassicDrawerItemPillTest` (3).
- [x] Комментариев в коде нет.

Принято оркестратором: verify ящика + `core.ui.tessera` — 144/0, 23 класса (база 141 + 3 новых), golden не менялись.
Заметка роли: вертикальный `ItemPadding` в classic равен 0, отступ только горизонтальный.

Готово, когда: `gw.sh :app:compileDebugKotlin`; `gw.sh :app:verifyRoborazziDebug --tests 'app.tessera.core.ui.tessera.*' --tests 'app.tessera.ui.notes.ClassicDrawerScreenshotTest'` — без изменений.

### Chunk 3 — feature: ViewModel, связка, слоты, строки

Зона: `ui/**`, `res/**`, тесты `app/src/test/java/app/tessera/ui/**`.

- [x] `FolderDragSlots.kt` (чистые): допустимые слоты, слот по центру блока и высотам, соседний слот; тест `FolderDragSlotsTest` (13).
- [x] D9: `reorderFolder`, очередь + `reorderTick` в одном `MutableStateFlow`, `Channel` с одним потребителем, снятие по спеке,
      ошибка — очистка очереди и сброс ожидающих; удалить `moveFolder`/`onMoveFolder`/инъекцию (в тесте — аргумент `moveFolderUseCase = …`);
      `NotesListViewModelTest`: оптимистично + тик, два броска подряд, снятие (no-op, свежее дерево без размещения, эмиссия с применённым),
      ошибка откатывает и сбрасывает ожидающие.
- [x] `onReorderFolder` по цепочке до `TesseraNotesDrawer` (пока без жеста — параметр доходит до места вызова секции).
- [x] Строки `folders_move_up`, `folders_move_down` в `values` и `values-ru`.
- [x] Комментариев в коде нет.

Готово, когда: `gw.sh :app:compileDebugKotlin`; `gw.sh :app:testDebugUnitTest --tests 'app.tessera.ui.notes.*'` — числа.

Принято оркестратором: компиляция main/unitTest/androidTest; domain + data + `ui.notes.*` + `NoteEditorViewModelTest` — 623/0, 67 классов
(включает правки ревью Chunk 1). Роль: `ui.notes.*` 171/0; мутация «без условий снятия» роняет 3 из 22 тестов ViewModel.
Ревью Chunk 3: блокеров 0, заметно 1, мелочей 1 — в очереди к feature после Chunk 4:
- [x] тесты на `dropAt(awaitingBase.size)` при непустом `awaitingBase` и на повторную проверку `latestBase?.let(::releaseSettled)`
      (каждый краснеет при поломке своей строки) — мутации роли: `dropAt(0)` и удаление строки роняют по одному своему тесту;
- [x] в `combine` сначала `releaseSettled(base)`, потом дерево по `optimisticOrder.value` и его тик.

### Chunk 4 — feature: секция, жест, анимации

Зона та же.

- [x] `ColumnScope.DrawerFolderList` (D6, D8, D10), `TesseraNotesDrawer` вызывает её; `DrawerFolderRow`/`FolderActionsMenu` переехали без изменения вида.
      Отклонение роли (принято): строки в своей `Column` внутри `LookaheadScope`, покой не изменился (golden зелёные).
- [x] Жест (D7): долгое нажатие → подъём; ведение с раздвиганием; посадка; no-op; отмена без записи; дерево поменялось посреди жеста;
      исчезла папка → отмена; цвет иконки подпапки анимирован.
- [x] Удержание превью после отпускания — до `reorderTick` больше запомненного (D9).
- [x] Тесты Robolectric с остановленными часами: ранний кадр подъёма (масштаб > 1 и не конечный), промежуточный кадр раздвигания,
      посадка; use case падает сразу → исходный порядок.
- [x] Тесты жеста в обоих скинах: тап открывает; долгое без движения не открывает; долгое на «⋮» не открывает меню и начинает перенос;
      горизонталь во время переноса не закрывает ящик; `customActions` переставляют.
- [x] Комментариев в коде нет.

Принято оркестратором (2026-12-04): компиляция main/unitTest/androidTest; domain + data + `ui.notes.*` + `core.ui.*` — 810/0, 107 классов
(`DrawerFolderListTest` 26, `FolderLiftSnapshotTest` 4); verify `ClassicDrawerScreenshotTest` + `AppearanceScreenshotTest` +
`NotesListScreenshotTest` — 37/0, `ClassicShowcaseScreenshotTest` + `AppearanceShowcaseScreenshotTest` — 26/0; golden не тронуты.
Мутация роли: без `consume()` в Initial падают 4 теста жеста. Скрины подъёма — `app/build/folder-lift/*.png`.
Замечание оркестратора в очередь к правкам: тень подъёма берёт `TesseraBrandLight/Dark` в пакете `ui` (дубль `tesseraShadow`).
Ревью Chunk 4 (копия `a22c1a10`): блокеров 0, заметно 3, мелочей 3 — все подтверждены оркестратором по коду, в пачке правок
`msg-feature-5.md` вместе с правками Chunk 3:
- [x] отмена указателя (ACTION_CANCEL приходит как поглощённый up) → `cancel()` без записи, тест в обоих скинах;
- [x] анимируемая тень в `core/ui/theme/Elevation.kt`, из `ui` уходят `TesseraBrand*` (разовое расширение зоны feature — решил
      оркестратор, 2026-12-04: одна новая функция, существующие тени не меняются; так короче, чем отдельный заход роли ui);
- [x] тест посадки меряет центр и `release < mid < landed`;
- [x] `FolderLiftSnapshotTest` → Roborazzi `captureRoboImage`, golden пишет оркестратор (решил оркестратор: вид подъёма охраняет verify);
- [x] долгое нажатие во время посадки не открывает папку;
- [x] `FolderPillShape` — один источник формы клипа и тени.

Правки приняты оркестратором (2026-12-04): компиляция x3; domain + data + `ui.notes.*` + `core.ui.*` — 816/0, 107 классов
(`NotesListViewModelTest` 24, `DrawerFolderListTest` 30); verify трёх классов ящика + `ClassicShowcaseScreenshotTest` — 61/0.
Мутации роли (5) — каждая роняет свои тесты, код возвращён. Golden `FolderLiftSnapshotTest` записал оркестратор
(`recordRoborazziDebug --tests '…FolderLiftSnapshotTest'`, 4/0) после просмотра 4 кадров: `app/src/test/screenshots/ui/notes/folder_lift_{classic,tessera}_{light,dark}.png`.

Готово, когда: `gw.sh :app:compileDebugKotlin`; `gw.sh :app:testDebugUnitTest --tests 'app.tessera.ui.notes.*'` — числа;
`gw.sh :app:verifyRoborazziDebug --tests 'app.tessera.ui.notes.ClassicDrawerScreenshotTest' --tests 'app.tessera.ui.notes.AppearanceScreenshotTest' --tests 'app.tessera.ui.notes.NotesListScreenshotTest'` — зелёный.

### Chunk QA — qa (шаг 7)

- [x] On-device тесты по инвариантам (`app/src/androidTest`): перенос корневой с подпапками, подпапки в пустую папку, порядок после
      перезапуска процесса, тап/долгое без движения/«⋮», оба скина. — `FolderReorderTesseraAppTest` 5/0, `FolderReorderClassicAppTest` 5/0.
- [x] Запись экрана (`screenrecord`) и раскадровка: промежуточные кадры подъёма, раздвигания, посадки — light и dark, оба скина.
      — `FolderReorderShotsTest` 8/0, `.claude/local/folder-reorder-ref/qa/storyboard-*.png` (просмотрены оркестратором).
- [x] Покой: ящик до/после правки не отличается — сверено с golden по структуре (шаг строк, отступы); пиксельной склейки с `master` нет.
- [x] Нагрузка: все палитры (16), шрифт ×1.3, офлайн → перезапуск — держится. Kill сразу после броска — см. решения ниже.
- [x] `docs/superpowers/qa/folder-reorder-design-diff.md`.

Решения оркестратора по находкам QA (2026-12-04):
- Kill через ≈0,15–0,5 с после броска теряет перенос (7 из 8 при kill через ≈70 мс; через 0,5–2 с — 4 из 4 сохранены). Принято как граница:
  запись идёт из `viewModelScope`, как все записи приложения; пользователь не убивает процесс за полсекунды после броска, система не
  убивает видимое приложение.
- Двухтонная стопка при неподвижном пальце (рябь `clickable` висит на взятой строке) — правится: `PressInteraction.Cancel` при старте
  переноса; разовое расширение зоны feature на `TesseraDrawerShell.kt` — необязательный `interactionSource` у `TesseraDrawerItem` с прежним
  дефолтом. Копия feature `094fb490`.
  - [x] рябь снимается при старте переноса, тест в обоих скинах, мутация. Роль: ui.notes + core.ui 414/0, verify 65/0; мутация
        «без cancelPress» роняет 2 из 32. Добавлен тестовый параметр `interactionSourceFor` у `DrawerFolderList` (дефолт — свой источник).
        Роль на время мутации держала `build/.gw.lock` и звала `./gradlew` напрямую — нарушение процесса без последствий (лок держался).
- Подпись соседа в промежутке 4dp между пилюлями блока (Tessera) — принято: доли секунды, следствие решения «подъём по строкам».
- Тень подъёма в dark почти не видна — принято: так же ведут себя все тени `tesseraShadow` в тёмной теме; подъём читается по фону.

### Финал — оркестратор (шаг 8)

- [x] Полный `testDebugUnitTest --rerun`, полный `verifyRoborazziDebug` (на `master` 10 красных golden Settings — старый долг).
      Итог (после финальных правок, 2026-12-05): unit 2208/0, 233 класса. verify 2208, упало 11: 10 golden Settings (старый долг) +
      `TesseraEditTextLinkTest.manyBareAddressesInAParagraphDoNotMakeATypedKeyExpensive` — тайминг под нагрузкой: класс отдельно 48/0.
- [x] Сам на устройстве: on-device тесты фичи и главный сценарий через adb. `connectedDebugAndroidTest` (3 класса QA) на emulator-5584 —
      18/0. Руками через adb на свежем APK: созданы Alpha (+ Kid), Bravo; Alpha с Kid перенесена ниже Bravo; кадр подъёма при неподвижном
      пальце — стопка однотонная (рябь снята); отпускание без сдвига при ×10 — подъём гаснет постепенно, папка не открылась; Kid
      перенесена в пустую Bravo; после `force-stop` порядок Bravo, Kid, Alpha на месте. По совету advisor — удержание строки в Tessera dark,
      classic light и dark: стопка однотонная; удержание «⋮» — круг нажатия на самой кнопке (нит, принят). Кадры —
      `.claude/local/folder-reorder-ref/final/`.
- [x] Финальное ревью новой сессией (`6562ddbe`): блокеров 0, заметно 1, мелочей 2 — подтверждены оркестратором, в правках
      (`msg-feature-7.md`, копия feature `970ce864`):
  - [x] подъём гаснет пружиной при отпускании/отмене без сдвига (один `Animatable` подъёма, `reset()` после посадки и угасания);
        тест `releaseInPlace_*`, мутация «без угасания» роняет 2 из 34;
  - [x] `TesseraDrawerItem` в ветке Tessera принимает `interactionSource`;
  - [x] `folderRowTop` — один расчёт верха строки для слота и цели посадки (+ тест в `FolderDragSlotsTest`).
  Роль: ui.notes + core.ui 417/0, verify пяти классов 65/0.
  Прерванный финальный прогон (до правок) остановлен оркестратором, полный прогон — после правок.
- [x] advisor, отчёт. Коммит — по команде.

## 6. Строки

| Ключ | en | ru |
| --- | --- | --- |
| `folders_move_up` | Move up | Переместить вверх |
| `folders_move_down` | Move down | Переместить вниз |

## 7. Открытые вопросы и кандидаты на уборку

- Кандидат: ящик не прокручивается (простая `Column`), нижние папки обрезаются; автопрокрутки при переносе нет.
- Кандидат: `MoveFolderUseCase`, `wouldCreateCycle`, `wouldExceedMaxDepth` используют только их тесты.
- Кандидат: `NotesListEvent.ShowSnackbar` принимает сырые строки (`shareNote` шлёт английские тексты).
- Mac-клиент: алфавитный порядок, поле `position` затирает при правке папки.
