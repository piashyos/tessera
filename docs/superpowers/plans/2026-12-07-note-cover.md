# План: обложка заметки (Unsplash)

Спека: `docs/superpowers/specs/2026-12-07-note-cover-design.md` (канон — в этом worktree).
Worktree `~/.config/superpowers/worktrees/notes/note-cover`, ветка `feature/note-cover` от `master` (`924f1c2`).
Спайк движка — отдельный worktree `~/.config/superpowers/worktrees/notes/note-cover-engine`, ветка `feature/note-cover-engine`
от того же `924f1c2` (D3).

## 1. Источники

- Спека выше. Ревью спеки — сабагент: проход 1 (11 проблем), проход 2 (4 проблемы) и проход 3 (6 проблем: гейт
  `0 < scrollY < H`, первый кадр до замера H, `snapTo` при смене высоты тегов, своя смена против синка — `shownCover`
  и `ownCoverChange`, формулировка R19, сброс `hideRequested`) закрыты правками 2026-12-07. Гейт досылался роли
  спайка (`msg-engine-1.md`).
- Макета нет (`design/mockups/screens/` отсутствует). Геометрия, стопы градиентов, тексты — числами в спеке, разделы 5, 7, 9.
  Таблица кадров не составляется: `qa` сверяет экраны с числами спеки.
- Доки Unsplash прочитаны 2026-12-07 (search, topics, random, track download, guidelines, API terms). Выжимка — в спеке, R6–R10.
- Эталоны кода:
  - отступ под панель в движке — `TesseraEditText.bottomInset` и `TesseraEditTextBottomInsetTest`;
  - сеть — `LinkPreviewModule` (`@LinkPreviewHttp`), `OkHttpLinkPreviewFetcher`;
  - миграция — `Migration6To7Test`;
  - шторка — `TesseraBottomSheet`, чипы — `TesseraChipRow`, поле — `TesseraInputField(shape = TesseraShape.pill)`;
  - картинки — Coil `AsyncImage` (как `MemberAvatar`).

## 2. Спека против макета, как делаем

Макета нет, расхождений нет. Решения пользователя (2026-12-07, дословно): запрос в шапке спеки.

Правки пользователя после установки на телефон (2026-12-08, дословно), решения — спека R23–R30, срез — Chunk 7:
- «нужно чтобы при скроле шапка начинала заливаться цветом и когда текст редактора уже дошел до шапки то она уже должна быть полностью не прозрачна»
- «нужно добавить отступ между первой строкой тектса в редакторе и между картинкой чтобы текст не был на градиенте и между началом градиент и текстом было простарнство»
- «и чекбоксы сделай круглыми и кнопку добавления тега сделай полностью непрозрачной и чип ссылкой на ансплэш сделай еще более прозрачной»
- «и в настройках сделай чтобы можно было отключать градиент обложки и чтобы тогда картинка начиналась сразу после шапки»
- «и для изображений которые добавляю руками (не обложка добавь) закругления углов и точки на углах при выделении изображения сделай меньше а то смотрится несуразно»
- «и еще исправь этот баг» (скриншот: рамка выделения высокой картинки уехала вверх, поверх шапки) — спека R31, Chunk 7 этап 1б (`msg-feature-7`)
- Ключ Unsplash: пользователь прислал Access Key 2026-12-08, `buildConfigField` в `app/build.gradle.kts` и `BuildConfig.UNSPLASH_ACCESS_KEY` в `UnsplashModule` сделал оркестратор (ключ — в `local.properties`, не в репо). Версия 0.14.0 (27) — по команде «поставь на мой телефон» (release-сборка).

## 3. Решения

- D1. Обложка — поле заметки (`Note.cover`), Room 10 → 11, Firestore `cover` в приватных и общих заметках, правило
  `contentKeys` += `cover` (спека 3.2–3.3, R17–R18).
- D2. Unsplash — `CoverPhotoRepository` (домен) + реализация на OkHttp + `org.json` (data), биндинг в отдельном Hilt-модуле
  `UnsplashModule`, чтобы `qa` подменила его через `@TestInstallIn(replaces = …)`. Ключ — `@UnsplashAccessKey String`,
  до апрува пользователя `""` (R11).
- D3. Спайк движка (Chunk 3) идёт в отдельном worktree параллельно с `data` (Chunks 1–2): файлы не пересекаются
  (`ui/editor/engine/**`, `NoteBody.kt`, `BodyActions.kt` против `domain/**`, `data/**`, `core/di/**`), а общий модуль
  не ломает компиляцию соседу. После приёмки оркестратор переносит дифф в основной worktree:
  `git -C <engine> diff | git -C <main> apply` плюс новые файлы. Коммитов нет. Решил оркестратор, 2026-12-07.
- D4. Механизм движка — по итогам спайка (спека 6). Итог записывается сюда строкой D4a.
- D4a (решил оркестратор, 2026-12-07, по `report-engine-1.md`). Механизм (б): `getCompoundPaddingTop() += topInset`,
  вторая отрисовка клипнутой полосы `[0, totalPaddingTop)` через `Layout.draw` (с подсветкой выделения), свой
  `bringPointIntoView` и `getOffsetForPosition` при `topInset > 0`. Прошёл весь гейт спеки 6 с дополнением
  `0 < scrollY < H`: Robolectric `TesseraEditTextTopInsetTest` (16), устройство `NativeEditorTopInsetTest` 5/5, HW-пиксели
  полосы совпали с эталоном. (а) не реализован: новый всегда-присутствующий спан первого абзаца в `Normalizer`
  и перезапись хвоста RenderNode на каждый кадр анимации H; (в) не нужен. До переноса — `msg-engine-2`: ручки
  выделения в полосе (скрытый `getLineAtCoordinate` у `Editor`), паритет `requestRectangleOnScreen`, мелочи ревью.
- D5. `TesseraBottomSheet` получает необязательный `hideRequested: Boolean = false` (R20). Сделал оркестратор 2026-12-07:
  `SheetState` в сигнатуре потребовал opt-in во всех вызовах, поэтому флаг. Компиляция зелёная. Остальные вызовы
  не меняются, golden шторок не должны поменяться (проверка — verify в финале).
