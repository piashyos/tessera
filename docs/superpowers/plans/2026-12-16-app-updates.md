# Обновления приложения из релизов GitHub — план

> Исполняет команда сессий (`/feature-team`): оркестратор, роли `data` → `feature` → `qa`, `review` после каждого среза.
> Чекбоксы ставит оркестратор при приёмке, с числами.

**Цель:** Tessera сама находит новый релиз на GitHub, показывает его строкой в настройках и пунктом в шторке, качает
APK с прогрессом, проверяет его и открывает системный установщик.

**Архитектура:** доменная модель и интерфейс репозитория → singleton-репозиторий в `data/update` со своим scope
(скачивание переживает лист и экраны) → корневой ViewModel в `ui/update` держит лист и триггеры, отдаёт состояние
через `CompositionLocal` настройкам и шторке → лист на `TesseraBottomSheet` в корне навигации.

**Стек:** Kotlin, Compose M3, Hilt, OkHttp 4.12 + `org.json`, DataStore Preferences, FileProvider, PackageManager.

---

## 1. Источники

- Спека: `docs/superpowers/specs/2026-12-15-app-updates-design.md` — R1–R41, П-1…П-18 (принята оркестратором 2026-12-16 00:07).
- Макета нет: `design/mockups/screens/` удалены коммитом f9d9a8e. Фича «без макета», визуал — по спеке и соседям
  (`SettingsScreen`/`SettingsRow`/`SyncStatusRow`, `TesseraNotesDrawer`/`TesseraDrawerItem`, `TesseraBottomSheet`).
  Кадров `mockup-shot.sh` нет; кадры сверки — golden Roborazzi раздела 5 и скрины `qa` с устройства.
- Разведка кода: `/Users/vorislove/Documents/work/pet/notes/.claude/local/app-updates/recon.md` (11 разделов, file:line).
- Релизы: `github.com/piashyos/tessera`, тег `v<versionName>`, ассет `tessera-<versionName>.apk`, поле `digest` = `sha256:…`.

## 2. Спека против макета, как делаем

Макета нет — расхождений нет. Слова пользователя:
- 2026-12-15 23:31 — запрос (спека §1). «на пунктом» = «над пунктом» — П-6.
- 2026-12-15 23:33 — «Скачивать в приложении (Recommended)»: апрув одной строки `REQUEST_INSTALL_PACKAGES` в манифесте (R41).

## 3. Решения

**D1. Домен** — `domain/model/AppUpdate.kt`, без Android:
- `AppRelease(version: String, apkUrl: String, sizeBytes: Long, sha256: String?, notes: String)`.
- `AppUpdateState` sealed: `None` · `Available(release)` · `Downloading(release, downloadedBytes, totalBytes, verifying: Boolean)` ·
  `Ready(release, apkPath: String)` · `Failed(release, reason)` (`reason`: `Network` · `Space` · `Corrupt`) ·
  `SignatureMismatch(release)`.
- Чистые функции с unit-тестами: разбор и сравнение версий `v<a>.<b>.<c>` числами по сегментам (R3); годность релиза —
  не draft, не prerelease, ассет `.apk` по `https://` (R3); решение проверки файла (R25, R26): размер → `digest` →
  пакет `app.tessera` → ключ; «другой ключ» только если обе подписи прочитаны и различаются.

**D2. Репозиторий** — интерфейс `domain/repository/AppUpdateRepository`:
`state: StateFlow<AppUpdateState>`, `suspend fun refresh()` (тихая проверка с троттлингом, R1, R2),
`fun startDownload()` (одно скачивание на два вызова, R19; он же «Повторить»), `fun cancelDownload()` (R20),
`fun setSheetOpen(open: Boolean)` (R6). Проверку файла и ключа (R25, R26) репозиторий делает сам после скачивания.
Реализация `data/update/AppUpdateRepositoryImpl` — `@Singleton` со своим `CoroutineScope(SupervisorJob() + Dispatchers.IO)`,
а не `viewModelScope`: скачивание живёт при закрытом листе и уходе с экрана (R21, П-12). Это причина для гейта 4.
Биндинг — `core/di/AppUpdateModule.kt`, репозиторий собирается руками в `@Provides`, как `CoverPhotoRepositoryImpl`
в `UnsplashModule` (base URL инжектится — MockWebServer в тестах).

