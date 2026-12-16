# Подсказки людей в листе «Участники» — план

> Исполняет команда сессий (`/feature-team`): оркестратор, спайк `qa` → роли `data` → `ui` → `feature` → `qa`,
> `review` после каждого среза. Чекбоксы ставит оркестратор при приёмке, с числами.

**Цель:** при вводе email в листе «Участники» над полем всплывает карточка людей, с кем у меня уже есть общая
заметка: фото, имя и фамилия, email. Тап подставляет email.

**Архитектура:** кандидаты считаются из локальной таблицы `shared_members` (без новой схемы) → интерфейс
`ShareContactsRepository` в домене, реализация в `data/repository` поверх Room и текущего пользователя → чистая
функция поиска в домене → `NoteEditorViewModel` кладёт кандидатов (без участников заметки) в состояние →
`MembersSheet` получает их необязательным параметром и показывает всплывающую карточку над строкой ввода.

**Стек:** Kotlin, Compose M3 1.5.0-alpha18 (expressive `DropdownMenuPopup`), Hilt, Room v11, Coil.

---

## 1. Источники

- Спека: `docs/superpowers/specs/2026-12-16-share-suggestions-design.md` — R1–R30, П-1…П-17 (принята оркестратором
  2026-12-16 12:15).
- Макета нет: `design/mockups/screens/` удалены коммитом f9d9a8e. Фича «без макета», визуал — по спеке и соседям
  в том же листе: строка участника `MemberRow` + `Avatar` (`core/ui/tessera/MembersSheet.kt`), меню роли `TesseraMenu`
  (`core/ui/tessera/TesseraMenu.kt`). Кадров `mockup-shot.sh` нет; кадры сверки — golden Roborazzi Chunk 2 и скрины `qa`.
- Разведка кода: `.claude/local/share-suggestions/recon.md` (основной чекаут, вне git).

## 2. Спека против макета, как делаем

Макета нет — расхождений нет. Слова пользователя: 2026-12-16 11:05 — запрос (спека §1). Уточнений не было.

## 3. Решения

**D1. Схема Room не меняется.** Версия 11, миграции нет. Кандидаты — из `shared_members` (uid, displayName, email,
photoUrl, joinedAt по noteId). Корзина строк не трогает, `hardDelete` уходит каскадом — R2 и П-12 получаются даром.

**D2. Домен** — `domain/model/ShareContact.kt`, без Android:
- `data class ShareContact(uid: UserId, displayName: String, email: String, photoUrl: String?, sharedAt: Long)`;
  `sharedAt` — время общей заметки по R9 (позднее из двух `joinedAt`, у человека — максимум по заметкам).
- Подпись строки (R13): `label` — `displayName`, если он не пуст и не равен email (без регистра), иначе email;
  `secondLine` — email или `null`, когда `label` уже email.
- Чистая функция поиска `shareSuggestions(candidates, input, exclude: Set<UserId> = emptySet()): List<ShareContact>`:
  R7 (пустой или пробельный ввод → пусто), R8 (начало email, частей email до «@» по `. _ - +`, имени, слов имени;
  `lowercase()` без локали — кириллица тоже), R9 (по `sharedAt` убыв., затем `label.lowercase()` по кодам символов),
  R10 (не больше 5), R11 (ввод без пробелов по краям равен email любого кандидата без регистра → пусто), R4 (`exclude`).
  Решил оркестратор 2026-12-16: функция в домене, потому что R7–R11 уровня «Функция» — правила продукта, а не вид.

**D3. Репозиторий** — новый интерфейс `domain/repository/ShareContactsRepository`:
`fun observeShareContacts(): Flow<List<ShareContact>>` — кандидаты без меня, по одной записи на человека, профиль из
самой свежей общей заметки (R5, П-11), только заметки, где текущий пользователь участник (R3), пусто без входа.
Реализация `data/repository/ShareContactsRepositoryImpl` — `authRepository.currentUser` → `flatMapLatest` → новый запрос
`SharedMemberDao` (самосоединение `shared_members` по noteId с моей строкой; проекция uid, профиль, `joinedAt` обоих).
Сборка «одна запись на человека» — в Kotlin. В сеть не ходит (R26). Биндинг — `core/di/RepositoryModule`.
Решил оркестратор 2026-12-16 (advisor): отдельный интерфейс, а не метод `NotesRepository` — у того 6 тестовых фейков
в зонах других ролей (`FakeEditorRepository`, `FakeNotesRepository` ×3, `FakeRepo`, `FakeShareNotesRepository`).