- D6. Связь с ролями — файлы, без SendMessage (memory `feature-team-cross-mode-messaging`):
  - отчёт роли — `.claude/local/note-cover/report-<роль>-<N>.md`, после него роль выходит;
  - задача роли — `.claude/local/note-cover/msg-<роль>-<N>.md` и `claude --bg --resume <UUID>`.
- D7. Комментарии в коде не добавляются (правило машины). Роль перечисляет в отчёте комментарии, которые её правка
  сделала ложными.
- D8. Устройство — одно на всю фичу: правило пользователя в `.claude/local/emulator-queue.md` основного чекаута
  (на машине не больше одного эмулятора, без окна, очередь между оркестраторами). Оркестратор записан держателем
  2026-12-07 20:22.
  - `Pixel_9_Pro`, `ANDROID_SERIAL=emulator-5580` (есть аппаратная клавиатура, memory `device-e2e-gotchas`).
  - Порядок: сначала спайк движка ставит сборку worktree `note-cover-engine` (Room v10), потом `qa` и финал ставят
    сборку основного worktree (Room v11, миграция вверх). После v11 сборку спайка на устройство не ставить:
    даунгрейд Room уронит приложение.
  - `MC3927_QA`, `emulator-5570` — чужие (WinScore), не трогать. Между срезами эмулятор не держать про запас.
- D10. Мониторы — по одному на worktree: `watch-sessions.mjs --cwd` фильтрует по каталогу.
- D11. Debug-сборка ходит в живой Firestore без новых правил: на живом бэкенде обложка только у приватных заметок
  (спека 10). Общие заметки с обложкой — эмулятор правил и фейки. Дополнение 2026-12-07 после приёмки data: на живом
  бэкенде заметками не делятся вовсе — `shareNote` пишет `cover: null`, и первый пуш новой общей заметки отклонится
  старыми правилами (спека R17).
- D12. Порядок `feature` в основном worktree (решил оркестратор, 2026-12-07): пока идёт спайк, роль делает VM-пункт
  Chunk 4 и весь Chunk 5 (шторка, меню, все 23 строки) — без `NoteBody.kt`, `BodyActions.kt`, `ui/editor/engine/**`,
  куда потом ляжет дифф спайка. Остаток Chunk 4 (слой обложки, H, прокрутка, анимации слоя) — той же сессией после
  переноса. `TesseraBottomSheetTest` (тест `hideRequested`, `app/src/test/.../core/ui/tessera/`) — тоже ей: роль `ui` не запускается.
- D9. Строки — роль `feature` (обе локали). Фейки для VM-тестов (`FakeCoverPhotoRepository`, поле `cover` в фейке заметок) —
  роль `data`.
- D13. Баги qa (решил оркестратор, 2026-12-08): подпись автора меняется вместе с фото, пункты меню не перестраиваются на закрытии — правит `feature` (спека R22). Потеря символов в поле поиска — общий паттерн с поиском заметок, кандидат (спека 11). Проверка 60 fps не делается: эмулятор без GPU, телефон по Wi-Fi не наш.

## 4. Реестр компонентов

| Элемент | Поиск (codebase-memory) | Решение | Роль |
| --- | --- | --- | --- |
| Слой обложки (картинка, маска, заливка `color`) | `AsyncImage` — только аватары (`MemberAvatar`, `MembersSheet.Avatar`, `SettingsScreen.AccountAvatar`); компонента «картинка с маской» нет | новый `ui/editor/components/NoteCoverLayer.kt`: экранный, в `core/ui` не выносим — нужен одному экрану | feature |
| Верхний градиент | `GrainOverlay`, `tesseraGlass` — не то | внутри `NoteCoverLayer.kt` | feature |
| Подпись автора (пилюля) | пилюль-подписей нет; `TesseraChip` — фильтр, не подпись | внутри `NoteCoverLayer.kt` | feature |
| Подложка чипов тегов и «+» на обложке | `TagChipsExpandable` (`ui/editor/components`, вызовы только из `NoteEditorScreen`) | расширяем необязательным параметром с прежним дефолтом | feature |
| Пилюля даты classic | `EditorDateLine` (`EditorMeta.kt`, 2 вызова в редакторе) | расширяем необязательным параметром | feature |
| Топбар прозрачный в classic | `TesseraTopBar(classicContainerColor)` | берём как есть, `Color.Transparent` | feature |
| Пункты меню обложки | `DropdownMenuItem` в overflow `NoteEditorScreen` | как соседние пункты | feature |
| Шторка | `TesseraBottomSheet` (`core/ui/tessera`, 9 вызовов) | берём; необязательный `hideRequested` (D5) | оркестратор |
| Поле поиска | `TesseraInputField` (`core/ui/components`) | берём, `shape = TesseraShape.pill`, `ImeAction.Search` | feature |
| Чипы пресетов | `TesseraChipRow` + `TesseraChip` | берём как есть | feature |
| Сетка фото, плитка | гридов фото нет | новый `ui/editor/cover/CoverPickerSheet.kt` (плитка — приватная функция там же) | feature |
| Заглушки загрузки | шиммеров нет | плитки `surfaceContainerHigh` в той же сетке | feature |
| Открытие ссылки | `openWebLink` (`ui/editor/components/LinkOpening.kt`) | берём | feature |
| Пружины | `TesseraMotion.smoothSpring()` / `snappySpring()` | берём | feature |

Новых компонентов в `core/ui` нет. `core/ui/**` меняется одной строкой параметра `TesseraBottomSheet` (D5).
Роль `ui` не запускается.

## 5. Срезы

Роли: `data` (Chunks 1–2), `feature` (Chunk 3 — в worktree спайка, Chunks 4–5 — в основном), `review` после
Chunk 2, Chunk 3, Chunk 4 и Chunk 5, `qa` — Chunk 6.

### Chunk 1 — data: обложка в заметке (основной worktree)

- [x] `domain/model/NoteCover.kt`; `Note.cover: NoteCover? = null`.
- [x] `NoteEntity`: пять nullable-колонок; `NotesDatabase.version = 11`; `Migration10To11.kt`; `app/schemas/.../11.json`
      в диффе; регистрация миграции там же, где `Migration9To10`.