**D3. Сеть** — `data/update/`:
- Фабрика `newGitHubClient()`: connect 10 с, read 30 с, **без `callTimeout`** (25 МБ не уложатся), `followRedirects(true)`
  (ассет редиректит на другой хост), `followSslRedirects(false)` (только https), `CookieJar.NO_COOKIES`,
  `User-Agent: Tessera/<BuildConfig.VERSION_NAME>`. С `newUnsplashClient` не копировать.
- Квалификаторы `@GitHubHttp` (клиент) и `@GitHubApiBaseUrl` (`https://api.github.com/`). Неквалифицированный
  `OkHttpClient` занят Drive (`DriveModule.kt:17`).
- Клиент `@GitHubHttp` отдаёт **отдельный** модуль `core/di/AppUpdateNetworkModule.kt` и только его: фикстура `qa`
  заменяет его `@TestInstallIn` клиентом с интерсептором (JSON релиза `v99.0.0` + замедленное тело из файла). Разбор,
  хранение, запись и проверка файла на устройстве остаются боевыми. Интерфейс «источника релиза» не вводим.
- Запрос `GET repos/piashyos/tessera/releases/latest`. Ответ сервера с любым кодом (200/403/404/429/5xx, нечитаемый
  JSON) — «сервер ответил»: сдвигает отсчёт (R1), релиз меняет только 200 с годным релизом или «обновления нет» (R5).
  Нет ответа (IOException, таймаут) — отсчёт не сдвигается (R1). Разбор — `org.json` по образцу `UnsplashParser`.
- Вызов — `suspendCancellableCoroutine` + `enqueue` + `invokeOnCancellation`, как `CoverPhotoRepositoryImpl.kt:71-94`.

**D4. Хранение** — `data/update/AppUpdateStore`, свой DataStore `app_update` (образец `DriveFolderCache`):
`last_answer_at` (Long, мс), `release` (JSON сохранённого релиза: версия, размер, sha256, URL, тело),
`signature_mismatch_version` (String). Время — `core/util/Clock`. В `UserPreferences` не кладём.

**D5. Файлы** — каталог `filesDir/updates/` (не `cacheDir`: система чистит кэш, а R28 требует пережить смерть процесса).
Во время скачивания — `tessera-<version>.apk.part`, после проверки — атомарный `renameTo` в `tessera-<version>.apk`
(образец `DriveImageDownloader`). Запись потоком с прогрессом, не `bytes()` в память. На старте репозитория:
удалить `*.part` (R33); удалить APK, чья версия ≤ установленной или ≠ сохранённому релизу (R34, R6); APK сохранённого
релиза с верным размером → `Ready` без нового скачивания (R28). FileProvider: в `res/xml/file_paths.xml` строка
`<files-path name="updates" path="updates/" />` (зона `feature`, Chunk 3). Имя каталога `updates` — одно на оба слоя.

**D6. Пакет и подпись** — интерфейс `data/update/AppPackageInfo` (две реализации: Android и фейк в тестах):
`installedVersionName(): String?`, `installedSigners(): Set<String>?`, `archive(path): ArchiveInfo?` (`packageName`,
`signers: Set<String>?`; подписи — SHA-256 сертификатов в hex). Android-реализация: API 28+ `GET_SIGNING_CERTIFICATES`
(`signingInfo`), ниже — `GET_SIGNATURES`. `signingInfo` у архива на части API приходит `null` → «не прочитано»
(установщик открывается, R25). Боевой ридер проверяет `qa` на устройстве первым пунктом Chunk 4.
Установленная версия — `versionName` из PackageManager, как `SettingsScreen.kt:446-450`.

**D7. Место** — до запроса `usableSpace` каталога загрузок < размера ассета → `Failed(Space)`, запросов 0 (R31).
`IOException` с ENOSPC во время записи → тоже `Space`. Шов для тестов — параметры конструктора с боевым дефолтом
(`freeSpace: (File) -> Long`, открытие потока записи), не новые интерфейсы.

