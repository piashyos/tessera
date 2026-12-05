# Back из раздела и фильтры поиска только внутри поиска — план

> Исполняет команда сессий `/feature-team` (оркестратор + роли `feature`, `review`, `qa`). Чекбоксы `- [ ]` отмечает оркестратор при приёмке, с числами.

**Цель.** Back из корзины, архива, «Общих», «Закреплённых» или папки ведёт во «Все заметки». Фильтры, выбранные в поиске,
действуют только пока поиск открыт.

**Архитектура.** Один слой `ui`: `NotesListViewModel` (исходная точка поиска), `NotesListScreen` (новый `BackHandler`
раздела, выход из поиска на пути дроуэра), `NotesNavGraph` (связка и `guardLeave`). Без Room, Firestore, строк и новых
компонентов.

**Стек.** Kotlin, Compose (`androidx.activity.compose.BackHandler`), JUnit5 + Turbine, Robolectric compose-тесты.

Worktree: `/Users/vorislove/.config/superpowers/worktrees/notes/list-back-and-search-scope`, ветка
`feature/list-back-and-search-scope`, база `master` `d8e45f7`.

---

## 1. Источники

- Спека: `docs/superpowers/specs/2026-12-04-list-back-and-search-scope-design.md` (B1–B6, S1–S7, O1–O8).
- Макет: кадров нет и не нужно — видимых элементов фича не добавляет. Визуальная проверка: Roborazzi списка, поиска и
  дроуэра не меняется.
- Видео и скрины пользователя: нет.

## 2. Спека против макета, как делаем

| Расхождение | Решение |
| --- | --- |
| — | Макета нет. Поведение — из спеки, решения O1–O8 в спеке (решил оркестратор, 2026-12-04) |

## 3. Решения D1…Dn

- **D1. Исходная точка поиска — приватное поле ViewModel**, не `StateFlow`: экран её не показывает.
  `private data class SearchOrigin(val section: Section, val tags: Set<String>)`,
  `private data class Section(folderId, archive, trash, shared, pinned)`, плюс приватные `currentSection()` и
  `applySection(Section)`, которые пишут пять существующих `MutableStateFlow`.
- **D2. Публичное API ViewModel:**
  - `expandSearch()` — запоминает точку, только если `!searchExpanded.value`;
  - `collapseSearch()` — выход с возвратом раздела (S2);
  - `leaveSearch()` — выход без возврата раздела (S4);
  - `collapseSearchChangesSection(): Boolean` — точка есть и её раздел ≠ текущему (S6).

  Общая часть — приватная `endSearch()`. Она стирает точку и ставит `searchExpanded = false`, `query = ""`,
  `datePeriod = All`. Если точка была, ещё возвращает теги и вызывает `exitSelectionMode()`.
  `show{Archived,Trash,Shared,Pinned}Notes()` вместо своих трёх строк сброса поиска зовут `endSearch()` и ставят свой
  раздел. `showAllNotes()` и `selectFolder()` не меняются: их зовёт пикер папки внутри поиска.
- **D3. `deleteFolder(id)`** заменяет папку точки на `null`, если она совпадает с `id` (S3).
- **D4. Экран.**
  - `val inSection = isTrashView || isArchiveView || isSharedView || isPinnedView || selectedFolderId != null`;
    `classicRootSection` переписывается как `classic && !inSection`.
  - Новый безусловный `BackHandler` стоит до строки `BackHandler(enabled = selectionMode)` и до `TesseraNotesDrawer`:
    `enabled = inSection && !state.searchExpanded && !selectionMode && openedNoteId == null`. Тело читает
    `drawerState` в момент вызова: `currentValue == Closed && targetValue == Closed` → `onShowAllNotes()`, иначе
    `scope.launch { drawerState.close() }` (спека B3/O9, правка после финального ревью 2026-12-04).
- **D5. Экран, дроуэр.** Новый параметр `onLeaveSearch: () -> Unit = {}`. Лямбды `onSystemSelect` и `onFolderSelect`:
  при `state.searchExpanded` сначала прячут клавиатуру, снимают фокус и зовут `onLeaveSearch()`, затем, как сейчас,
  действие пункта и закрытие дроуэра.