- [x] `Migration10To11Test` по образцу `Migration6To7Test`: строка v10 переживает миграцию, колонки обложки `null`.
- [x] `NoteMapper` (entity ↔ domain): пустой `photoId` / `imageUrl` → `null`.
- [x] `RemoteNote.cover`, `RemoteSharedNote.cover` (класс с дефолтами); `contentFields()` — `Map` из пяти полей;
      `pushSharedNote` — поле `cover`, без обложки `FieldValue.delete()`.
- [x] Мапперы remote ↔ entity, `SharedNoteMapper.toRemoteContent`, `NoteMapper.toRemote`: `cover` в обе стороны;
      граница доверия R18 (хост `images.unsplash.com` для картинки, `unsplash.com` для автора, только `https`).
- [x] `firestore.rules`: `'cover'` в `contentKeys()`; `firestore-rules-tests/rules.test.js` — три кейса спеки 3.3.
- [x] Тесты: маппинг туда и обратно с обложкой и без; R18; `RemoteNoteSerializationTest` зелёный;
      `pushSharedNote` без обложки — `FieldValue.delete()` (как устроены соседние тесты клиента);
      `shareNote` / `unshareNote` сохраняют `cover`.
- [x] Фейк заметок в `test/fakes/**` несёт `cover`, если он копирует поля.

Готово, когда:
- `gw.sh :app:compileDebugKotlin`;
- `gw.sh :app:testDebugUnitTest --tests 'app.tessera.data.*' --tests 'app.tessera.domain.*'` — числа;
- `cd firestore-rules-tests && npm test` — числа.

### Chunk 2 — data: Unsplash (основной worktree)

- [x] `domain/model/CoverPhoto.kt` (без размеров, спека 3.1), `CoverPhotosResult`, `CoverPhoto.toNoteCover()`.
- [x] `domain/repository/CoverPhotoRepository.kt`: `search(query)`, `trackDownload(photo)`.
- [x] `data/remote/unsplash/` (или рядом с `LinkPreview*` — по соседям): клиент OkHttp, разбор `org.json`, фильтр
      `width > height` и обязательных `urls`; хосты картинок и автора — одна константа с маппером Chunk 1 (R18, спека 12.5);
      реализация репозитория в `data/repository/CoverPhotoRepositoryImpl.kt`.
- [x] Хосты `urls.*` сверить с доками Unsplash (без ключа — по документации и примерам ответов в ней); что нашёл — в отчёт.
- [x] `core/di/UnsplashModule.kt`: свой `OkHttpClient` с квалификатором; базовый URL `https://api.unsplash.com`;
      `@UnsplashAccessKey String` = `""`; биндинг репозитория. Модуль отдельный (D2).
- [x] MockWebServer-тесты — все пункты спеки 10 `data` про Unsplash.
- [x] `FakeCoverPhotoRepository` в `test/fakes/**`: настраиваемый ответ `search`, счётчик вызовов, записанные `trackDownload`.

Готово, когда: компиляция; `--tests 'app.tessera.data.*' --tests 'app.tessera.domain.*'` — числа.

Принято оркестратором 2026-12-07 (Chunks 1–2 одним отчётом `report-data-1.md`): compile зелёный; `data.* + domain.* + sync.*` — `>> gw тесты: всего 501, упало 0` (495 роли + 6 оркестратора: `color` не `#RRGGBB` → `null` в `trusted()`, R18); `npm test` — 43/43; ревью сабагента — чисто по гейтам 1–4, `@Suppress` в `RemoteNoteCoverWireTest` убран оркестратором. Окно до деплоя правил — R17.

### Chunk 3 — feature: спайк движка (worktree `note-cover-engine`)

Зона: `ui/editor/engine/**`, `ui/editor/components/NoteBody.kt`, `ui/editor/components/BodyActions.kt`, их тесты,
`app/src/androidTest/**` только для гейт-теста PixelCopy.

- [x] Прочитать memory: `textview_rendernode_blocks_stale`, `robolectric_native_registry_leak`, `aztec_blank_line_invariants`,
      `aztec_heading_span_internals`; `TesseraEditText.bottomInset` и его тест.
- [x] Сначала тест-гейт (красный): `TesseraEditTextTopInsetTest` по образцу `TesseraEditTextBottomInsetTest`:
  - при `topInset = H` и `scrollY = 0` верх первой строки на `H + padTop`;
  - после прокрутки чернила текста есть в полосе `[0, H)`; подсветка выделения в полосе есть;
  - подсказка пустой заметки на H;
  - первый блок — заголовок, картинка, таблица;
  - смена H не пересоздаёт layout (как `changingTheInsetKeepsTheLayoutOfTheNote`);
  - диапазон прокрутки больше на H;
  - при `scrollY ≥ H` каретка на строку в верхних H px (`setSelection`, стрелки) не меняет `scrollY` (спека 6, п. 4);
  - при `scrollY < H` прыжок к каретке держит её ниже `H − scrollY`.
- [x] Механизм: пробовать (а), затем (б) спеки 6. Ни один не прошёл гейт — стоп, отчёт с доказательствами; (в) решает
      оркестратор.
- [x] `NoteBody`: `topInsetPx: Int = 0`, `onScrollChanged: (Int) -> Unit = {}`.
- [x] `RichBodyActions`: `suspend fun scrollToTop() {}` с телом по умолчанию (фейки в `EditorFormatBarNativeTest`,
      `TableSelectionTest`); реализация в `NoteBodyActions` — аниматор к 0, возврат после конца прокрутки.
- [x] Instrumented PixelCopy-тест на устройстве: текст в полосе после прокрутки рисуется на HW (memory про RenderNode).
- [x] На устройстве тапом через adb: при `scrollY ≥ H` тап по строке в полосе ставит каретку без прокрутки
      (memory `compose-test-rule-gesture-artifact`, `device-e2e-gotchas`). Устройство — `emulator-5580` (D8).
- [x] В отчёте: какой механизм прошёл какие пункты гейта, с числами и путями к скринам.

Готово, когда (в worktree спайка): компиляция; `--tests 'app.tessera.ui.editor.*'` — числа; verify Roborazzi
`ui.editor.*` — без изменений (дефолт `topInset = 0`); PixelCopy-тест зелёный на устройстве.