**D8. Троттлинг и запреты** — 15 минут от последнего ответа сервера (R1). Одна проверка за раз. Во время скачивания
и при открытом листе `refresh()` — no-op (R6). Новый релиз Y новее скачанного X при закрытом листе → файл X удалён,
состояние `Available(Y)` (R6). Ошибка скачивания живёт в памяти процесса; после перезапуска — `Available` (R32).
«Другой ключ» хранится по версии релиза и сбрасывается релизом новее (R27).

**D9. Триггеры** — корневой `ui/update/AppUpdateViewModel` (`@HiltViewModel`), создаётся в `NotesNavGraph`, как
`TagAppearanceViewModel` (`NotesNavGraph.kt:51`). Передний план — composable-наблюдатель `ON_START` на
`LocalLifecycleOwner` в корне (образец `OnStop`, `NoteBody.kt:516-526`) → `vm.onForeground()` → `refresh()`.
Вход в настройки — `LaunchedEffect` в `settingsDestination` → тот же `refresh()`. `ProcessLifecycleOwner` не берём:
`lifecycle-process` нет в `libs.versions.toml`, новая зависимость — только по апруву. Robolectric-тест R1 хостит
composable-наблюдатель сам (`hilt-android-testing` объявлен только для androidTest, Hilt в unit-тестах не используется).

**D10. Доставка состояния** — `CompositionLocal` `LocalAppUpdate` в `ui/update` (`AppUpdateUi(state, onOpenSheet)`,
дефолт — «обновления нет», no-op), провайдится в `NotesNavGraph` рядом с `LocalTagAppearances`. Читают строка
настроек и шторка. Почему не параметры экрана: шторку вызывает `NotesListScreen` с большим `NotesListState`
(recon §2), протаскивать дорого; один механизм на оба места. `SettingsViewModel` и `NotesListViewModel` не меняются
(первый общий с Appearance, R13 открывает лист без настроек). Дефолт Local — существующие тесты и golden не меняются (R8, R12).

**D11. Лист** — `ui/update/AppUpdateSheet.kt` на `TesseraBottomSheet`, один на приложение, в корне `NotesNavGraph`
поверх `NavHost`. Видимость — в корневом VM (`sheetOpen`), он же зовёт `repository.setSheetOpen` (R6). Двойной тап —
один лист (R11, R13): открытие идемпотентно. Тело: заголовок, строка «Установлена · Размер», прокручиваемый список
изменений (`weight` + `verticalScroll`), закреплённый низ с кнопкой/прогрессом/текстом (R15). Смена фаз —
`AnimatedContent` с проявлением и `SizeTransform` (R36). Прогресс — M3 `LinearProgressIndicator(progress = { … })`
(R18, R38: `ProgressBarRangeInfo`).

**D12. Установщик** — только в UI. `Intent(ACTION_VIEW)` + URI от FileProvider (`${applicationId}.fileprovider`, путь
`updates/`), тип `application/vnd.android.package-archive`, `FLAG_GRANT_READ_URI_PERMISSION`,
`try/catch ActivityNotFoundException`. **Без `resolveActivity`/`queryIntentActivities`**: на API 30+ без `<queries>`
они пусты, а `<queries>` ломает R41. Разрешение — `packageManager.canRequestPackageInstalls()`; «Разрешить» —
`Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` с `package:app.tessera` (R29).
**Автозапуск — разовые события, не условие от состояния** (иначе «Отмена» в установщике → RESUMED → установщик
снова, R24 упадёт). Событие А: переход `Downloading → Ready` при открытом листе и RESUMED (R22, R23). Событие Б:
возврат с системного экрана разрешения с выданным разрешением (R29). Всё прочее — только по кнопке «Установить».
Тест `feature`: автозапуск, пауза и возврат — второго `startActivity` нет.