**D4. Где фильтр.** Текст поля живёт в `InviteSection` (`remember`), поэтому `MembersSheet` зовёт `shareSuggestions` на
каждую правку (`remember(input, candidates)`), `exclude` = uid участников листа + `currentUserId`. ВМ уже отдаёт
кандидатов без участников и без меня (R4 уровня ВМ) — исключение в листе страхует компонент.

**D5. Лист.** `MembersSheet` и `MembersSheetContent` получают необязательный параметр
`inviteCandidates: List<ShareContact> = emptyList()` — без него лист как сейчас (R28, правило 5). Строки подсказки —
приватный `SuggestionRow` рядом с `MemberRow`: тот же аватар и подписи своего вида (Tessera / `LocalClassicMaterial`),
без бейджа. Приватный `Avatar(member: ShareMember, size)` обобщается до `Avatar(uid, label, photoUrl, size)` — строки
участников рисуются как прежде (golden не меняются). Новых строк в `strings.xml` нет (П-15).

**D6. Карточка — по итогам спайка (Chunk 0).** Кандидат по умолчанию: тот же примитив, что у `TesseraMenu`,
но своим приватным composable в `MembersSheet.kt` (сам `TesseraMenu` не трогаем: у него текстовые пункты, якорь снизу,
popup с фокусом). `DropdownMenuPopup` + `MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Above)`
от строки ввода (поле + бейдж), `PopupProperties(focusable = false)` (клавиатура и фокус остаются у поля), контейнер
`DropdownMenuGroup(containerColor = surfaceContainerHigh)` — вид меню роли (R17). Ширина — ширина строки ввода.
Альтернатива — `ExposedDropdownMenuBox` + `menuAnchor(PrimaryEditable)`. Выбор, «Назад» (R24), тап мимо (R25),
окно 300 мс (П-17), курсор после подстановки (R21) — по фактам спайка, вписываются сюда до раздачи Chunk 2.
Не достигается что-то из R21–R25 — факты в `msg-product-2`, решает `product`.

**Итог спайка (решил оркестратор, 2026-12-16 13:50, факты — `report-qa-spike-1.md`, emulator-5580, API 36, Gboard).**
Берём механизм A. B (`ExposedDropdownMenu`, якорь — поле) ставит карточку под поле, за клавиатуру: окно popup лежит
под окном IME, R16 не выполняется.
- **Положение.** Якорь A — строка ввода (поле и бейдж). Края карточки совпадают с краями строки до пикселя. Низ
  карточки равен верху поля. Окно popup лежит над окном IME. Поле, бейдж и «Пригласить» не сдвигаются.
- **Карточка выше листа.** При одном участнике карточка выходит выше верха листа, над затемнением. Её строки там
  нажимаются. Спека это допускает: R23(б) требует, чтобы верхняя строка была выше верха листа.
- **Нехватка места (R16(2), R16(3)).** Высота карточки — не больше расстояния от низа строки состояния до верха поля.
  `ui` задаёт `heightIn(max = …)` от координат якоря в окне и отступа `statusBars`, а внутри ставит `verticalScroll`.
  Так провайдер Above всегда помещает карточку над полем и не перекидывает её вниз, за клавиатуру.
  Спайк это не мерил. Проверяет `qa` на Small_Phone и при шрифте ×1.3.
- **«Назад» (R24).** В контенте листа ставим `BackHandler(enabled = карточка видна)`. На устройстве так: первое
  «Назад» прячет клавиатуру, второе закрывает карточку, следующее закрывает лист. Тап по полю после этого карточку
  не открывает (R7).