Принято оркестратором 2026-12-07 ~22:25: механизм (б) (D4a), гейт пройден. В worktree спайка — `ui.editor.engine.* + ui.editor.components.*` `>> gw тесты: всего 951, упало 0`; verify Roborazzi `ui.editor.*` — 1100/0, golden без изменений; `NativeEditorTopInsetTest` на `emulator-5580` — 7/7 (PixelCopy в полосе, тап и стрелки без прокрутки, ручка выделения в полосе через шим `getLineAtCoordinate`). Дифф перенесён в основной worktree побайтно: compile и compile androidTest зелёные, `TesseraEditTextTopInsetTest` + `NoteBodyScrollToTopTest` и соседи — 67/0. Не проверено: `TableOverlayHost` в полосе, реальная клавиатура, классический скин, плавность `scrollToTop` на устройстве.

### Chunk 4 — feature: обложка на экране редактора (основной worktree, после переноса Chunk 3)

- [x] `NoteEditorState.cover`; `NoteEditorViewModel`: `CoverPhotoRepository` в конструкторе, `onSetCover`
      (`trackDownload` в `lastSaveScope`), `onRemoveCover`, загрузка, `persistLocked`, `applyRemoteIfIdle` (спека 4.1).
      Тесты — все инварианты 4.1. Принято 2026-12-07 (D12, `report-feature-1/2`): 13 новых тестов в `NoteEditorViewModelTest` (61).
- [x] `NoteCoverLayer.kt`: картинка (модель параметром), маска 5.3, заливка `color`, смена фото без мигания (раздел 8),
      верхний градиент 5.4 с множителем от `scrollY`, подпись 5.5.
- [x] `NoteEditorScreen`: слои 5.1, classic-прозрачность, H по формуле 5.2 (минимум 40dp), сдвиг по `onScrollChanged`
      без рекомпозиции, меню 5.7, `scrollToTop` перед анимацией (R21), анимации раздела 8, первый кадр без анимации.
- [x] `TagChipsExpandable`, `EditorDateLine`: необязательный параметр подложки (5.4).
- [x] Строки раздела 9 (`editor_cover_*`, `cover_attribution`) — en и ru (все 23 ключа сделаны с Chunk 5, D12).
- [x] Тесты при остановленных часах: появление и исчезновение (альфа и H на промежуточном кадре).
- [x] Roborazzi `NoteCoverScreenshotTest`: Tessera и classic × light и dark × с тегами и без; прокручен наполовину.
      Golden не пишет.
- [x] Шторка в этом срезе — заглушка-вызов (`onOpenCoverPicker` пустой до Chunk 5) или сразу Chunk 5 — на усмотрение роли.

Готово, когда: компиляция; `--tests 'app.tessera.ui.editor.*'` — числа; verify `ui.editor.*` — новые кадры без golden
и изменённые (ожидаемо — нет: дефолты прежние) в отчёт.

Принято оркестратором 2026-12-08 ~00:00 (`report-feature-3`, правки `msg-feature-3` → `report-feature-4`). Ревью сабагента: 2 блокера (первый кадр открытой заметки с обложкой шёл через `snapTo(0)` + `animateTo(1)`; в classic `fadeOut` слоя закрывал непрозрачный `Scaffold`), гонка `CoverPhotoStack` при A→B→C, подложки на дефолтной пружине, прыжок пилюли даты, «+» classic красил зону 48dp, залипание `ownCoverChange` на том же фото, литералы 8dp, `Brush` на кадр — всё исправлено. Тесты блокеров падали до правки (проверено откатом). Прогон оркестратора: compile зелёный; verify `ui.editor.*` — `>> gw тесты: всего 1203, упало 12` (только `NoteCoverScreenshotTest` без golden), прежние golden без изменений; кадры просмотрены; golden `NoteCoverScreenshotTest` (12) записан оркестратором с фильтром, verify класса 12/0. `NoteEditorCoverLayerTest` — 15. Не проверено (→ qa): фото Coil и проявление старое→новое (в Robolectric заливка), мигание на передаче фото через кэш Coil, клавиатура и ручки под обложкой, «+» classic 40dp крупнее чипа 32dp (контейнер `IconButton`).

### Chunk 5 — feature: шторка «Обложка» (основной worktree)

- [x] Оркестратор до старта: D5 (`hideRequested` в `TesseraBottomSheet`), компиляция зелёная.
- [x] `ui/editor/cover/CoverPreset.kt`, `CoverPickerViewModel.kt` (спека 4.2), `CoverPickerSheet.kt` (спека 7).
- [x] Связка с редактором: пункт меню зовёт `reset()` и открывает шторку; выбор → `onSetCover` → `hideRequested = true`.
- [x] Строки раздела 9 (`cover_picker_*`, `cover_photo_description`, `cover_preset_*`) — en и ru.
- [x] Тесты `CoverPickerViewModel` (Turbine) — все пункты спеки 10.
- [x] Тест `hideRequested` при остановленных часах: флаг `true` → промежуточный кадр (шторка в пути) → `onDismissRequest`
      ровно один раз. Флаг сбрасывается, когда шторка ушла: следующее открытие не закрывается сразу.
- [x] Roborazzi `CoverPickerScreenshotTest` (`captureScreenRoboImage`, memory `roborazzi_screenshot_gotchas`): все состояния,
      light и dark, Tessera и classic. Картинки — локальные.

Готово, когда: компиляция; `--tests 'app.tessera.ui.editor.*'` — числа; verify — новые кадры в отчёт.

Принято оркестратором 2026-12-07 (`report-feature-1.md`, правки `msg-feature-1` → `report-feature-2.md`): проводку `ui/navigation/EditorEntry.kt` сделал оркестратор; ревью сабагента — блокер (перезаписанный `TesseraBottomSheetTest`, вина кикоффа) и 6 правок закрыты; поле поиска одной высоты в обоих скинах. Мой прогон: compile зелёный; `ui.editor.cover.* + NoteEditorViewModelTest + NoteEditorCoverMenuTest + core.ui.tessera.* + ui.navigation.*` — `>> gw тесты: всего 270, упало 0`; golden `CoverPickerScreenshotTest` — 28 новых записаны оркестратором с фильтром после просмотра, verify 28/28; существующие golden не тронуты. Известно: картинки плиток в Roborazzi не грузятся (видна заливка `color`); × поиска — иконка 24dp без `IconButton` (зона тапа меньше 48dp, кандидат); `SheetChromeHeight = 116.dp` — при шрифте ×1.3 смотрит `qa`.

