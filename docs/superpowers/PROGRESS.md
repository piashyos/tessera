# Tessera — Implementation Progress

**App name:** Tessera · **Package:** `app.tessera`

Tracks completed chunks of the [Tessera plan](plans/2026-06-14-android-notes.md).
Resume in a new session by reading this file + the plan, then continuing with the first **pending** chunk.

## Status

| # | Chunk | Status | Notes |
|---|-------|--------|-------|
| 1 | Project bootstrap | ✅ done | APK builds (`./gradlew :app:assembleDebug`). Wrapper @ Gradle 8.10.2. Commits `a47c8da`, `e54f090`. |
| 2 | Data layer (Room) | ✅ done | Entities, DAO, Room DB, DI, schema export, and 5 instrumented DAO tests added. `./gradlew :app:assembleDebug` and `./gradlew :app:connectedDebugAndroidTest` pass on emulator. |
| 3 | Domain + Repository (local-only) | ✅ done | Expanded to detailed TDD steps, added domain models, repository contracts/impls, local note mapper, Hilt repository bindings, and JVM tests for mapper/repository/use-cases. `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug` pass. |
| 4 | UI core: floating capsules + theme | ✅ done | Expanded to detailed TDD steps, added polished theme tokens, `FloatingCapsule`, `GlassFab`, `MarkdownText`, `capsuleScale`, a runtime showcase in `TesseraApp`, plus verification scaffolding: Compose UI smoke test, Roborazzi screenshot baseline, and Maestro emulator flow. `./gradlew :app:testDebugUnitTest`, `./gradlew :app:connectedDebugAndroidTest`, `./gradlew :app:recordRoborazziDebug`, `./gradlew :app:assembleDebug`, and `./scripts/run-maestro-smoke.sh` pass. |
| 5 | Notes list screen | ✅ done | Staggered grid, `SwipeableNoteCard` (anchoredDraggable reveal Pin/Delete), snackbar undo wired to soft-delete/restore, pull-to-refresh no-op surface. Instrumented `NotesListScreenTest` (FAB nav, swipe→pin, delete→undo→restore). `./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:assembleDebug` pass (9 instrumented). Note: Roborazzi `recordRoborazziDebug` fails on haze blur shader under Robolectric — UI covered by emulator tests instead. |
| 6 | Note editor screen | ✅ done | Autosave VM with debounce + flush-on-back, checklist pure helpers + interactive rows, markdown toolbar, tag chips picker, stateless `NoteEditorScreen`. Instrumented `NoteEditorScreenTest` (4 tests: title input, checklist toggle by index, back, pin). `./gradlew :app:connectedDebugAndroidTest` — 13 tests pass on emulator (Pixel 9 Pro AVD, API 16); `./gradlew :app:testDebugUnitTest` and `./gradlew :app:assembleDebug` — BUILD SUCCESSFUL. |
| 7 | Firebase Auth + Settings | ✅ done | Built on `AuthRepository`/new `AccountRepository`: `AccountSwitchDecision` + `HandleAccountSwitchUseCase`, `SignIn/SignOutUseCase`, `AccountRepositoryImpl` (+ `NoteDao.reassignAllNotes`/`deleteByOwner`), `SettingsState`/`SettingsViewModel`, stateless `SettingsScreen` + `AccountSwitchDialog`, settings nav route + top-capsule entry, en/ru strings. **Live auth wired:** `google-services` plugin enabled (`app/google-services.json` → project `notes-d3abc`), `FirebaseModule` (Auth+Firestore), Credential-Manager `AuthRepositoryImpl` (`GetGoogleIdOption` → Firebase `signInWithCredential`), `CurrentActivityHolder` set from `MainActivity`. JVM tests (`HandleAccountSwitchUseCaseTest`, `SettingsViewModelTest`) pass; instrumented `SettingsScreenTest` compiles (needs emulator). `./gradlew :app:assembleDebug` + `:app:testDebugUnitTest` pass. Manual device sign-in pending verification. |
| 8 | Firestore sync | ✅ done | TDD-step expansion written in plan. Added `RemoteNote` DTO + `NoteMapper.toRemote`/`toEntity(remote,…)`, `RemoteNotesDataSource` seam + `FirestoreNotesClient` (`users/{uid}/notes`, snapshot listener, tombstone batch-delete). Rewrote `SyncRepository`/`SyncRepositoryImpl`: `syncNow` (push pending non-blank → LWW merge pull), `observeRemote` (listener→merge, race-safe), `purgeTombstones` (30-day local+remote). Added `@HiltWorker` `SyncWorker`/`DeleteTombstonesWorker`, `SyncManager` (observes `currentUser`, enqueues/cancels work + listener), `WorkManagerModule`, `TesseraApplication` `Configuration.Provider` (lazy+guarded sync start), manifest removes default `WorkManagerInitializer`. No DB schema change (v1). Tests: JVM `NoteMapperTest` (remote helpers) + `SyncRepositoryImplTest` (push/pull/LWW/tombstone/race/tags/purge); instrumented `DeleteTombstonesWorkerTest`. `./gradlew :app:testDebugUnitTest` + `:app:assembleDebug` pass; `:app:connectedDebugAndroidTest` — 26 tests pass on emulator. Live multi-device Firestore verification deferred (needs real account + 2 devices). |

