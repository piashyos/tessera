# План: уборка после перетаскивания папок

Спека: `docs/superpowers/specs/2026-12-05-folder-cleanup-design.md`.
Worktree `/Users/vorislove/.config/superpowers/worktrees/notes/folder-reorder`, ветка `feature/folder-reorder`.
Исполняет команда сессий (`feature-team`), оркестратор принимает каждый срез сам.

## 1. Источники

- Кандидаты на уборку — `plans/2026-12-04-folder-drag-reorder.md`, раздел 8.
- Макета нет: правки поведенческие. Видимое меняется в двух местах.
  - Подпапки в пикере сдвинуты на шаг ящика. Состояние без макета, скрин пользователю.
  - Ящик прокручивается. Вид в покое прежний.

## 2. Спека против макета

Макета нет — расхождений нет. Решения пользователя по уборке: «займись также кандидатами на уборку» (2026-12-05).

## 3. Решения

- D1. Удаление папки: её живые подпапки поднимаются в корень (`parentId = NULL, position = NULL`) в одной транзакции с tombstone.
  `observeFolders()` нормализует висячий `parentId`. Схема Room не меняется, миграции нет. Решил оркестратор, 2026-12-05.
- D2. Заметки удалённой папки — без изменений (в корзину), хотя диалог обещает обратное. Решает пользователь, в отчёт.
- D3. Прокрутка ящика — необязательный `contentScrollState` у `TesseraDrawerShell`, по умолчанию `null` (как сейчас).
  Правку шелла пишет `feature`.
- D4. Автопрокрутка — покадровый цикл в фазе `Dragging`. Прокрученное `scrollBy` добавляется к смещению драга.
- D5. Пикер получает папки в порядке дерева, подпапки с отступом 20dp, как в ящике.
- D6. `ShowSnackbar` несёт `@StringRes`. Успех — новая `notes_share_done`, ошибка — `share_failed_title`.
- D7. Firestore: формат документа не меняется, правила и их тесты не трогаем.

## 4. Реестр компонентов

| Элемент | Поиск (codebase-memory) | Решение | Роль |
| --- | --- | --- | --- |
| Прокрутка контента ящика | `TesseraDrawerShell`: вызовы — `TesseraNotesDrawer` и три теста | расширяем `TesseraDrawerShell` необязательным `contentScrollState: ScrollState? = null` | feature |
| Отступ подпапки в пикере | `FolderPickerRow` (private, `FolderPickerPopup.kt`); в ящике отступ `(indentLevel * 20).dp` | расширяем `FolderPickerRow` необязательным отступом, дефолт 0 | feature |
| Отмена нажатия «⋮» | `rememberPressCanceller` в `DrawerFolderList.kt` | берём существующий, второй источник на строку | feature |

Новых компонентов нет.

## 5. Срезы

### Chunk 1 — data: мёртвый код, подпапки удалённой папки

Шаги:
- [x] Удалить `MoveFolderUseCase`, `FolderValidation.kt`, `FolderRepository.moveFolder` с реализацией и `FolderDao.updateParent`.
- [x] Удалить `FolderValidationTest` и `MoveFolderUseCaseTest`.
- [x] Убрать `moveFolder` из фейков:
  - `test/fakes/FakeFolderRepository`;
  - `domain/usecase/FakeFolderRepo`;
  - `FakeFolderRepository` в `NoteEditorViewModelTest`;
  - `FolderRepoStub` и `ReorderFolderRepo` в `NotesListViewModelTest`.
- [x] Убрать `updateParent` из `SyncFakeFolderDao`.
- [x] `FolderDao`: транзакция «tombstone папки + её живые дети в корень» (`parentId = NULL, position = NULL, updatedAt, syncedAt = NULL`).
  `deleteFolder` зовёт её. Заметки — как сейчас.
- [x] `observeFolders()`: висячий `parentId` (родителя нет среди живых) → `parentId = null, position = null`.
- [x] Тесты на Room in-memory, по образцу `FolderRepositoryImplTest`:
  - удаление корневой с детьми: tombstone у неё; у детей `parentId`/`position` null, `syncedAt` null, `updatedAt` = ts;
  - дерево показывает детей корневыми, их заметки на месте;
  - живая папка с `parentId` на tombstone (сирота из прошлого или из синка) в `observeFolders()` и `observeFolderTree()` — корневая;
  - `ReorderFolderUseCase` двигает такую папку среди корневых.