- **Тап мимо (R25).** При `focusable = false` тап мимо карточки закрывает её и доходит до того, что под ним: меню
  роли, затемнение листа. Это нужно по П-16.
- **Тап по полю (R25 п.2).** ACTION_OUTSIDE окна popup приходит раньше нажатия в листе, на 19 мс. Поэтому
  `onDismissRequest` один не отличит тап по полю. Решение проверено спайком на устройстве:
  - `onDismissRequest` карточку сразу не закрывает, а откладывает закрытие на 80 мс;
  - наблюдатель нажатий стоит на самом поле, а не на строке ввода с бейджем (`pointerInput`,
    `PointerEventPass.Initial`, событие не потребляет). Нажатие по полю отменяет отложенное закрытие;
  - остальные нажатия закрытие не отменяют, и бейдж рядом с полем тоже: по R25(3) тап по бейджу закрывает карточку
    и открывает меню роли.

  Спайк не измерил три случая: бейдж у поля (сбой пробы), «Пригласить» и затемнение при открытой карточке. Их
  проверяет `qa` (R25 (3), (5), (6)).

  Вариант `dismissOnClickOutside = false` с наблюдателем в листе спайк не прогнал, его не берём.
- **Двойной тап (R23, П-17).** Строки уходящей карточки нажимаются до конца анимации. На нагруженном хосте это до
  4,7 с, а по часам теста выход длится около 210 мс. Нижней границы у встроенного исчезновения нет.
  Поэтому делаем два механизма:
  1. Флаг «выбор сделан». `onClick` строки игнорирует тап, если выбор уже сделан. Флаг сбрасывается при следующем
     появлении карточки.
  2. Щит на 300 мс. После тапа по строке на 300 мс показываем второй нефокусируемый `Popup` в границах карточки.
     Границы берём в момент тапа. Popup поглощает все нажатия, потом убирается (`delay(300)`). Его окно новее окна
     карточки и лежит над ним, поэтому щит работает и над затемнением.

  Спайк щит не прогонял. Проверяет `qa` по R23 (а), (б), (в): тап через 400 мс должен открыть меню Carol.
- **Это гипотезы, не факты спайка: щит 300 мс и `heightIn` («Above не перекинет вниз»).** `ui` делает каждую
  отдельным куском, чтобы её можно было заменить, не трогая остальное. В Chunk 4 первыми идут R16(2), R16(3) и
  R23. R23(в) гонять только на свободном хосте: на нагруженном окно уходящей карточки живёт 1–4,7 с и ловит тап,
  пришедший через 400 мс.

**D7. Курсор в конце после подстановки (R21).** `TesseraInputField` принимает `String`. Если спайк покажет, что
внешняя замена текста оставляет курсор на старой позиции, `ui` добавляет необязательный параметр с прежним дефолтом
(перегрузка на `TextFieldValue` или аналог) в `TesseraInputField`/`TesseraTextField` — правка общего компонента только
так (правило 5), остальные 15 вызовов не меняются.
**Спайк (S3): нужен.** Через `String`-API курсор после подстановки остаётся на старой позиции, у A и у B. Пример:
«bo», курсор (2,2), тап по Bob, курсор снова (2,2). Backspace после этого даёт `bb.lee@example.com`. Делаем так
(решил оркестратор, 2026-12-16):
- `TesseraInputField` получает перегрузку на `TextFieldValue` (value и onValueChange). Если её не провести без
  правки `String`-версии, нужен необязательный параметр с прежним дефолтом в `TesseraTextField`. Старые вызовы не
  меняются.
- `InviteSection` хранит `TextFieldValue` целиком, вместе с composition, чтобы не ломать набор Gboard. При
  подстановке пишет `TextFieldValue(email, TextRange(email.length))`.