### Chunk 6 — qa (основной worktree, на принятом коде)

- [x] Instrumented-тесты по инвариантам спеки 10 `qa`. Шторка — через `@TestInstallIn` с подменой `UnsplashModule`.
      Обложка — ссылкой `images.unsplash.com`. На живом Firestore — только приватные заметки (D11).
- [x] Паритет 1125×2436 / 480; скрины: заметка с обложкой (Tessera light / dark, classic light / dark), прокручена,
      с тегами, viewer, шторка в каждом состоянии, офлайн с закэшированной и незакэшированной обложкой, шрифт ×1.3.
- [x] Замеры против спеки: верх обложки, верх каретки 268–274dp, высота градиента, подпись на 8dp над текстом,
      подложки чипов. Таблица в `docs/superpowers/qa/note-cover-design-diff.md`.
- [x] Все палитры × light / dark — по скрину заметки с обложкой.
- [x] Вернуть устройство: `wm size reset`, `wm density reset`, `font_scale 1.0`, тема.

Принято оркестратором 2026-12-08 ~10:30 (`report-qa-1`; сессия qa простояла 00:16–08:21 на сетевой ошибке API, продолжена копией). Классы `app/src/androidTest/.../ui/editor/cover/`: `NoteCoverAppTest` (6), `NoteCoverViewerTest` (2), `NoteCoverMotionTest` (5), `NoteCoverShotsTest` (10), `FakeUnsplashModule` (`@TestInstallIn`), `CoverQa`. Финальный прогон на паритете — `>> gw тесты: всего 23, упало 1`; упавший `sheetTesseraDark` (в поле «zz» вместо «zzzz») зелёный повтором. Движение замерено при `animator_duration_scale` 10 (SwiftShader: кадр ~400 мс). Замеры — `docs/superpowers/qa/note-cover-design-diff.md`: верх 0, высота 300dp, первая строка 268.0dp, подпись 8.0dp над строкой, подложки α≈0.72. Оркестратор проверил: зона, без комментариев и `@Ignore`/`@Suppress`, прод не тронут; снимки паритета, палитры, AMOLED, ×1.3, офлайн просмотрены. Баги → feature (`msg-feature-4`, R22): подпись меняется раньше нового фото; меню перестраивается на закрытии. Кандидат (спека 11): поле поиска на `StateFlow` теряет символы. Не проверено: 60 fps на шкале 1 (нет GPU), classic вручную (клавиатура, выделение).

### Chunk 7 — feature: правки после показа на телефоне (R23–R30)

Роль `feature` (копия `0cd85b2f`), зона расширена: `core/preferences/**` и их тесты (настройка R29), `NoteBody.kt`, `ui/editor/engine/**` (R30, чекбоксы). `app/build.gradle.kts` не трогать.
Этап 1: прод + unit/Roborazzi-тесты, compile, verify `ui.editor.*` и тестов настроек с разбором красных golden (чекбокс / геометрия обложки / картинки R30 / прочее). Оркестратор: дифф, сборка на телефон, реакция пользователя.
Этап 2 (после реакции): golden — оркестратор с фильтром; числа androidTest обложки — по новым константам.