Принято 2026-12-05 (сессия d3036469): `FolderDao.softDeleteWithSubfolders` + `liftSubfolders`, нормализация в `observeFolders()`; `--rerun` срез 467/0 (46 классов), androidTest компилируется, `app/schemas` без изменений.

Готово, когда:
- компилируются `:app:compileDebugKotlin` и `:app:compileDebugUnitTestKotlin`;
- компилируется `:app:compileDebugAndroidTestKotlin`;
- зелёные `app.tessera.data.*`, `app.tessera.domain.*`, `app.tessera.ui.notes.NotesListViewModelTest`, `app.tessera.ui.editor.NoteEditorViewModelTest`.

### Chunk 2 — feature: прокрутка и автопрокрутка, пикер, снекбар, «⋮»

Шаги:
- [x] `TesseraDrawerShell`: `contentScrollState: ScrollState? = null`, `verticalScroll` в обоих скинах. Шапка и подвал на месте.
- [x] `TesseraNotesDrawer`: `rememberScrollState()` в шелл и в `DrawerFolderList`.
- [x] `DrawerFolderList`: автопрокрутка по спеке, раздел 1.
- [x] Тест при остановленных часах:
  - ящик выше экрана, блок у нижнего края;
  - несколько кадров → `scrollState.value` растёт, верх строки в root почти не меняется;
  - отпускание → бросок в слот под пальцем;
  - верхний край — то же вверх.
- [x] Тест: палец сдвинулся до long press → прокрутка, драга нет.
- [x] `NotesListScreen`: три `FolderPickerPopup` получают папки из `state.folderTree` в порядке ящика.
  `FolderPickerPopup` показывает подпапку с отступом. Тест на порядок и отступ строк.
- [x] `ShowSnackbar(@StringRes messageRes: Int)`, `NotesNavGraph` берёт строку из ресурсов.
  `notes_share_done` в en и ru. Тесты VM сверяют точный id.
- [x] «⋮»: свой `MutableInteractionSource` в обоих скинах, отмена нажатия при старте драга.

Принято 2026-12-05 (копия a29b812b): автопрокрутка — цикл `withFrameNanos` только пока блок в краевой зоне (72dp, до 720dp/с), иначе Compose не простаивает при удержании; срез 331/0 (44 класса), verify 52/0 + 31/0 (golden без изменений). Оркестратор добавил в `DrawerFolderAutoScrollTest` `Spacer(120.dp)` над списком: мутация `listTop = 0f` роняет `bottomEdge_*` (2/8).

Готово, когда:
- компиляция зелёная;
- зелёные `app.tessera.ui.notes.*` и `app.tessera.core.ui.tessera.*`;
- `verifyRoborazziDebug` зелёный по классам: `ClassicDrawerScreenshotTest`, `AppearanceScreenshotTest`, `ClassicShowcaseScreenshotTest`, `ClassicNotesPopupsScreenshotTest`, `FolderLiftSnapshotTest`.
  Красный — в отчёт. Golden пишет оркестратор.

### Chunk 3 — review

Ревью диффа Chunk 1–2 по гейтам `feature-team`, шаг 6. Уже принятое в фиче не репортить.

Итог 2026-12-05 (сессия 9f432c9e): блокеров 0, заметно 3, мелочей 2 — все приняты и исправлены:
- сирота-соседка теряла позицию при броске → `FolderDao.place` пишет `updatePlacement` всем соседям, `updatePosition` удалён (data, 468/0);
- автопрокрутка у края списка уводила блок с пальца; высокий блок всегда в зоне; холостой цикл кадров; шаг подпапки пикера в classic → `depth()` с зажимом `maxTop`/`canScroll*`, замер по строке под пальцем у высокого блока, отступ `TesseraSpacing.lg`/`xl` (feature, 337/0, verify 83/0; каждая правка держится мутацией).

