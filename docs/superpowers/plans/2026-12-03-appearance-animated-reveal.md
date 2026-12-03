# План: Оформление — скругления слайдеров зерна и анимированное появление строк

Спека: `docs/superpowers/specs/2026-12-03-appearance-animated-reveal-design.md`.
Worktree `~/.config/superpowers/worktrees/notes/appearance-animated-reveal`, ветка `feature/appearance-animated-reveal` от `master` (`0d324a0`).

## 1. Источники

- Скрин пользователя (2026-12-03, тёмная тема, дизайн Tessera): `.claude/local/appearance-animated-reveal-ref/user-01.jpg`.
- Макета нет (`design/mockups/screens/` отсутствует). Эталон вида — соседние плитки `SettingsRow` в той же группе.

## 2. Спека против макета, как делаем

Макета нет, расхождений нет.

Решения пользователя (2026-12-03, дословно):
- Сборка: «Release 0.11.2 (24)» — бамп `versionCode` 23→24 и `versionName` 0.11.1→0.11.2, `assembleRelease`, `adb install -r` на телефон.
- Ветка: «Отдельный worktree».
- «ветку влей в мастер».

## 3. Решения

- D1. Форма плитки слайдера — `classicTileShapes(null).shape`, клип перед `background(settingsTileColor)`, как в `ClassicStaticTile`.
- D2. Появление по тоглу в колонке группы — `AnimatedVisibility` (ColumnScope):
  `enter = expandVertically(smoothSpring()) + fadeIn(smoothSpring())`, `exit = shrinkVertically(smoothSpring()) + fadeOut(smoothSpring())`,
  спеки — `TesseraMotion.smoothSpring()`. Несколько строк внутри одного `AnimatedVisibility` — во внутренней
  `Column(verticalArrangement = Arrangement.spacedBy(ClassicTileGap))`.
- D3. Группа «Шрифт с засечками» (ленивый `item`) — `item` остаётся всегда, внутри — `AnimatedVisibility(!classicMaterial)`.
- D4. Шторка «Тема», «Динамические цвета»: смена `StyleSelector` ↔ `PaletteSelector` — `AnimatedContent` с проявлением
  и плавной высотой (`SizeTransform`), спеки — `TesseraMotion`.
- D5. Данных, Room, Firestore — не трогаем.

## 4. Реестр компонентов

| Элемент | Поиск | Решение | Роль |
| --- | --- | --- | --- |
| Плитка слайдера | `GrainIntensityRow` (`ui/settings/AppearanceScreen.kt`), `classicTileShapes`, `ClassicStaticTile` (`ui/settings/components/SettingsRow.kt`) | берём `classicTileShapes(null).shape`, правим приватный `GrainIntensityRow` | feature |
| Анимация появления | `AnimatedVisibility` + `expandVertically` в `NotesListScreen`, `TesseraBottomActionBar`; `TesseraMotion.smoothSpring` | стандартный `AnimatedVisibility`, новый компонент не нужен | feature |
| Смена блока в шторке | `ThemePickerSheet` | стандартный `AnimatedContent` | feature |

Новых компонентов нет. Общие `Tessera*`, тема и `SettingsGroup`/`SettingsRow` не меняются.

## 5. Срезы

### Chunk 1 — feature: скругления и анимации (`ui/settings/**`, тесты `app/src/test/java/app/tessera/ui/settings/**`)

- [x] Тест (Robolectric, по TDD): при остановленных часах клик по тоглу «Зернистость» → на промежуточном кадре слайдер
      в дереве и ниже полной высоты; после анимации — полная высота; выключение → слайдер уходит только после анимации.
      То же для «Градиент фона» → «Анимация фона». Итог: `AppearanceRevealTest` (4) + `ThemePickerSheetRevealTest` (1); мутация «мгновенное появление» роняет 4 из 4 тестов анимации.
- [x] D1 скругления.
- [x] D2 анимации в `AppearanceScreen`: motion-строка, слайдеры, блок `!classicMaterial`.
- [x] D3 группа засечек.
- [x] D4 шторка «Тема».
- [x] Комментариев в коде нет (существующий комментарий в `ThemePickerSheet` сохранён над своей веткой `when`).

Готово, когда: `gw.sh :app:compileDebugKotlin`; `gw.sh :app:testDebugUnitTest --tests 'app.tessera.ui.settings.*'` — числа;
`gw.sh :app:verifyRoborazziDebug --tests 'app.tessera.ui.settings.*'` — красные только Appearance-golden из-за скруглений (в отчёт).

### Chunk QA — оркестратор

- [x] Golden Appearance — `appearance_dark_compare.png`: отличия только в углах плиток слайдеров; записан `AppearanceScreenScreenshotTest`, verify 17/17.
- [x] `AppearanceAndLicensesAppTest` на `emulator-5580` (Pixel_9_Pro): 5/5 (первый прогон 4 красных — на эмуляторе в настройках оставался включён классический режим, хелпер `theme()` его не сбрасывает).
- [x] Запись экрана на эмуляторе (light), раскадровка: промежуточный кадр сворачивания слайдеров, раскрытие пружиной; dark — golden Roborazzi.

### Финал — оркестратор

- [x] Полный `testDebugUnitTest`: 2072/0. Полный `verifyRoborazziDebug`: 2072/10 — те же 10, что красные на базе `0d324a0` (`SettingsScreenshotTest` 6, `ClassicSettingsScreenshotTest` 4).
- [x] Финальное ревью новой сессией: блокеров и «заметно» нет.
- [ ] Коммит в ветке, `merge --ff-only` в `master`, бамп `chore(release): 0.11.2 (24)`, `assembleRelease`, `adb install -r` на телефон.

## 6. Строки

Новых строк нет.

## 7. Открытые вопросы и кандидаты на уборку

- Правило «ничего не появляется из ниоткуда» — в `.claude/rules/tessera.md` и гейт 2 в `.claude/commands/feature-team.md` (файлы не версионированы).
- Кандидат на уборку: кольцо выбора и размер свотчей `PaletteSwatch` / `StyleSelector` меняются без анимации.
- Кандидат на уборку: хелпер `theme()` в `AppearanceAppTest` не сбрасывает `classicMaterial` — instrumented-тесты Appearance зависят от состояния устройства.
- Старый долг: 10 красных golden `SettingsScreenshotTest` / `ClassicSettingsScreenshotTest` на master.