**D13. Список изменений** — разбор тела чистый, в `core/text/ReleaseNotes.kt` (без Compose: в `core/text` Compose
запрещён): блоки `Heading` / `Bullet` / `Paragraph` с инлайн-отрезками bold/italic, `` `код` `` → текст,
`[текст](url)` → текст; раздел `## Install` (регистр не важен) до следующего `## ` или конца — выброшен (R16, R17).
Инлайн — через существующий `core/text/notedoc/InlineMarkdown`, если его API отдаёт отрезки с метками; нет — свой
минимальный разбор (решение роли — строкой в отчёте). Маппинг в `AnnotatedString` — в `ui/update`.

**D14. Манифест** — одну строку `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />`
вносит оркестратор (апрув 2026-12-15 23:33), `journal.sh правка`. Больше в манифесте ничего (R41).

**D15. Визуал** — строка настроек `ui/settings/components/UpdateRow.kt` по образцу `SyncStatusRow` (`SettingsRow` +
`trailing`): иконка `TesseraIcons.ArrowUp`, шеврон `SettingsChevron()`, в «скачивается» — определённое кольцо
M3 `CircularProgressIndicator(progress = …)` размером как `RowSpinner` (20 dp). Ставится в группу «О приложении»
между строкой версии и «Лицензиями» — сегменты соседних строк не меняются. Строка версии не трогается (R9).
Пункт шторки — `TesseraDrawerItem(trailing = пилюля)` в футере `TesseraNotesDrawer` над «Настройки». Пилюля —
приватный composable по образцу приватного `RoleBadge` (`MembersSheet.kt:313-339`): `labelMedium`, цвета из
`colorScheme`, форма из `MaterialTheme.shapes`/`TesseraShape`. Появление строки и пункта — `AnimatedVisibility`
(`expandVertically + fadeIn` / `shrinkVertically + fadeOut`, `TesseraMotion.smoothSpring()`), первый кадр с известным
обновлением — без анимации входа (R35, R37).

### Решения оркестратора

| Дата | Решение | Почему |
| --- | --- | --- |
| 2026-12-16 | Роль `ui` не нужна: пилюля, кольцо и полоса — локальные composable, общих `Tessera*` не трогаем | правило 5; реестр ниже |
| 2026-12-16 | Каталог загрузок `filesDir/updates/`, не `cacheDir` | R28: файл переживает смерть процесса; кэш чистит система |
| 2026-12-16 | Фикстура on-device — подмена `@GitHubHttp OkHttpClient` из отдельного модуля, без интерфейса источника | меньше кода; разбор и запись на устройстве боевые (advisor) |
| 2026-12-16 | Передний план — наблюдатель `ON_START` в корне Compose, не `ProcessLifecycleOwner` | новая зависимость `lifecycle-process` — только по апруву |
| 2026-12-16 | Состояние экранам — `LocalAppUpdate`, не параметры | шторка без протаскивания через `NotesListState`; один механизм |
| 2026-12-16 | Автозапуск установщика — два разовых события | R24: «Отмена» в установщике не должна переоткрывать его |
| 2026-12-16 | Иконка строки — `TesseraIcons.ArrowUp` | R7 запрещает `Download`; стрелка вверх — «обновить» |
| 2026-12-16 | Строку манифеста вносит оркестратор | манифест ничей; апрув пользователя на одну строку |
| 2026-12-16 | Кнопки листа: действия (Скачать, Установить, Разрешить, Повторить) — filled `Button`, «Отменить» — `OutlinedButton`, все во всю ширину | макета нет; основное действие — filled по M3, отмена вторична (вопрос feature, report-feature-2) |
| 2026-12-16 | Хост-сценарии qa (`AppUpdateDeviceTest`, `AppUpdateShotsTest`, «чужие» методы `AndroidAppPackageInfoDeviceTest`) идут только с `-e appUpdates device` (`assumeTrue`) | им нужны `pm clear`, `appops`, push «чужой» и убийство процесса; в общем `connectedDebugAndroidTest` они честно пропускаются, ассерты внутри не ослаблены (report-qa-0) |
| 2026-12-16 | R36: тест проверяет, что на промежуточном кадре обе фазы в дереве; прозрачность не меряем | alpha в semantics не видна; AnimatedContent держит обе фазы только во время перехода |

## 4. Реестр компонентов