### Native editor (Aztec replacement)

| Этап | План | Статус | Заметки |
|---|---|---|---|
| 1 «Ядро» | [plans/2026-11-06-native-editor-phase1.md](plans/2026-11-06-native-editor-phase1.md) | ✅ done (2026-11-07) | спека `specs/2026-11-06-native-editor-design.md`; ветка `feature/native-editor` (не влита); за debug-флагом; QA `qa/native-editor-6b.md` |
| 2 «Объекты и переключение» | [plans/2026-11-07-native-editor-phase2.md](plans/2026-11-07-native-editor-phase2.md) | ✅ done (2026-11-08) | спека `specs/2026-11-07-native-editor-phase2-design.md`; картинки, таблицы, Aztec удалён, флага нет; QA `qa/native-editor-p2-images.md`, `qa/native-editor-p2-tables.md`; ветка не влита |

### Редактор и оформление (2026-11)

| Фича | План | Статус | Заметки |
|---|---|---|---|
| Касания вне текста, ручка вставки, меню «⋯» | [plans/2026-11-11-editor-touch-and-format-sheet.md](plans/2026-11-11-editor-touch-and-format-sheet.md) | ✅ done (2026-11-11), ждёт коммита | спека `specs/2026-11-11-editor-touch-and-format-sheet-design.md`; QA `qa/editor-touch-and-format-sheet.md`; ветка `feature/editor-touch-and-format-sheet` (не закоммичено) |
| Оформление тегов и папок | [plans/2026-11-11-tag-folder-appearance.md](plans/2026-11-11-tag-folder-appearance.md) | ✅ done (2026-11-12), ждёт коммита | спека `specs/2026-11-11-tag-folder-appearance-design.md`; QA `qa/tag-folder-appearance.md`; Room 7→8; правила Firestore — деплой пользователем |
| Шапка редактора, свайп в модалках, размытие 28dp | [plans/2026-11-12-editor-header-and-popup-gestures.md](plans/2026-11-12-editor-header-and-popup-gestures.md) | ✅ done (2026-11-12), влито в master | спека `specs/2026-11-12-editor-header-and-popup-gestures-design.md`; QA `qa/editor-header-and-popup-gestures-gestures.md`, `qa/editor-header-and-popup-gestures-design-diff.md`; ветка `feature/editor-header-and-popup-gestures` (влито) |
| Живой фон: градиент от касаний, размер зерна | [plans/2026-11-13-animated-background.md](plans/2026-11-13-animated-background.md) | ✅ done (2026-11-13), влито в master | спека `specs/2026-11-13-animated-background-design.md`; ветка `feature/animated-background` (влито) |
| Ссылки, карточки-превью, пикер иконок и эмодзи | [plans/2026-11-20-links-and-icon-picker.md](plans/2026-11-20-links-and-icon-picker.md) | ✅ done (2026-11-23), влито в master | спека `specs/2026-11-20-links-and-icon-picker-design.md`; QA `qa/links-and-icon-picker-design-diff.md`; ветка `feature/links-and-icon-picker` (влито); релиз 0.8.0 (18); Room 8→9; Mac-клиент — отдельная задача |
| Классический Material You (переключатель, M3 baseline, планшеты) | [plans/2026-12-01-classic-material-you.md](plans/2026-12-01-classic-material-you.md) | ✅ done (2026-12-02), влито в master | спека `specs/2026-12-01-classic-material-you-design.md`; ветка `feature/classic-material` (worktree); зависимость `material3.adaptive` 1.2.0 (апрув) |
| Классический Material You — полировка (плитки, пилюля поиска, настройки плитками) | [plans/2026-12-03-classic-material-polish.md](plans/2026-12-03-classic-material-polish.md) | ✅ done (2026-12-03), влито в master | спека `specs/2026-12-03-classic-material-polish-design.md`; QA `qa/classic-material-polish-design-diff.md`; полный unit+verify 2054/6 (6 — базовые `SettingsScreenshotTest`) |
| Оформление: скругления слайдеров зерна, анимированное появление строк по тоглам | [plans/2026-12-03-appearance-animated-reveal.md](plans/2026-12-03-appearance-animated-reveal.md) | ✅ done (2026-12-04), влито в master | спека `specs/2026-12-03-appearance-animated-reveal-design.md`; ветка `feature/appearance-animated-reveal` (worktree); полный unit 2072/0, verify 2072/10 (10 — базовые Settings-golden); релиз 0.11.2 (24) |
| Перетаскивание папок в боковом меню (порядок, подпапки между папками) | [plans/2026-12-04-folder-drag-reorder.md](plans/2026-12-04-folder-drag-reorder.md) | ✅ done (2026-12-05), ждёт коммита | спека `specs/2026-12-04-folder-drag-reorder-design.md`; QA `qa/folder-reorder-design-diff.md`; Room 9→10; ветка `feature/folder-reorder` (worktree) |
| Уборка после перетаскивания папок (прокрутка ящика, пикер, подпапки удалённой папки, мёртвый код) | [plans/2026-12-05-folder-cleanup.md](plans/2026-12-05-folder-cleanup.md) | ✅ done, ждёт коммита (2026-12-05) | спека `specs/2026-12-05-folder-cleanup-design.md`; тот же worktree `feature/folder-reorder`; QA `qa/folder-cleanup-qa.md` |
| Back из раздела во «Все заметки», фильтры поиска только внутри поиска | [plans/2026-12-04-list-back-and-search-scope.md](plans/2026-12-04-list-back-and-search-scope.md) | ✅ готово к коммиту (2026-12-05) | спека `specs/2026-12-04-list-back-and-search-scope-design.md`; ветка `feature/list-back-and-search-scope` (worktree), не закоммичено; QA `qa/list-back-and-search-scope-device.md`; итерация 2 (уборка, поиск открывается чистым, теги по разделу, лист по виду, удаление выбранного навсегда — только показанные заметки корзины): перенесено на `master` 08b906a; полный unit 2307/0, verify 2307/10 (10 — базовые Settings-golden); instrumented `SectionBackAppTest` 10/0 + `SearchScopeAppTest` 9/0 |
| Таблицы: формат текста в ячейках, выравнивание, выбор ячеек, компактные строки | [plans/2026-12-04-table-cell-formatting.md](plans/2026-12-04-table-cell-formatting.md) | ✅ done (2026-12-07), влито в master | спека `specs/2026-12-04-table-cell-formatting-design.md`; QA `qa/table-cell-formatting-qa.md`; ветка `feature/table-cell-formatting` (worktree); полный unit+verify 2345/10 (10 — базовые Settings-golden); instrumented `NativeTableFormatTest` + `…ShotsTest` + `NativeTableGestureTest` 18/0 |
| Обложка заметки из Unsplash: картинка над текстом, растворение в фон, шторка поиска | [plans/2026-12-07-note-cover.md](plans/2026-12-07-note-cover.md) | ✅ закоммичено (2026-12-08), включая Chunk 8 — подпись и Trigger downloads для production Unsplash; release 0.15.2 (30) на телефоне | спека `specs/2026-12-07-note-cover-design.md`; Room 10→11; ключ Unsplash в `local.properties` → `BuildConfig`; деплой правил — открытый вопрос; ветка `feature/note-cover` (worktree), спайк движка — `feature/note-cover-engine` (worktree) |
| Меню группами (M3 expressive) и иконки Fluent Filled по всему приложению | [plans/2026-12-08-menus-icons.md](plans/2026-12-08-menus-icons.md) | 🔄 в работе (2026-12-08) | спека `specs/2026-12-08-menus-icons-design.md`; данные не меняются; удаление Lucide и material-icons — по апруву; ветка `feature/menus-icons` (worktree) от `feature/note-cover` |

Legend: ✅ done · ⏳ in progress · ⬜ pending · ⚠️ blocked

## How to resume

1. Open this file. Find the first non-✅ chunk.
2. Open `plans/2026-06-14-android-notes.md` and read that chunk's tasks.
3. If chunk is not yet detailed at TDD-step granularity (Chunks 4–8), first expand it using the same style as earlier completed chunks.
4. Continue execution. After each completed chunk, update this table and commit.

## Environment

- macOS, Android SDK at `~/Library/Android/sdk`
- `google-services.json` is gitignored; user provides locally before Chunk 7.