- **D6. Навграф** (`NotesListPane`):
  - `onCollapseSearch = { if (viewModel.collapseSearchChangesSection()) host.guardLeave(viewModel::collapseSearch) else viewModel.collapseSearch() }`;
  - `onLeaveSearch = viewModel::leaveSearch`;
  - `listHandlesBack` не трогаем.
- **D7. Схема Room, Firestore, синк, офлайн** — не затрагиваются.

## 4. Реестр компонентов

| Элемент | Поиск в codebase-memory | Решение | Роль |
| --- | --- | --- | --- |
| Обработка back в списке | `search_code BackHandler`: `NotesListScreen.kt:374/382`, `EditorEntry.kt:108`, `TesseraPopup.kt:250` | берём `BackHandler` из `androidx.activity.compose`, как соседи | feature |
| Дроуэр | `TesseraNotesDrawer`, `TesseraDrawerShell` (`ModalDrawerSheet(drawerState)`) | не меняем; правка только в лямбдах вызова на экране | feature |
| Новые компоненты `Tessera*` | — | нет | — |

## 5. Срезы

Пишущая роль одна — `feature` (`--model sonnet`). Зона: `app/src/main/java/app/tessera/ui/notes/**`,
`app/src/main/java/app/tessera/ui/navigation/**`, их тесты в `app/src/test/java/app/tessera/ui/**`.
Оба чанка — одна сессия подряд, отчёт один, с разбивкой по чанкам.

### Chunk 1 (feature): исходная точка поиска во ViewModel

**Файлы:** `ui/notes/NotesListViewModel.kt`, тест `app/src/test/java/app/tessera/ui/notes/NotesListViewModelTest.kt`.

- [x] Тесты (сначала красные, потом зелёные), в `NotesListViewModelTest` — 26/0 (+12 новых), на фейках файла:
  - поиск из «Всех заметок», в поиске тег, период и папка B → `collapseSearch()`: раздел «Все заметки», теги пустые,
    период `All`, список без фильтра;
  - поиск из папки A, в поиске папка B → после `collapseSearch()` снова A;
  - поиск из корзины, в поиске папка B (`selectFolder`) → после `collapseSearch()` снова корзина;
  - тег чипами до поиска, в поиске другой тег → после `collapseSearch()` тег чипов;
  - выделение во время поиска → после `collapseSearch()` выделения нет;
  - повторный `expandSearch()` при открытом поиске не перезаписывает точку;
  - папку точки удалили (`deleteFolder`) при открытом поиске → после `collapseSearch()` «Все заметки»;
  - `leaveSearch()` и `showTrashNotes()` при открытом поиске: теги возвращены, выделение снято, поиск закрыт;
    `leaveSearch()` раздел не трогает, `showTrashNotes()` ставит корзину;
  - без открытого поиска: `showTrashNotes()` и `collapseSearch()` не трогают теги чипов;
  - `collapseSearchChangesSection()`: `true`, если в поиске сменили папку; `false`, если раздел тот же или поиска нет;
  - S7: `collapseSearch()`, затем `showAllNotes()` / `selectFolder(A)` — без фильтров поиска.
- [x] Реализация по D1–D3. Принято 2026-12-04: дифф сверен с D1–D3.
- [x] `gw.sh :app:compileDebugKotlin` и `gw.sh :app:testDebugUnitTest --tests 'app.tessera.ui.notes.NotesListViewModelTest'` — 26/0.

**Готово, когда:** все тесты класса зелёные (числа `>> gw`), старые тесты класса не тронуты.

### Chunk 2 (feature): back раздела, дроуэр поверх поиска, навграф

**Файлы:** `ui/notes/NotesListScreen.kt`, `ui/navigation/NotesNavGraph.kt`, новый тест
`app/src/test/java/app/tessera/ui/notes/NotesListSectionBackTest.kt` (Robolectric, образец — `ClassicNotesListTest`:
`createAndroidComposeRule<ComponentActivity>`, `@Config(sdk = [34], …)`, back — как в
`theKeyboardIsHiddenWhenSearchIsLeftWithBack`).