| Элемент | Поиск (codebase-memory) и что нашёл | Решение | Роль |
| --- | --- | --- | --- |
| Строка «Доступно обновление» | `SettingsRow`, `SyncStatusRow`, `SettingsChevron`, `RowSpinner` (recon §1) | новый `ui/settings/components/UpdateRow.kt` на `SettingsRow` + `trailing`, как `SyncStatusRow` | feature |
| Кольцо прогресса в строке | `RowSpinner` (приватный, неопределённый `CircularProgressIndicator` 20 dp) | M3 `CircularProgressIndicator(progress = …)` 20 dp внутри `UpdateRow` | feature |
| Пункт шторки | `TesseraDrawerItem(trailing)` (`TesseraDrawerShell.kt:147-213`) | берём как есть, `trailing` = пилюля | feature |
| Пилюля версии | Badge/Dot/Pill общих нет; приватный `RoleBadge` (`MembersSheet.kt:313-339`) | приватный composable в `TesseraNotesDrawer.kt` по образцу `RoleBadge` | feature |
| Лист обновления | `TesseraBottomSheet` (`TesseraBottomSheet.kt:32-88`), `TesseraDialog` без слота контента | `TesseraBottomSheet` | feature |
| Кнопки листа | ищи в `ui/**` листы с кнопкой действия (`ShareSheet`, пикер обложки) | как у соседнего листа; общий компонент не создаём | feature |
| Полоса прогресса | линейного прогресса в проекте нет | M3 `LinearProgressIndicator` напрямую | feature |
| Анимация появления | приватный `RevealVisibility` (`AppearanceScreen.kt:282-289`) | `AnimatedVisibility` с той же спекой напрямую; хелпер не выносим (кандидат на уборку) | feature |
| `UpdateVisibility` (ui/update) | добавлен в Chunk 2: общий для строки и пункта шторки | оставляем: держит последнее видимое состояние на время ухода (`rememberLastVisible`); строка добавлена по review-2, 2026-12-16 | feature |
| Запуск установщика и экрана разрешения (`ui/update/ApkInstaller.kt`) | `openWebLink` (`LinkOpening.kt:14`: `ACTION_VIEW` в try/catch, при ошибке Toast); FileProvider-URI в `NoteEditorScreen.kt:986` (камера) | свой файл: другой интент (тип APK, grant read, экран `MANAGE_UNKNOWN_APP_SOURCES`) и другая реакция на ошибку; authority строкой второй раз — кандидат на уборку (review-3 п.8), добавлено 2026-12-16 | feature |
| Разовые события установки (`rememberInstallController`, `InstallController`) | наблюдатели жизненного цикла `OnStop` (`NoteBody.kt:516-526`), `OnForeground` (ui/update) | новый composable в `ui/update/AppUpdateInstallEffects.kt`: события А и Б по D12, добавлено 2026-12-16 (review-3 п.7) | feature |
| Фазы листа (`SheetPhase`) | содержимое листов `ShareSheet`, пикер обложки — кнопка во всю ширину | приватные `PhaseColumn`/`PhaseMessage`/`ActionButton` в `ui/update/SheetPhase.kt`, общий компонент не создаём, добавлено 2026-12-16 (review-3 п.7) | feature |
| Мягкий край списка изменений (R45, П-21) | маска обложки `NoteCoverLayer` (DstIn), хвост шапки обложки (12ffa12); роль ищет готовое затухание края в `core/ui` | готовое есть — берём; нет — приватный модификатор в `ui/update/ReleaseNotesList.kt`, в `Tessera*` не выносим (одно место), добавлено 2026-12-16 | feature |
| Разбор тела релиза | `core/text/notedoc/InlineMarkdown`, `MarkdownPreview` (плоский текст карточек) | новый чистый `core/text/ReleaseNotes.kt`, инлайн — через `InlineMarkdown`, если подходит | feature |
| HTTP-клиент GitHub | `newUnsplashClient`, `newLinkPreviewClient`, Drive `OkHttpClient()` | новая фабрика `newGitHubClient()` + `@GitHubHttp` | data |
| Хранилище | `UserPreferencesRepository`, `DriveFolderCache` | новый DataStore `app_update` по образцу `DriveFolderCache` | data |
| Атомарная запись | `DriveImageDownloader` (tmp + rename, но `bytes()` в память) | свой потоковый писатель с прогрессом в репозитории | data |