### Chunk QA — emulator-5584 (Small_Phone)

- [x] 15+ папок, ящик выше экрана:
  - прокрутка пальцем;
  - драг сверху вниз и снизу вверх через край с автопрокруткой;
  - порядок держится после перезапуска.
- [x] Удалить корневую с подпапкой: подпапка в корне, её заметки на месте. Перезапуск — то же.
- [x] Пикер «Переместить» и фильтр поиска: порядок как в ящике, подпапки с отступом.
- [x] Поделиться заметкой из списка (ru): снекбар по-русски.
- [x] Долгое нажатие на «⋮» и драг: кружка нажатия нет. Tessera и classic, light и dark.
- [x] Отчёт `docs/superpowers/qa/folder-cleanup-qa.md`, кадры в `.claude/local/folder-cleanup-ref/qa/`.

Итог QA 2026-12-05 (сессии e34c0287 → 09b2a294).
- Прогон 3 на новой сборке: 20/0 по `FolderCleanup*` и `FolderReorder*`.
- Пикер, снекбар, «⋮» и покой — ок.
- Найдено 2 бага автопрокрутки:
  - высокая: долгое нажатие без движения у низа ящика уносит папку в конец и пишет позиции всем;
  - низкая: у края списка блок уходит с пальца на последний шаг прокрутки.
- Исправлено (feature 3c60ce09, принято 2026-12-05):
  - зона автопрокрутки отсчитывается от места подъёма блока плюс `touchSlop`;
  - шаг прокрутки ограничен остатком до зажима `[−placed, maxTop − placed]`;
  - 16 новых тестов в `DrawerFolderAutoScrollTest`, все красные до правки;
  - мутация `touchSlop = 0` роняет тесты с дрожью;
  - срез 353/0 (44 класса), verify 25/0.
- Перепрогон QA (b416a9ae) на emulator-5584:
  - набор из 4 классов 22/0, затем `FolderCleanup*` 12/0 и 12/0;
  - руками долгое нажатие без движения и с дрожью ничего не крутит и не пишет, 8 из 8;
  - у зажимов блок под пальцем, 0–1 px в 8 из 8.
- Эмулятор погашен в 14:30, слот передан по очереди.

### Финал

- [x] Полный `testDebugUnitTest`, `verifyRoborazziDebug` полный: сверка с базой (10 старых Settings-golden).
  - Один полный `verifyRoborazziDebug --rerun`, он гоняет весь юнит-набор: 2234 теста, 233 класса.
  - Упало 10. Это ровно 10 старых Settings-golden из базы, новых падений нет.
- [x] `connectedDebugAndroidTest` по классам папок на emulator-5584: 22/0 (перепрогон QA), затем 12/0 и 12/0.
- [x] Отчёт пользователю (2026-12-05).

## 6. Строки

| Ключ | en | ru |
| --- | --- | --- |
| `notes_share_done` | Note is now shared | Заметка теперь общая |

## 7. QA и финал

См. Chunk QA и «Финал».

## 8. Открытые вопросы и кандидаты на уборку

- Заметки удалённой папки уходят в корзину, а диалог обещает «не будут удалены» (решает пользователь).
- На полной скорости автопрокрутки дырка под слот отстаёт от блока на 3–4 строки и догоняет после остановки (нит QA).
- Папка, поднятая уже в краевой зоне, крутит ящик, только когда палец прошёл точку подъёма на slop. Скорость растёт от этой линии, а не от края.
  - Нижняя видимая папка, которую тащат вниз, крутит медленно, пока палец не уйдёт ниже списка.
  - Линия держится до конца драга. Скорость на устройстве не мерили.
  - Вариант: после первого выхода блока из зоны считать зону от обычного края.
- `FolderDao.place`: параметр `id` больше не используется. `FolderDao.softDelete` зовётся только из `softDeleteWithSubfolders`.
- Все правки уборки лежат в одном worktree с фичей и частью в тех же файлах (`NotesListViewModel`, `DrawerFolderList`, `TesseraDrawerShell`).
  Отдельный коммит уборки — ручной разбор хунков; снимок фичи — `.claude/local/folder-cleanup-ref/`.