- [x] Тесты. Каждый — в дизайне Tessera и в classic (`NotesListSectionBackTest.kt`: Tessera 10/0, Classic 10/0; страховка — с выключенным обработчиком 2 падения) (`LocalClassicMaterial`):
  - корзина, архив, «Общие», «Закреплённые», папка, и `Content`, и `Empty` → back вызывает `onShowAllNotes` один раз;
  - «Все заметки» → `onShowAllNotes` не вызывается, back уходит дальше (обработчик-ловушка под экраном или
    `onBackPressedDispatcher.hasEnabledCallbacks()`);
  - поиск открыт в папке → `onCollapseSearch`, не `onShowAllNotes`;
  - выделение в папке → `onExitSelectionMode`, не `onShowAllNotes`;
  - поиск и выделение одновременно → `onCollapseSearch`;
  - дроуэр открыт в папке (`drawerState` передаётся параметром) → дроуэр закрыт, `onShowAllNotes` не вызывается;
  - `openedNoteId != null` в папке → `onShowAllNotes` не вызывается (ловушка);
  - поиск открыт, в дроуэре тап по папке / «Корзине» → порядок вызовов `onLeaveSearch`, затем `onSelectFolder` /
    `onShowTrash`; `onCollapseSearch` не вызывается.
- [x] Реализация по D4–D6. Принято: дифф сверен.
- [x] `gw.sh :app:compileDebugKotlin`;
  `gw.sh :app:testDebugUnitTest --tests 'app.tessera.ui.notes.*' --tests 'app.tessera.ui.navigation.*'` — числа;
  `gw.sh :app:verifyRoborazziDebug --tests 'app.tessera.ui.notes.*'` — зелёный (визуально ничего не меняется).

**Готово, когда:** новые и старые тесты пакетов зелёные, Roborazzi пакета `ui.notes` зелёный без новых golden.
  Оркестратор: unit `ui.notes.*` + `ui.navigation.*` 218/0 (28 классов); verify `ui.notes.*` `--rerun` 182/0, golden не изменились.

### Приёмка оркестратором (после отчёта feature)

- [x] Дифф: `NotesListViewModel` (D1–D3), место и `enabled` нового `BackHandler`, лямбды дроуэра, навграф.
- [x] Сам: `compileDebugKotlin`, тесты пакетов 218/0, `verifyRoborazziDebug --tests 'app.tessera.ui.notes.*'` 182/0.
- [x] Сессия `review` по гейтам 1, 2, 4 (гейт 3 — визуал — не применим, только отсутствие изменений Roborazzi). Блокеров нет; 2 мелочи в тестах закрыты (+попап уровня 0, +стирание точки; ui.notes 184/0, страховки роняют ровно новые тесты).

### Chunk 4 (feature): уборка по апруву пользователя (2026-12-05)

Пользователь 2026-12-05 на список кандидатов из раздела 8: «убери». Два шага, прогон после каждого.

Шаг 1 — без смены поведения:
- [x] `Icons.Rounded.DriveFileMove` → `Icons.AutoMirrored.Rounded.DriveFileMove` в `NotesListScreen.kt` и
  `components/SelectionFloatingToolbar.kt`; golden не меняются.
- [x] `show{Archived,Trash,Shared,Pinned}Notes`, `showAllNotes`, `selectFolder` — через `applySection(Section(...))`
  (у `Section` дефолты: папка `null`, флаги `false`). `endSearch()` — только у четырёх `show*`: `selectFolder` зовёт пикер
  папки в поиске, `showAllNotes` поиск не трогал. `applySection` не проходит через состояние с двумя флагами
  раздела сразу (сначала гасит, потом ставит).
- [x] Приватный `FakeUserPreferences` в `NotesListViewModelTest` → общий `app.tessera.test.fakes.FakeUserPreferences`.
  `test/fakes/**` не правится. Дубли Sync/Auth/Notes-фейков в тестах Settings и Editor не трогаем — вне «экрана списка».
- [x] Гейт: ui.notes 186/0, ни один ассерт не изменён (общий фейк отличается только `serifOff`).

Шаг 2 — O10, back во «Всех заметках» при открывающемся дроуэре закрывает дроуэр:
- [x] Красный тест в `NotesListSectionBackContract` (Tessera и classic), остановленные часы, «Все заметки»: `trapped == 1` до правки.
- [x] Тест-страховка: дроуэр открыт и закрыт до конца, затем back во «Всех заметках» → `trapped == 1` (приложение уходит).
- [x] Правка: `enabled` обработчика раздела — `(inSection || drawerState.targetValue == DrawerValue.Open) && …`;
  чтение `targetValue` — в маленьком приватном composable вокруг `BackHandler`, чтобы не перекомпоновывать весь экран.