## 5. Срезы

Порядок: Chunk 1 (data) → review → Chunk 2 (feature) → review → строка манифеста (оркестратор) → Chunk 3 (feature) →
review → Chunk 4 (qa, устройство через очередь эмулятора) → финал. Пишущие роли по очереди: модуль один.

### Chunk 1 — data (`app-updates-data`, sonnet)
D1–D8. Зона: `domain/**`, `data/update/**`, `core/di/AppUpdate*Module.kt`, тесты в `app/src/test/.../{domain,data/update}`.
R этого среза — все unit:
R1 (троттлинг, отсчёт между запусками, попытка без ответа), R2 (каждый неудачный ответ не меняет сохранённое),
R3 (вся таблица), R4, R5, R6 (unit-часть), R18 (данные: прогресс растёт, при проверке — `verifying`), R19, R20, R21
(данные: `setSheetOpen(false)` не отменяет скачивание), R25 (решение), R26, R27, R28 (unit-часть), R30, R31, R32
(после перезапуска — `Available`), R33 (unit-часть), R34.
Готово, когда:
- [x] домен: модель, интерфейс, чистые функции версий/годности/проверки файла + unit (R3, R25, R26)
- [x] сеть: `newGitHubClient`, разбор JSON (draft, prerelease, ассеты, `digest`), `AppUpdateNetworkModule` отдельно от `AppUpdateModule`
- [x] репозиторий: проверка с троттлингом, сохранение, скачивание потоком в `.part` → проверка → rename, отмена, ошибки, уборка на старте + MockWebServer-тесты (образец `CoverPhotoRepositoryImplTest`)
- [x] таблица `R · тест` полная, прогон классов среза через `gw.sh`, модуль компилируется
- Принято 2026-12-16 01:22 (оркестратор): report-data-1 + правки review-1 (10 пунктов) report-data-2; compileDebugKotlin; domain.* + data.update.* --rerun → 233/0/0, классов 17.

### Chunk 2 — feature: индикаторы, триггеры, лист с релизом (`app-updates-feature`, sonnet)
D9–D11, D13, D15. Зона: `ui/update/**`, `ui/settings/**`, `ui/notes/components/TesseraNotesDrawer.kt`,
`ui/navigation/NotesNavGraph.kt`, `core/text/ReleaseNotes.kt`, `res/values{,-ru}/strings.xml`, тесты этих пакетов.
R: R1 (Robolectric: передний план и вход в настройки), R2 (Robolectric: 403 → строка видна, Toast нет), R7, R8, R9, R10,
R11, R12, R13, R14, R15, R16, R17, R35, R37, R38 (строка, пункт), R39, R40.
Готово, когда:
- [x] корневой VM, наблюдатель `ON_START`, `LocalAppUpdate`, лист в корне (фаза «доступно» со списком и кнопкой)
- [x] `UpdateRow` в «О приложении» на все 5 состояний; строка версии не тронута, `SettingsHiddenMenuTest` зелёный без правок
- [x] пункт шторки с пилюлей над «Настройки»; клик закрывает шторку и открывает лист
- [x] `ReleaseNotes` + unit на тело v0.17.1 и синтетику (R16, R17)
- [x] Roborazzi: строка (light/dark × обычный/классический), «скачивается» light, шторка (4 кадра + 30 папок), лист (4 кадра), шрифт ×1.3 — новые тесты без golden (golden пишет оркестратор); существующие golden настроек и шторки — verify зелёный (R8, R12)
- [x] строки раздела 6 спеки в `values` и `values-ru`
- Принято 2026-12-16 01:25 (оркестратор): report-feature-1; compileDebugKotlin; ui.update/ui.settings/ui.notes/ui.navigation/core.text --rerun → 960/0/0, классов 75; verifyRoborazzi 7 существующих классов → 79/0; golden 22 новых записаны. review-2: 0 блокеров / 3 заметно / 5 мелочь → правки в msg-feature-1 п.7 (сдаются с Chunk 3).