- [x] Этап 1 (`report-feature-7`, принят 2026-12-08 17:50). Feature: `compileDebugKotlin` и `compileDebugAndroidTestKotlin` зелёные; `verifyRoborazziDebug` по `ui.editor.*`, `ui.settings.*`, `core.preferences.*` — `>> gw тесты: всего 1335, упало 40, ошибок 0, пропущено 0; классов 124`. Все 40 — golden: чекбокс 9, геометрия обложки 12, картинки R30 4, «Оформление» R29 5, старый долг «Настроек» 10 (diff — только строка версии). Оркестратор открыл compare: `note_cover_tessera_light_plain/scrolled`, `note_body_mockup_dark`, `note_body_image_loaded_light`, `appearance_light` — изменения задуманы. Вне зоны принят `MainActivity.kt` (провайдер `LocalCoverGradient`). Ложный комментарий — `NoteBody.kt:455`.
- [x] Этап 1б — R31, рамка выделения высокой картинки (`msg-feature-7` → `report-feature-8`, доработка `msg-feature-8` → `report-feature-9`, принят 2026-12-08 18:35). Рамка рисуется `drawBehind` по `rect` без ужатия; рамка, ручки и кнопка поворота при верхе за гранью — в контейнере с `clipToBounds()` (режет рисование и касания); при видимом верхе кнопка над картинкой, как была. Первая итерация резала только рисование: невидимые ручки ловили касания над шапкой, кнопка уезжала поверх шапки с низом картинки — вернул в доработку. `NoteEditorImageSelectionTest` +4 (всего 5), каждый падал до правки. Оркестратор: `compileDebugKotlin` + `verifyRoborazziDebug` по `ui.editor.*`, `ui.settings.*`, `core.preferences.*` — `>> gw тесты: всего 1339, упало 40, ошибок 0, пропущено 0; классов 124`; все 40 — golden тех же корзин этапа 1, корзина R31 пуста. Капли выделения и меню над выбранной картинкой — платформенные (выделение символа-заполнителя, `ObjectSpan.getSize` = ширина абзаца), на `master` так же; не меняли, вопрос пользователю. Ложные комментарии: KDoc и `// Rotate button centered above the top edge.` в `ImageSelectionOverlay.kt` для случая «верх за гранью».
- [ ] Телефон, реакция пользователя. Release 0.15.0 (28) — по команде пользователя 2026-12-08 («0.15.0 (28)»), `assembleRelease` зелёный, установлена на Honor LDY-AN00 19:07, запускается. Пользователь (скрин, дословно): «почему пункт градиента обложки в настройках прилип». Причина: `SettingsGroup` даёт верхний отступ `xxl` только вместе с подписью, группа R29 без подписи. Оркестратор (мелочь в одну строку): `SettingsGroup(modifier = Modifier.padding(top = TesseraSpacing.xxl))` в `AppearanceScreen.kt`, подпись группы не добавлял (текста нет в макете и спеке). `verifyRoborazziDebug --tests 'app.tessera.ui.settings.*'` — 74, упало 13: `classic_appearance_*` и `appearance_gradient_off_light` (compare открыт, группа отделена), плюс 10 старого долга; `appearance_light/dark` позеленели (строка ушла ниже кадра). Release 0.15.1 (29) установлена 19:12. Реакция: пользователь перешёл к новой фиче (меню и иконки) и велел коммитить обложку («Коммит обложки, потом новая ветка», 2026-12-08).
- [x] Этап 2. Golden — оркестратор, после просмотра compare (`note_cover_classic_dark_tags`, `note_cover_tessera_dark_scrolled`, `editor_image_dark` и ранее открытые): `recordRoborazziDebug` с фильтром по `NoteBodyScreenshotTest`, `ClassicNoteBodyScreenshotTest`, `ClassicNoteEditorScreenshotTest`, `NoteCoverScreenshotTest`, `NoteBodyImageScreenshotTest`, `NoteEditorScreenshotTest`, `AppearanceScreenScreenshotTest`, `ClassicSettingsScreenshotTest.appearanceLight/Dark` — 50, упало 0; изменено 16 golden, новых 12 (`screenshots/ui/editor/cover/`). Контроль: `verifyRoborazziDebug` по `ui.editor.*`, `ui.settings.*`, `core.preferences.*` — `>> gw тесты: всего 1339, упало 10, ошибок 0, пропущено 0; классов 124`; все 10 — старый долг «Настроек» (строка версии), не перезаписаны. androidTest под R23–R31 — qa (`msg-qa-2` → `report-qa-2`): ожидания из констант прода (`CoverHeight`, `CoverTextGap`, `CoverAttributionGap`, `CoverBlockHeight`, подложки), новый тест R29 `withTheCoverGradientOffTheCoverIsABlockUnderTheHeaderAndTheTextStartsBelowIt`. `emulator-5580` (Pixel_9_Pro API 36): `NoteCoverAppTest` 7/1, повтор отдельно 7/0 (флейк — поле поиска шторки потеряло символ, кандидат-баг 3, второй случай; запрос сменён на `zqxj`, ассерт тот же); `NoteCoverViewerTest` 2/0; `NoteCoverMotionTest` 5/0 (classic-добавление 6 кадров при пороге 5 — медленный эмулятор); `NoteCoverShotsTest` 10/0. Числа: первая строка 316.0 dp, плашка 292.0 dp, подложки 1.000 / 0.721 / 0.403, блок R29 200.0 dp. Оркестратор: `compileDebugAndroidTestKotlin` зелёный. `note-cover-design-diff.md` обновлён под R23–R29 (`msg-qa-3`). Коммит `a544529 feat(editor): note cover from Unsplash` — по команде пользователя («Коммит обложки, потом новая ветка», 2026-12-08).
- [ ] Этап 2

### Chunk 8 — требования Unsplash для production (после коммита обложки)

Источник: чат «Unsplash Production Approval Setup» (2026-12-08). Заявка на production подана, статус «In Review». Ключ остаётся в APK, прокси не делаем (решение пользователя).

- [x] feature: подпись «Photo by <автор> on Unsplash» / «Фото: <автор> на Unsplash». Две ссылки по частям строки: имя ведёт на `withUnsplashUtm(cover.authorUrl)`, при пустом `authorUrl` имя без ссылки; «Unsplash» всегда ведёт на `UnsplashHomeUrl`. Вид плашки после R27 не меняется: одна строка, многоточие только у имени. У каждой ссылки своя зона нажатия. Тесты на оба тапа, golden обложки. — Принято 2026-12-08 ~21:05 (`report-feature-10`). Плашка — `Row` из частей шаблона (`attributionParts` режет сырой шаблон по `%1$s`/`%2$s`), одна зона 48dp с попаданием по x в диапазон имени или бренда, у каждой части свой узел TalkBack `Role.Button` с подписью. Новые строки `cover_attribution_brand` (непереводимая), `cover_attribution_author_action`, `cover_attribution_unsplash_action`. `NoteEditorCoverLayerTest` +7 (41), 13 падали до правки. Оркестратор: `compileDebugKotlin` + `verifyRoborazziDebug --tests 'app.tessera.ui.editor.*'` — `>> gw тесты: всего 1254, упало 12, ошибок 0, пропущено 0; классов 108`, все 12 — `NoteCoverScreenshotTest` (меняется только текст подписи, compare просмотрены); golden записаны — 12, упало 0.
- [x] qa: instrumented-тест с fake Unsplash — после тапа по фото уходит GET на `links.download_location` (Trigger downloads). — Принято 2026-12-08 ~21:45 (`report-qa-4`). `NoteCoverTriggerDownloadTest`: настоящий `CoverPhotoRepositoryImpl` за делегатом `FakeCovers.delegate`, ответы — перехватчик OkHttp без сети (cleartext на 127.0.0.1 запрещён политикой приложения). Лог: ровно один `GET /photos/qa-r33/download?ixid=qa-ixid-r33` с `Authorization: Client-ID test-key` и `Accept-Version: v1` через 50–58 мс после тапа; под временной мутацией (без `trackDownload`) тест падает, прод возвращён (`NoteEditorViewModel.kt` чистый). `NoteCoverAttributionTest` (R32, 4 варианта скина и темы): имя → профиль с UTM, «Unsplash» → главная с UTM, тапы на 6dp выше — свои ссылки, при пустом `authorUrl` имя без ссылки. На `emulator-5580`: R33 1/0, R32 4/0, `NoteCoverAppTest` 7/0, `NoteCoverShotsTest` 10/0, `NoteCoverViewerTest` 2/0. `CoverQa`, `NoteCoverAppTest`, `NoteCoverShotsTest`, `NoteCoverViewerTest` адаптированы под подпись из частей без ослабления. Оркестратор: `compileDebugAndroidTestKotlin` зелёный, тест и снимки `.claude/local/note-cover-ref/qa/c8/` просмотрены. Устарели строки 55–57 `docs/superpowers/qa/note-cover-design-diff.md` (поля и зона подписи) — открытый пункт.
- [x] Release на телефон — по команде пользователя («Коммит + релиз на телефон», 2026-12-08). Коммиты `229490f`, `7fd5c4b`, `e3d2fa3` (0.15.2 (30)), сборка установлена на Honor LDY-AN00. Сообщение отправлено в чат «Unsplash Production Approval Setup», чат ответил «больше ничего не нужно».