- [x] Зелёный: красный 28/2 → класс 28/0, ui.notes 190/0 (приватный `SectionBackHandler`).

Приёмка оркестратором:
- [x] Дифф; `compileDebugKotlin`; `verifyRoborazziDebug --tests 'app.tessera.ui.notes.*' --rerun` — 190/0 (21 класс), golden те же.
- [ ] Новая сессия `review` по инкрементальному диффу Chunk 4 и 5 (одна, после Chunk 5).
- [ ] Полный unit `--rerun`, полный verify, устройство — один раз после Chunk 5.

### Chunk 5 (feature): отдельное состояние поиска и теги по разделу (S1–S11, O16–O21; ответы пользователя 2026-12-05)

Заменяет снимок точки (O3) — по спеке, раздел «Фильтры поиска». TDD: тесты ViewModel и экрана на текущем коде (красные
там, где поведение меняется), потом правка, потом зелёный.
- [x] ViewModel: папка поиска и теги поиска; `setSearchFolder`; `setSingleTagFilter` пишет теги поиска; `expandSearch`
  очищает поля поиска; `collapseSearch` по S7 — единственный выход; снимок (`searchOrigin`, `SearchOrigin`, возврат в
  `endSearch`, `collapseSearchChangesSection`, `leaveSearch`) удалён; `show*` поиск не трогают.
- [x] Источник по S4 (охват поиска с момента входа); ключ источника (вид, папка, теги-фильтр) едет в `NotesSource`, флаги
  `isXView` и фильтр тегов — из ключа (S5).
- [x] Чистая функция «есть ввод» (S3, `isNotBlank`) рядом с `NotesListState`; экран читает её для `showResults`.
- [x] Состояние: раздел списка — nullable-поле + вычисляемое свойство (S5); поля папки и тегов поиска.
- [x] Экран: значения фильтров и пикер тега — поля поиска; пикер папки → `onSetSearchFolder`; `inSection`,
  `classicRootSection`, заголовок, подсветка дроуэра — раздел списка; `leaveSearchForDrawer` → путь закрытия поиска (S8);
  параметр `onLeaveSearch` удалён; `resultsContent` — колбэки по виду, как основной список (O20).
- [x] Навграф: `onCollapseSearch = viewModel::collapseSearch`, `onSetSearchFolder = viewModel::setSearchFolder`.
- [x] S9: цель каждого вызова; смена раздела списка снимает теги списка и выделение (O14, O21); `deleteFolder` по S9; `setSearchFolder` снимает выделение (S6).
- [x] Отчёт: каждый тест ViewModel ветки — оставлен / переписан (пункт S) / удалён (удалена внутренность); каждый
  изменённый ассерт экранных тестов — с пунктом S.
- [x] Гейт: роль — красный 30 из 84 → зелёный `ui.notes.*` + `ui.navigation.*` 250/0; оркестратор — `ui.navigation.*` `--rerun` 36/0, verify `ui.notes.*` `--rerun` 214/0, `app/src/test/screenshots` без изменений. Было: `verifyRoborazziDebug --tests 'app.tessera.ui.notes.*'` — golden те же
  (фикстуры поиска могут получить новые поля). `SectionBackAppTest` не правится.

### Chunk 6 (qa): устройство после Chunk 4–5

- [x] Весь `SectionBackAppTest` без правок файла — 10/0 на APK, собранном после остановки feature (qa 2026-12-05, md5 файла тот же, APK 11:39:46, прод-файлы сверены `cmp` со снимком до сборки).
- [x] `SearchScopeAppTest` 9/0 (+ `SectionBackHarness.kt`); красные прогоны до него — харнесс (проверка «нет #urgent», заголовок под дроуэром, «POPULAR TAGS» заглавными) и обрыв эмулятора чужой командой. Новый instrumented-класс: S2 (поиск из папки с чипом тега открывается чистым, закрытие — снова папка и чип; Tessera
  и classic), S4/O17/O20 (поиск из корзины с папкой — у карточек обычные действия, не «удалить навсегда»; без папки — действия корзины), O21 (выделение + дроуэр → корзина — выделение снято), S9 (чип + дроуэр в
  другой раздел — чип снят; тот же раздел — чип остался; back во «Все заметки» — чип снят).