### Строка манифеста (оркестратор) — перед Chunk 3
- [x] `REQUEST_INSTALL_PACKAGES` (D14), `git diff 39983ba -- app/src/main/AndroidManifest.xml` — одна строка. Внесено 2026-12-16 00:45 (оркестратор)

### Chunk 3 — feature: скачивание и установка в листе (та же роль, `--resume`)
D11, D12. Зона Chunk 2 + `res/xml/file_paths.xml`.
R: R18 (Robolectric + MockWebServer `throttleBody`, проверка — полоса 1), R20, R21, R23, R24 (Robolectric: после
автозапуска пауза и возврат — второго `startActivity` нет), R27 (лист в состоянии ключа), R29 (UI: текст, «Разрешить»,
интент настроек; возврат с разрешением — событие Б), R30, R32 (лист после закрытия и открытия), R36, R38 (полоса),
R39 (тексты листа). R22 — логика события А Robolectric-тестом, само окно установщика → qa.
R42, R43 (добавлены продактом 2026-12-16 по review-3 п.5, П-19): Toast при недоступном установщике или экране разрешения — Robolectric/unit, on-device не воспроизводится.
Готово, когда:
- [x] фазы листа: кнопка → прогресс/«Отменить» → (проверка) → установщик | «Установить» | разрешение | ключ | ошибки с «Повторить»
- [x] запуск установщика по D12, события А и Б, `file_paths.xml`
- [x] Roborazzi новых фаз листа (light/dark) — без golden; тесты при остановленных часах (R36)
- [x] таблица `R · тест`, прогон через `gw.sh`
- Принято 2026-12-16 02:41 (оркестратор): report-feature-2 + правки review-3 (0/1/7) и свои F1–F3, R42/R43 (П-19) — report-feature-3, report-feature-4; compileDebugKotlin; ui.update/ui.settings/ui.notes/ui.navigation/core.text --rerun → 1012/0/0, классов 80; domain.* + data.update.* → 233/0; verifyRoborazzi 11 классов → 108/0; golden 7 фаз листа записаны (всего 29 в ui/update).

### Chunk 4 — QA (`app-updates-qa`, без --model)
Устройство — через `.claude/local/emulator-queue.md` (сейчас держит прогон journal).
- [x] первым: боевой `AppPackageInfo` на API эмулятора — подпись установленной и архива (своя/чужая) читается (D6, R25)
- [x] фикстура по спеке §4: `@TestInstallIn` замена `AppUpdateNetworkModule`, по умолчанию 404 (чужие instrumented-тесты не видят обновления), релиз `v99.0.0` включается из теста
- [x] on-device: R22, R24, R25 (чужая), R28, R29, R33, R18 (`screenrecord`), R41 (`aapt2 dump permissions`)
- [x] R1 подключение (review-2 п.3): после `pm clear` холодный старт без входа в настройки → фикстура получила запрос релиза, в шторке пункт с пилюлей `99.0.0`; вход в настройки → ещё запрос только после 15 мин (или без — по троттлингу)
- [x] скрины настроек, шторки, листа на устройстве: light/dark × обычный/классический, шрифт ×1.3; `docs/superpowers/qa/app-updates-design-diff.md`
- [x] устройство возвращено (wm, font_scale, `pm clear` только на эмуляторе, режим полёта выключен)
- Принято 2026-12-16 04:21 (оркестратор): report-qa-0, report-qa-1; emulator-5580 Pixel_9_Pro API 36. AndroidAppPackageInfoDeviceTest 6/6; R1, R18+R22, R25+R27, R33 — instrumented OK; R24 5/5, R28 4/4, R29 «выключено» 3/3 (r29b), R33 хост 4/4, R41 2/2. R29 событие Б — видео qa (`montage/r29-event-b.png`) и проверка оркестратора 04:06–04:19 (logcat: `PackageInstallerActivity` сам, +6,9 с после BACK, без нажатий). Вердикты хоста 25/28, 3 FAIL R29 — обвязка (разбор в report-qa-1). Кадры: 80, все 4 скина + light ×1.3; нет light-обычный 1.0 «разрешение»/«установить» и ru. Вопросы qa ×1.3 шторка и край списка изменений → product (msg-product-3).