### Chunk 9 — ручки рамки (R34) и скрытое меню (R35)

Роль `feature`, продолжение цепочки note-cover (`1365fabc` → копия). Зона расширена: `core/preferences/**`, оба `FakeUserPreferences` (`test/fakes`, `SettingsViewModelTest`), `MainActivity.kt` (провайдер, как у R29). Решил оркестратор 2026-12-08.

Почему в note-cover, а не в menus-icons после Chunk 2. Так релиз 0.16.0 с правками не ждёт недоделанной замены иконок. У этого есть цена:
- menus-icons не закоммичен. Он заберёт коммиты note-cover только после коммита своей работы, по команде пользователя.
- Ожидаемые конфликты:
  - `SettingsScreen.kt` (иконка `Lucide.Info` у строки версии);
  - `ImageSelectionOverlay.kt` (иконка поворота);
  - этот план.
- Golden выделения картинки и настроек расходятся на обеих ветках. После слияния их перезаписывает оркестратор с фильтром, PNG не мержить.

- [x] R34: точки на середине дуги скругления, не обрезаются у краёв колонки. Защита R31б сохранена. Тест по пикселям, а не по bounds: картинка во всю ширину колонки, пиксели точки за краем колонки цвета `primary`. Ещё один тест — при нестандартном радиусе формы центр точки по формуле R34. Golden выделения картинки.
  Принято 2026-12-08 ~23:20 (`report-feature-11`, копия `8ef06605`).
  - Как сделано. Центры точек сдвинуты внутрь на `R − (R − s/2)/√2`; R — из той же формы, что у обводки. `clipToBounds()` заменён на `clip(OpenSidesClip(handlePx))`: окно по вертикали, по бокам запас на зону касания. Клип режет и hit-test, поэтому R31б держится. Предки оверлея (`NoteBody` в `Box` редактора) не клипуют, оркестратор проверил.
  - Тесты. `ImageHandlesTest` +3 (пиксели `primary` за обоими краями колонки; центр при радиусах 20dp и 5dp), все падали на старом коде. Ожидания двух тестов поправлены под новую геометрию без ослабления.
  - Golden. Кадров с выделенной картинкой среди golden нет, корзина пуста.
  - Устройство. На `emulator-5580` не проверено: system_server уходил в ANR под нагрузкой. Проверить на телефоне после сборки.
- [ ] R35: 10 тапов по версии открывают шторку «Скрытые настройки», 9 тапов — нет. Строка без ripple, роли и действия TalkBack, в обоих скинах. Переключатель «Скрыть подпись Unsplash», по умолчанию выключен, локальный, значение есть на первом кадре. Включён → подписи на обложке нет в обоих режимах. Тесты:
  - `SettingsScreen`: 9 и 10 тапов, тогл;
  - VM;
  - репозиторий: дефолт и запись;
  - `NoteEditorCoverLayerTest`: подписи нет в обоих режимах и на первом кадре.

  Скриншот-тест шторки, light и dark. Строки en и ru — 3 ключа.
  Принято 2026-12-08 ~23:20.
  - Как сделано. `coverAttributionHidden` повторяет `coverGradient`: DataStore, boot-кэш, `LocalCoverAttributionHidden`. Гейт стоит в `CoverAttributionHost`: `visible && !hidden`. Тапы по версии идут через `pointerInput` в `modifier`. Шторка — `HiddenSettingsSheet.kt`, иконка `Lucide.EyeOff`; при слиянии с menus-icons её нужно перевести на `TesseraIcons`.
  - Вне зоны принята строка проводки в `NotesNavGraph.kt`. `labeled` в `AppearanceScreen.kt` стал `internal`.
  - Тесты. `SettingsHiddenMenuTest` (8) и `NoteEditorCoverLayerTest` +4, проверены временными поломками кода; ещё тесты VM и репозитория. Сброс счётчика тестом не покрыт.
- [x] Оркестратор: дифф, compile, verify классов среза, golden с фильтром, проверка на устройстве.
  - Прогон: `verifyRoborazziDebug` по `ImageHandlesTest`, `NoteEditorImageSelectionTest`, `NoteEditorCoverLayerTest`, `SettingsHiddenMenuTest`, `HiddenSettingsSheetScreenshotTest`, `SettingsViewModelTest`, `UserPreferencesRepositoryTest`, `SettingsScreenshotTest`, `AppearanceScreenScreenshotTest`, `NoteCoverScreenshotTest`, `NoteBodyImageScreenshotTest` — `>> gw тесты: всего 139, упало 12, ошибок 0, пропущено 0; классов 12`. Это 2 новых golden шторки и 10 старого долга настроек, долг не перезаписан.
  - Golden. `recordRoborazziDebug --tests 'app.tessera.ui.settings.HiddenSettingsSheetScreenshotTest'` — 2, упало 0; оба снимка просмотрены.
  - Устройство, `emulator-5580`, debug-сборка. 9 тапов по версии — шторки нет; 10 — «Hidden settings». Тогл включён → обложка из Unsplash (Robert Lukeman) без подписи, узлов подписи в дереве нет.
  - После проверки: `show_ime_with_hard_keyboard` возвращён в 0, приложение удалено, эмулятор погашен.
- [x] Телефон: release 0.16.0 (31) по команде пользователя, коммит `61a1203`, установлен 2026-12-08 23:40. R34 (точки на картинке во всю колонку) и R35 на телефоне проверяет пользователь.

### Финал (оркестратор)