- [x] Руками: classic, поиск из папки — открытие, ввод первого символа и закрытие на записи экрана; две панели — T1, T3–T5
  повторно, T2 и S10 (заметка из результатов остаётся после закрытия поиска). Итог: M9, T1–T5, T2/S10 ok; O10 ok с
  оговоркой (back пришёл до первого кадра анимации). Р1 — под проявлением оверлея список меняется не раньше конца
  проявления (в безопасную сторону) → уточнение O19. Н4 — пустой оверлей в первом кадре затухания при закрытии
  classic-поиска: синхронная очистка полей, так же на `d8e45f7` (`collapseSearch` чистит запрос и период) → кандидат на уборку.
- [x] Устройство — свой временный эмулятор, после — удалить; чужие эмуляторы не трогать. AVD `Tessera_LBSS` удалён; в
  12:21 все эмуляторы машины погасила сессия `notes-3a` по команде пользователя (подкачка), qa поднял свой заново.

### Chunk 7 (feature): лист заметки по виду при открытии (O22, находка финального ревью-2)

Запуск — после qa Chunk 6 (тот же worktree, qa собирает APK). Задача — `.claude/local/msg-feature-6.md`.
- [x] Красный Robolectric-тест в `NotesListSectionBackContract` (Tessera и classic): лист открыт при живом виде, вид стал
  корзиной — «Удалить» зовёт `onDeleteNote`; обратный случай — `onPermanentlyDelete` и `onRestoreNote`. Роль: 3 теста ×
  2 дизайна, красный 6/50 на коде до правки.
- [x] Правка в `NotesListScreen`: вид запоминается при долгом тапе (оба `onLongClickNote`), лист читает запомненный вид.
  `NoteSheetSource` + `openNoteSheet`; роль — класс 50/0, `ui.notes.*` 220/0; оркестратор — дифф, полный
  `compileDebugKotlin testDebugUnitTest --rerun` 2147/0 (227 классов).
- [x] Гейт: класс и `ui.notes.*` зелёные (числа); оркестратор — дифф, verify `ui.notes.*`; qa или оркестратор —
  `SearchScopeAppTest` (лист из корзины с папкой и без) на APK с правкой. Оркестратор: полный verify без новых падений
  (только 10 Settings-golden базы), `SectionBackAppTest` 10 + `SearchScopeAppTest` 9 = 19/0 на APK с правкой.

### Chunk 8 (feature): удаление выбранного навсегда — только показанные заметки корзины (O24, advisor после O22)

Задача — `.claude/local/msg-feature-7.md`. После O22 «Выбрать» в листе живой заметки переживает смену вида на корзину.
- [x] Красные тесты `NotesListViewModelTest`: живая непоказанная заметка в выделении корзины не удаляется навсегда;
  выделение {показанная удалённая, живая} — удаляется только первая; регресс — обычное удаление выбранных в корзине.
  Роль: красный 2/37 (регресс зелёный).
- [x] Правка только в `permanentlyDeleteSelected`: id из выделения ∩ заметки `state.value` (Content при `isTrashView`).
  Отступление роли: «лежит в корзине» — по виду источника, без `deletedAt` (фикстуры VM-тестов без `deletedAt`, источник
  корзины и так отдаёт только удалённые) — принято.
- [x] Гейт: роль — класс 37/0, `ui.notes.*` 223/0; оркестратор — дифф, полный `compileDebugKotlin testDebugUnitTest --rerun`
  2150/0 (227 классов). Устройство после O24 не перегонялось (правка только во VM, экран не тронут).

### Финал итерации 2 (оркестратор, 2026-12-05, после Chunk 4–7) — до Chunk 8

- [x] `gw.sh :app:compileDebugKotlin :app:testDebugUnitTest --rerun` — 2147/0, 227 классов.
- [x] `gw.sh :app:verifyRoborazziDebug` — 2147/10: все 10 — Settings-golden базы (`ClassicSettingsScreenshotTest` 4,
  `SettingsScreenshotTest` 6), golden ветки не менялись.