### Chunk 5 — feature: правки после qa (`app-updates-feature`, sonnet, `--resume`)
Источник — report-product-3: П-20, П-21, R44 (заменяет R12), R45. Решил оркестратор 2026-12-16: мягкий край — приватный модификатор в `ui/update/ReleaseNotesList.kt` по образцу маски `NoteCoverLayer` (DstIn, offscreen-слой), если в `core/ui` нет готового затухания края; в общие `Tessera*` не выносится (одно место).
- [x] R45: маска 24 dp (`TesseraSpacing.xxl`) снизу, пока список не докручен, и сверху после прокрутки; сила растёт со скрытым остатком; короткое тело — без маски. Robolectric NATIVE пиксельный тест по «как проверить» R45; Roborazzi листа обновится (golden пишет оркестратор)
- [x] R44: Robolectric `fontScale = 1.3` — подпись пункта шторки в 2 строки без многоточия, пункт выше «Настройки», отступы как у «Настройки» (±1 dp); `fontScale = 1.0` — высота равна; Roborazzi-кадр шторки при ×1.3 (light, обычный)
- Принято 2026-12-16 08:17 (report-feature-5…8): ReleaseNotesFadeTest 8/0, мутанты bottom=maxValue и top=1f ловятся (2/8 красных каждый); +8 кадров фаз (classic, dark), +5 кадров R40 ×1.3 w360 en/ru; golden 13+1 в 04:56 и 13 в 08:15 (ui/update — 43 файла); флак AppUpdateDownloadFlowTest — узлы одним fetch, 3×6/0. Моя проверка: verifyRoborazziDebug по пакетам фичи --rerun → 167/0, классов 15; полный прогон 05:20 — 3169/1 (этот флак), весь verify зелёный.

### Финал
- [ ] шаг 8 команды: полный прогон, весь `verifyRoborazziDebug`, сам на устройстве, финальное ревью новой сессией, приёмка `product`

## 6. Строки

Ключи и тексты — спека §6, как есть: `update_available`, `update_row_subtitle`, `update_row_downloading`,
`update_row_ready`, `update_row_failed`, `update_row_signature`, `update_sheet_title`, `update_sheet_installed`,
`update_download`, `update_progress`, `update_cancel`, `update_install`, `update_permission_text`,
`update_permission_allow`, `update_error_network`, `update_error_space`, `update_error_corrupt`,
`update_error_signature`, `update_retry`, `update_installer_failed`, `update_permission_settings_failed` (два последних — П-19, 2026-12-16). В ru у `update_row_downloading` между числом и `%` — неразрывный пробел.
Размеры — `Formatter.formatShortFileSize` (П-18), своих строк единиц нет.

## 7. Гейты, QA, финал

Гейты review — шаг 6 команды. Особо для этой фичи: singleton-scope репозитория (D2) — осознанно; нет
`resolveActivity`/`<queries>` (D12); `callTimeout` у GitHub-клиента нет (D3); ничего не появляется без анимации.
QA — Chunk 4. Финал — шаг 8.

## 8. Открытые вопросы и кандидаты на уборку

Вопросы пользователю (работа идёт по дефолту):
- Спека §9: уведомление с прогрессом и скачивание после выгрузки процесса (`POST_NOTIFICATIONS`) — дефолт «без этого».
- Самообновление через `REQUEST_INSTALL_PACKAGES` запрещено политикой Google Play, а `tessera.md` упоминает Play.
  Если сборки пойдут в Play — фичу там надо выключать (например, флагом сборки) — решает пользователь.

Кандидаты на уборку:
- `RevealVisibility` (`AppearanceScreen.kt:282-289`) вынести в общий хелпер — сейчас дублируется спекой в `UpdateRow`/шторке.
- Кнопка «Проверить обновления», «пропустить версию», проверка отпечатка ключа до скачивания (спека §7).