- [x] Полный прогон `gw.sh :app:compileDebugKotlin :app:verifyRoborazziDebug --rerun` (2026-12-08 ~13:50, до правок финального ревью) — `>> gw тесты: всего 2788, упало 10, ошибок 0, пропущено 0; классов 263`. Все 10 — golden `ClassicSettingsScreenshotTest` ×4 и `SettingsScreenshotTest` ×6, красные и на базе: старый долг, не перезаписаны.
- [x] Финальное ревью — новая сессия `review` (`report-review-final`): 0 блокеров, 2 «заметно» — клип `Box` редактора срезал кнопку поворота первой картинки у заметок без обложки; classic-топбар менял цвет ступенькой. Обе подтверждены чтением кода, исправлены feature (`msg-feature-5` → `report-feature-6`): клип только у хоста подписи; `classicContainerColor` идёт от `surface` к прозрачному по `coverProgress`. Уточнение оркестратора: classic-ветка `TesseraTheme` выходит до `background = surfaceContainer` (`Theme.kt:122–142`), в базовой M3-схеме `background == surface`, поэтому ступенька в classic по умолчанию на экране не видна; правка — страховка для схем, где они различаются. Новые тесты `NoteEditorImageSelectionTest` (1) и три classic-теста в `NoteEditorCoverLayerTest`; три из четырёх падали до правки. Feature: `verify ui.editor.*` — 1218, упало 0. Оркестратор сам после всех правок: `compileDebugKotlin` + `verifyRoborazziDebug --tests 'app.tessera.ui.editor.*'` — `>> gw тесты: всего 1218, упало 0, ошибок 0, пропущено 0; классов 105`.
- [x] Приёмка правок оркестратором: `verifyRoborazziDebug` по `NoteEditorCoverLayerTest`, `NoteEditorImageSelectionTest`, `NoteCoverScreenshotTest`, `CoverVisibilityTest` — 42, упало 0. Флейк `the_attribution_names_the_new_author_once_the_new_photo_failed_to_load` (1 из 4 у оркестратора, 1 из 7 у feature): ошибка Coil приходила из IO-потока позже виртуальных часов теста. Оркестратор поправил тест: загрузчик Coil с перехватчиком, который сразу отдаёт `ErrorResult` (как соседний тест). После правки класс 5 раз подряд — 21, упало 0.
- [x] На устройстве (`emulator-5580`, Pixel_9_Pro API 36, родной 1280x2856): первые два прогона упали целиком из-за эмулятора (ANR SystemUI и лаунчера после холодного старта, затем `Dropped event because it is stale` и «no focused window»; падал и не связанный с экраном `NativeEditorTopInsetTest`). После чистого перезапуска: `NoteCoverAppTest` + `NoteCoverViewerTest` + `NoteCoverMotionTest` + `NoteCoverShotsTest` + `NativeEditorTopInsetTest` — `>> gw тесты: всего 30, упало 1`. Упал `NativeEditorTopInsetTest#theStartHandleDraggedIntoTheStripSelectsThereWithoutScrolling`. В трёх прогонах он падал по трём разным причинам: долгое нажатие не выделило слово, ручка не дотянулась до строки, `InterruptedIOException` в shell. Отдельно метод — 0 из 2; класс целиком — 7, упало 0. Повтор на свежем эмуляторе (16:00): класс ещё 2 раза — 7, упало 0 оба раза; метод отдельно — зелёный. Итого метод: 4 зелёных из 7; все 3 падения — на эмуляторе, который до того 1,5 ч гонял тесты и дважды ловил ANR. Движок и тест не менялись с приёмки Chunk 3 (тогда 7 из 7). Флейк под деградацией эмулятора; кандидат — устойчивость `input swipe` в тесте ручки.
- [x] Главный сценарий через adb на debug-сборке: создать заметку, «⋯» → «Add cover», шторка открывается сразу на первом пресете, без ключа — «Unsplash isn't set up», Back закрывает шторку, заметка сохранена. Снимки — `.claude/local/note-cover-ref/final/`. Выбор настоящего фото не проверен: в debug нет ключа Unsplash (открытый вопрос — спека, раздел 12). Устройство возвращено (`restore-device.sh`), `app.tessera` удалён, эмулятор освобождён в 15:41.
- [x] advisor (2026-12-08 ~15:45): свой прогон `ui.editor.*`, честные счёты по `NativeEditorTopInsetTest`, в отчёте первым — без ключа Unsplash фичей пользоваться нельзя. Отчёт пользователю — 2026-12-08.

## 6. Строки

Раздел 9 спеки, 23 ключа (`editor_cover_*` ×4, `cover_attribution`, `cover_picker_*` ×9, `cover_photo_description`,
`cover_preset_*` ×8), en в `res/values/strings.xml`, ru в `res/values-ru/strings.xml`.

## 7. QA и финал

Chunk 6 и «Финал» выше.

## 8. Открытые вопросы и кандидаты

Открытые вопросы — спека, раздел 12 (ключ и апрув `build.gradle.kts`, прокси, деплой правил до сборки, перенос другим
клиентом, `isPinned` / `pinned` в правилах).

Кандидаты на уборку — спека, раздел 11.

Добавлено 2026-12-08:
- Кандидат-баг 3: поле поиска шторки теряет символ при вводе через `adb input text` (Chunk 6 — «zz» из «zzzz», Chunk 7 — «zzz»). Не установлено, тестовый это артефакт (ввод до фокуса) или продукт (значение ходит через `StateFlow` VM). Тест теперь вводит `zqxj`, чтобы следующий случай показал, какая буква пропала.
- Капли выделения и меню платформы над выбранной картинкой стоят по краям абзаца (`ObjectSpan.getSize` = ширина абзаца), на `master` так же. Не меняли; спрятать — по слову пользователя.
- Кнопка поворота прыгает на ~47 dp, когда верх выбранной картинки пересекает верхнюю грань окна (R31: над картинкой ↔ прижата к окну). На телефоне не проверено.
- Ложные комментарии: `NoteBody.kt:455` (`// mockup .cb radius, as EditorCheckboxTheming`), KDoc и `// Rotate button centered above the top edge.` в `ImageSelectionOverlay.kt`.
- Подложки чипов, даты и «+» при p = 1 остаются на живом фоне шапки (R23 гасит только фото).
- Переключение «Градиента обложки» при открытом редакторе не проверено тестом.
- `firestore.rules` с полем `cover` не задеплоены: до деплоя не делиться заметками с обложкой на живом Firestore.