- [x] Сам на устройстве (временный AVD без окна, по очереди эмуляторов `/Users/vorislove/Documents/work/pet/notes/.claude/local/emulator-queue.md`,
  13:27–13:44, AVD удалён): `SectionBackAppTest` 10/0 + `SearchScopeAppTest` 9/0 одним прогоном; руками в гостевом
  режиме — корзина → жест от края → «Все заметки»; поиск открывается чистым («All», «—», «All time»); back закрывает
  поиск; back во «Всех заметках» → лаунчер. Скрины `orch/10–14`.
- [x] Финальное ревью-2 новой сессией — блокеров нет, 1 «заметно» → O22, Chunk 7.

### Перенос на `master` 08b906a (по команде пользователя «давай», 2026-12-05)

- [x] `master` ушёл вперёд (folder-reorder, fast-forward `d8e45f7` → `08b906a`). Незакоммиченные правки ветки сохранены
  (`git stash create` → ref `refs/backup/list-back-and-search-scope-wip`, патч и архив новых файлов в scratchpad
  оркестратора), ветка перемотана `--ff-only` на `08b906a`, правки наложены `git stash apply <commit>`.
- [x] Конфликты: `NotesListScreen` — параметры дроуэра (`reorderTick`, `onReorderFolder` из `master` +
  `selectedFolderId = listSection.folderId` из ветки); `PROGRESS.md` — строки обеих фич. VM, состояние, навграф и тест VM
  слились сами; изменения `master` во VM (перестановка папок, строки снекбара) с веткой не пересекаются.
- [x] После переноса: полный `compileDebugKotlin testDebugUnitTest --rerun` 2307/0 (235 классов); полный verify 2307/10
  (те же 10 Settings-golden); устройство (очередь эмуляторов, 17:06–17:42, AVD удалён) — `SectionBackAppTest` 10/0 +
  `SearchScopeAppTest` 9/0; руками — корзина → жест → «Все заметки», поиск чистый, back закрывает поиск, back → лаунчер.

## 6. Строки

Новых нет.

## 7. Чанк QA и финал

### Chunk 3 (qa): устройство

Устройство: `emulator-5580` (`Pixel_9_Pro`), если на нём не идёт чужая instrumentation. Иначе — свой `Small_Phone`:
`emulator -avd Small_Phone -port 5590 -no-window -no-snapshot-save`. Во всех командах `ANDROID_SERIAL` (подключён ещё
физический телефон).

- [x] Instrumented-тест `app/src/androidTest/java/app/tessera/ui/notes/SectionBackAppTest.kt` — 10/0 на чистом APK (на базе упали бы 9 из 10) в настоящем приложении
  (харнесс как в `AppearanceAppTest`), по инвариантам:
  - в каждом из пяти разделов back → «Все заметки» (заголовок и выделенный пункт дроуэра);
  - во «Всех заметках» back закрывает Activity (`isFinishing` или состояние `moveTaskToBack`);
  - в поиске тег и папка → закрыть поиск → тот же раздел, все заметки видны → дроуэр «Все заметки» и папка — без фильтра.
- [x] Руками через adb (22/22 жестов в разделах; Tessera/classic × light/dark): настоящий жест от левого края (`input swipe` от x=1) в каждом разделе, скрин до/после. Back после
  `HOME` и возврата. Light и dark.
- [x] Двухпанельный classic (все пункты ok): `wm size 2560x1600`, `wm density 320`, classic включён в «Оформлении». Проверить:
  - открыть заметку в папке, back закрывает заметку, второй back ведёт во «Все заметки»;
  - S6: поиск, в нём другая папка, открыть заметку, back закрывает поиск и заметку; без смены папки заметка остаётся;
  - S5: поиск, в нём папка B, дроуэр, тап по B — пользователь в B.
- [x] Отчёт: `docs/superpowers/qa/list-back-and-search-scope-device.md` (таблица «сценарий · ожидание · факт · скрин»),
  скрины в `.claude/local/list-back-and-search-scope-ref/qa/`. В конце вернуть `wm size/density reset`, тему.

### Финал (оркестратор)