- Тап по полю под карточкой ставит курсор в точку тапа (S5). Это уже работает.
- **Только смена текста.** `onValueChange` на `TextFieldValue` приходит и при сдвиге курсора, а спайк шёл через
  String-API. Поэтому смену текста проверяем так: `new.text != old.text`. Только при ней:
  - сбрасывается признак «карточку закрыли» (Назад, тап мимо). Иначе тап по полю после «Назад» вернёт карточку, и
    R7 и R24 упадут;
  - вызывается внешний колбэк ввода. `onInviteInputChanged` в ВМ сбрасывает `inviteState` в `Idle`, и сдвиг курсора
    гасил бы сообщение о результате приглашения.

  Compose-тест: сдвиг курсора без смены текста не возвращает карточку и не вызывает колбэк.

**D8. Движение.** Карточка — встроенный переход `DropdownMenuPopup` (проявление и рост, R19). Строки — свои
`AnimatedVisibility` (`expandVertically + fadeIn` / `shrinkVertically + fadeOut`) по стабильному ключу uid и
`animateContentSize` контейнера (R20), спеки `TesseraMotion`. Наблюдаемость промежуточного кадра под остановленными
часами — пункт спайка: если границы узла popup не меняются, R19 проверяется по пикселям (`captureToImage`).
**Спайк (S7).** Под `mainClock.autoAdvance = false` меняется `boundsInRoot` узла карточки, потому что масштаб
`graphicsLayer` идёт от низа. `size` узла не меняется. Альфа снимка всё время 255.
- Вход: на первом кадре около 80 % размера, установка к t≈240 мс.
- Выход: узел пропадает примерно через 210 мс.
- Тест R19 проверяет высоту `boundsInRoot`. На промежуточном кадре она больше 0 и меньше конечной, и так при входе
  и при выходе. По `size` и по альфе тест не проверяет.

## 4. Реестр компонентов

| Элемент | Поиск (codebase-memory) и что нашёл | Решение | Роль |
| --- | --- | --- | --- |
| Всплывающая карточка | `TesseraMenu`, `DropdownMenuPopup`, `.*Popup.*`, `.*Suggestion.*`: `TesseraMenu` (текстовые пункты, якорь Below, закрывается по клику), `TesseraPopup` (модальная карточка над размытым фоном — не то), `SearchSuggestions` (экран поиска, строки внутри экрана — не всплывает) | новый приватный composable в `MembersSheet.kt` на примитивах `TesseraMenu` (D6). `TesseraMenu` не меняется | ui |
| Строка подсказки | `MemberRow` (private, Tessera Row / classic `ListItem`) | новый приватный `SuggestionRow` рядом, те же отступы и типографика, без бейджа | ui |
| Аватар | `Avatar(member: ShareMember)` (private, MembersSheet), `MemberAvatarStack` (стопка в шапке — не то) | обобщить приватный `Avatar` до (uid, label, photoUrl, size), строки участников как прежде | ui |
| Поле email | `TesseraInputField` (core/ui/components, 16 вызовов) | берём; при нужде — необязательный параметр с прежним дефолтом (D7) | ui |
| Модель кандидата | `ShareMember` (с ролью и `joinedAt` одной заметки), `DirectoryUser` (data/remote) | новый `ShareContact` в домене (D2) | data |
| Источник кандидатов | `SharedMemberDao` (`observeForNote` — одна заметка) | новый запрос в том же DAO (D3) | data |

## 5. Срезы

### Chunk 0 — спайк механизма карточки (`qa`, worktree `share-suggestions-spike`)

Одноразовый worktree от master 71d762e, ветка `spike/share-suggestions`. Только `app/src/androidTest`: тест-активность
с настоящим `TesseraBottomSheet` (`ModalBottomSheet`), полем `TesseraInputField`, бейджем, кнопкой и кандидатской
карточкой на `DropdownMenuPopup` (D6), затем то же на `ExposedDropdownMenuBox`. Ответы фактами с устройства (скрин,
лог, a11y-дерево), по каждому механизму:
- S1. Показ карточки и тап по строке: фокус и экранная клавиатура остаются у поля, ввод продолжается в поле.
- S2. Положение: низ над верхом поля, ширина строки ввода; выходит ли выше верха листа (над затемнением) — нужно для
  R23(б); не заходит под клавиатуру и строку состояния; при нехватке места — `heightIn` и прокрутка.