- [x] `gw.sh :app:compileDebugKotlin :app:testDebugUnitTest --rerun` — 2113/0 (227 классов), после правки B3/O9.
- [x] `gw.sh :app:verifyRoborazziDebug` — 2113/11: 10 — базовые Settings-golden (`ClassicSettingsScreenshotTest` 4, `SettingsScreenshotTest` 6, долг базы из PROGRESS); 1 — `TesseraEditTextLinkTest.manyBareAddresses…` таймаут 60 с под нагрузкой (на базе 57 с; на ветке при load 24 — 48/0, 53,6 с).
- [x] Сам на устройстве: instrumented-тест фичи и главный сценарий через adb. `SectionBackAppTest` 10/0 на временном
  эмуляторе (Pixel 9 Pro, API 36), APK после правки B3/O9. Руками, Tessera light: Trash → edge back → All Notes;
  Trash → меню → сразу back → дроуэр закрыт, Trash, приложение на экране (через 200 мс после back дроуэр ещё открыт
  целиком: back, скорее всего, пришёл после конца анимации, так что окно открытия этим не проверено — его доказывает
  Robolectric-тест при остановленных часах, красный 24/2 → зелёный); открытый дроуэр → back закрывает только его;
  All Notes → back → лаунчер. Поиск на устройстве после B3/O9 — только 4 поисковых теста `SectionBackAppTest`;
  две панели (T1–T5 у qa) — на APK до B3/O9. Скрины — `.claude/local/list-back-and-search-scope-ref/orch/`.
  Наблюдение: один раз сразу после back при открытии дроуэра тап (288, 397) внутри границ «All Notes»
  `[192,369][828,424]` не сработал, дроуэр остался открыт. Три повтора той же последовательности (back через 120 мс
  после тапа меню → снова дроуэр → тап «All Notes») — 3/3 ок, записи `09-opening-back-run{1,2,3}.mp4`. Load average
  машины 45–56, запись экрана — 3–12 кадров за 5–12 с: back приходил уже после конца анимации. Не воспроизвелось.
  Временный AVD удалён.
- [x] Финальное ревью новой сессией `review` по всему диффу ветки — блокеров нет, 1 «заметно» (back при открывающемся дроуэре) исправлено: B3/O9, тест красный 24/2 → зелёный, ui.notes 186/0.
- [x] advisor, отчёт пользователю (2026-12-05).

## 8. Открытые вопросы и кандидаты на уборку

Ответы пользователя 2026-12-05 (дословно):
- при непустом запросе фильтр папки в поиске не применяется — «такое ок»;
- в корзине, архиве, «Общих», «Закреплённых» запрос поиска не фильтрует список — «ок»;
- поиск открывается уже с фильтром текущей папки и чипов списка — «тут поиск должен открываться чистым» → S2, Chunk 5;
- теги чипов сохраняются при смене раздела через дроуэр — «они не должны оставаться при переходе в другой раздел» → S9, Chunk 5.

Риски:
- `feature/folder-reorder` идёт параллельно и может трогать `NotesListViewModel` / дроуэр — конфликт при слиянии.

Кандидаты на уборку прошлой итерации — все четыре сделаны по апруву пользователя 2026-12-05 (Chunk 4; back во «Всех
заметках» при открывающемся дроуэре — O10).

Кандидаты на уборку (по апруву, в ветке не делались):
- Н4 (qa): при закрытии classic-поиска в первом кадре затухания оверлей уже пустой — `collapseSearch` чистит поля
  синхронно; так же на `d8e45f7` (запрос и период);
- существующие комментарии стали неточными (правило машины — не трогать): KDoc `setSingleTagFilter` в
  `NotesListViewModel` («Replaces the active tag filter…» — теперь пишет теги поиска) и комментарий про `tinted` над
  `notesFlow`; KDoc над `permanentlyDeleteSelected` («Permanently removes the selected notes…» — теперь только показанные
  заметки корзины, O24);
- остаток O22/O24: «Выбрать» в листе, пережившем смену вида на корзину, кладёт непоказанный живой id в выделение —
  панель покажет счётчик, «удалить навсегда» ничего не сделает; можно закрывать лист при расхождении вида;
- помощники `SectionBackAppTest` private, поэтому часть повторена в `SectionBackHarness.kt` — можно перевести
  `SectionBackAppTest` на общий харнесс (файл qa не правил по заданию).