- S3. Подстановка текста через `String`-API `TesseraInputField`: где курсор (конец или старая позиция) — D7.
- S4. «Назад»: при клавиатуре первое нажатие прячет её; `BackHandler` в контенте листа при видимой карточке
  перехватывает «Назад» раньше листа.
- S5. Тап мимо: проходит насквозь (бейдж открывает меню, кнопка нажимается, затемнение закрывает лист) и закрывает
  карточку; тап по полю карточку не закрывает — как это отличить.
- S6. П-17: способ гасить тапы 300 мс в области карточки после тапа по строке, в том числе над затемнением.
- S7. Под остановленными часами (Compose test rule, instrumented): у карточки на промежуточном кадре меняются
  границы узла или только пиксели — для R19.
- [x] Принято: отчёт `report-qa-0.md` с ответами S1–S7 по обоим механизмам; D6/D7 дописаны; worktree удалён.
  Принято 2026-12-16 13:50 (`report-qa-spike-1.md`). Механизм A: S1, S2, S4, S5 и S7 подтверждены на устройстве,
  S3 показал, что D7 нужен. B отпал на S2. Не прогнаны: B S4–S7, у A — щит 300 мс, Small_Phone, шрифт ×1.3 и режим
  `observer`. Это закрывают D6 выше и проверки `qa` в Chunk 4. Кадры: `share-suggestions-ref/spike/shots/`.

### Chunk 1 — данные и поиск (`data`)

Файлы: `domain/model/ShareContact.kt`, `domain/repository/ShareContactsRepository.kt`, `data/local/dao/SharedMemberDao.kt`,
`data/repository/ShareContactsRepositoryImpl.kt`, `core/di/RepositoryModule.kt`; тесты `app/src/test/.../data/repository/`
`ShareContactsRepositoryImplTest` (Room в памяти, как `SharedNotesGatewayImplTest`), `.../domain/model/ShareSuggestionsTest`;
фейк `app/src/test/.../data/repository/FakeShareContactsRepository.kt` (рядом с `FakeSharedNotesGateway`) — для Chunk 3.

| R | Уровень | Что |
| --- | --- | --- |
| R1, R2, R3, R6, R26 | Room-unit | отбор кандидатов от строк базы; R6 — через `SyncRepositoryImpl.mergeRemoteShared`; R26 — удалённые фейки бросают, вызовов 0 |
| R5 | Room-unit | одна строка, профиль из свежей заметки; «rob» находит, «smi» нет (через `shareSuggestions`) |
| R9 | Функция + Room-unit (3 случая спеки) | порядок |
| R4, R7, R8, R10, R11, R13, R28 | Функция | `shareSuggestions`, `label`/`secondLine` |

- [x] Готово, когда: таблица `R · тест` полная; `gw.sh :app:compileDebugKotlin` и тесты обоих классов зелёные; схема 11 не тронута.
  Принято 2026-12-16 12:41 (report-data-1): прогон оркестратора — compileDebugKotlin + UnitTest + AndroidTest компилируются,
  `ShareSuggestionsTest` 14 + `ShareContactsRepositoryImplTest` 13 + `SyncRepositoryImplTest` 50 = 77/0.
  Правки по review-1, приняты 2026-12-16 14:05 (`report-data-2`). `NoteDao.upsert`/`upsertAll` переведены на
  `@Upsert` (решил оркестратор): прежний REPLACE с CASCADE стирал `shared_members` при каждом сохранении общей
  заметки. Регрессионный тест на старом коде падал (31/1), после правки зелёный.
  - Прогон оркестратора `app.tessera.data.*` + `domain.*`: 608/0.
  - Полный unit у `data`: 3213/1. Упал только `LinkScanTest`, тест на время; отдельно он проходит (12/0).

### Chunk 2 — лист и карточка (`ui`, после Chunk 0 и Chunk 1)

Файлы: `core/ui/tessera/MembersSheet.kt` (D4–D8), при D7 — `core/ui/components/TesseraInputField.kt`/`TesseraTextField.kt`;
тесты `core/ui/tessera/MembersSheetScreenshotTest` (новые кадры) и новый Compose-класс `MembersSheetSuggestionsTest`.
Реализует и поведение уровня on-device: R16, R21, R23, R24, R25 (их проверяет `qa`).

| R | Уровень |
| --- | --- |
| R12, R13, R14 (и ×1.3), R17, R18 | Roborazzi (`captureScreenRoboImage`; Tessera и классический × light/dark; палитра не первая) |
| R27, R28 | Roborazzi: `members_*` и `classic/members_*` не меняются; Compose: роли |
| R7, R15, R19, R20, R22, R29 | Compose-тест (R19/R20 — `mainClock.autoAdvance = false`) |
| R16, R21, R23, R24, R25 | → qa (реализация здесь) |

- [ ] Готово, когда: таблица `R · тест` полная; verify `MembersSheetScreenshotTest` и `ClassicShowcaseScreenshotTest`
  зелёный по старым golden; новые кадры без golden — в отчёт (пишет оркестратор).
  Тронут `TesseraInputField` или `TesseraTextField` — оркестратор при приёмке гонит весь `verifyRoborazziDebug`.
  Если R19 под Robolectric не видит промежуточного кадра в `boundsInRoot` (S7 мерили на устройстве), роль пишет
  факты в отчёт и тест не ослабляет. Уровень R19 решает оркестратор: перенос в `qa`.

### Chunk 3 — связка редактора (`feature`, после приёмки сигнатуры `MembersSheet` из Chunk 2)

Файлы: `ui/editor/NoteEditorViewModel.kt` (инжект `ShareContactsRepository`, `combine` с участниками),
`ui/editor/NoteEditorState.kt` (`inviteCandidates: List<ShareContact>`), `ui/editor/NoteEditorScreen.kt` (передать в
`MembersSheet`); тесты `NoteEditorViewModelTest` (фейк из Chunk 1) и новый `NoteEditorShareContactsRoomTest`
(ВМ поверх `ShareContactsRepositoryImpl` на Room в памяти).

| R | Уровень |
| --- | --- |
| R4 | ВМ: после успешного «Пригласить» и после строки синка Bob уходит из `inviteCandidates` |
| R29 | ВМ на Room: новый кандидат, новое имя и фото доходят до состояния |
| R26 | существующий `invite failure surfaces Error state` зелёный |

- [ ] Готово, когда: таблица `R · тест` полная; тесты `app.tessera.ui.editor.*` зелёные.

### Chunk 4 — QA на устройстве (`qa`, шаг 7)

Фикстура спеки §4 (тест-активность с настоящим `MembersSheet`, счётчики колбэков, `injectInputEvent`) и сквозной тест
R30 (новый `@TestInstallIn` модуль входа в `androidTest`, засев Room). Устройство: Pixel_9_Pro · 5580, затем
Small_Phone · 5584 для R16(2), по очереди `emulator-queue.md`. `show_ime_with_hard_keyboard 1` (вернуть 0).

| R | Проверка |
| --- | --- |
| R7, R11, R12 (фото), R16 (1–4), R17 (тень), R19 (screenrecord), R21, R23, R24, R25, R26 (полёт), R30 | on-device по «как проверить» спеки |

Плюс шаг 7: light/dark × палитры, шрифт ×1.3, скрины карточки рядом с меню роли — `docs/superpowers/qa/share-suggestions-design-diff.md`.
- [ ] Готово, когда: таблица `R · тест или склейка` полная, устройство возвращено.

### Финал (шаг 8)

Полный unit-прогон, весь `verifyRoborazziDebug`, сам на устройстве — R30 и С1 руками, новая сессия `review` по всему
диффу, приёмка продакта, advisor, отчёт.

## 6. Строки

Новых нет (спека §6, П-15).

## 7. QA и финал

Chunk 4 и «Финал» выше.

## 8. Открытые вопросы и кандидаты на уборку

- Риски продакта (report-product-1): П-1 шире буквального «с кем делился»; П-2 — человек забывается без общих заметок;
  поле уходит под клавиатуру при многих участниках (прокрутка листа — вне объёма); приглашение без сети может висеть.
- Кандидаты на уборку: — (пополняется по ходу).
