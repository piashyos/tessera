package app.tessera.ui.settings

import app.cash.turbine.test
import app.tessera.core.preferences.SerifPlace
import app.tessera.core.preferences.ThemeMode
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.preferences.UserPreferences
import app.tessera.domain.model.InviteResult
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.domain.repository.AccountRepository
import app.tessera.domain.repository.AuthRepository
import app.tessera.domain.repository.NotesRepository
import app.tessera.domain.repository.SyncRepository
import app.tessera.domain.repository.SyncScheduler
import app.tessera.domain.usecase.HandleAccountSwitchUseCase
import app.tessera.domain.usecase.PermanentlyDeleteNoteUseCase
import app.tessera.domain.usecase.SignInUseCase
import app.tessera.domain.usecase.SignOutUseCase
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.test.fakes.FakeJournalDao
import kotlinx.coroutines.flow.flowOf
import app.tessera.sync.SyncIndicator
import app.tessera.sync.SyncStatusProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the signed-in account photo reaches the state and goes away on sign-out`() =
        runTest(dispatcher.scheduler) {
            val photo = "https://lh3.googleusercontent.com/a/photo"
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")), photoUrl = photo)
            val viewModel = createViewModel(auth, FakeAccountRepository(owner = null))

            viewModel.state.test {
                assertNull(awaitItem().photoUrl)
                viewModel.onSignIn()
                advanceUntilIdle()
                assertEquals(photo, expectMostRecentItem().photoUrl)

                auth.signOut()
                advanceUntilIdle()
                assertNull(expectMostRecentItem().photoUrl)
            }
        }

    @Test
    fun `sign-in with no prior owner adopts local notes without a dialog`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = null)
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()

                val current = expectMostRecentItem()
                assertTrue(current.isSignedIn)
                assertEquals("uid-new", current.userId)
                assertFalse(current.isBusy)
                assertNull(current.pendingSwitch)
                assertEquals(listOf(UserId("uid-new")), account.adopted)
            }
        }

    @Test
    fun `sign-in with a different owner opens the account-switch dialog`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = UserId("uid-old"))
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()

                val current = expectMostRecentItem()
                assertEquals(
                    PendingAccountSwitch(existingUid = UserId("uid-old"), newUid = UserId("uid-new")),
                    current.pendingSwitch,
                )
                assertTrue(account.adopted.isEmpty())
            }
        }

    @Test
    fun `confirm move reassigns all notes to the new account`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = UserId("uid-old"))
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()

                viewModel.onConfirmMove()
                advanceUntilIdle()

                assertEquals(listOf(UserId("uid-new")), account.moved)
                assertNull(expectMostRecentItem().pendingSwitch)
            }
        }

    @Test
    fun `delete local removes the old owner's notes and adopts for the new account`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = UserId("uid-old"))
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()

                viewModel.onDeleteLocal()
                advanceUntilIdle()

                assertEquals(listOf(UserId("uid-old")), account.deletedOwners)
                assertEquals(listOf(UserId("uid-new")), account.adopted)
                assertNull(expectMostRecentItem().pendingSwitch)
            }
        }

    private fun journalEntry(id: String, ownerId: String?) = JournalEntryEntity(
        id = id,
        ownerId = ownerId,
        epochDay = 20_000L,
        minuteOfDay = 575,
        text = "entry $id",
        placedAt = 1L,
        updatedAt = 1L,
    )

    @Test
    fun `sign-in with no prior owner adopts unowned journal entries and queues them for the new account`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = null)
            account.journal.upsert(journalEntry("j1", ownerId = null))
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals("uid-new", account.journal.getById("j1")?.ownerId)
            assertEquals(listOf("j1"), account.journal.getPendingSync("uid-new").map { it.id })
        }

    @Test
    fun `different-owner dialog keeps the old account's journal out of the new account until move is chosen`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = UserId("uid-old"))
            account.journal.upsert(journalEntry("j1", ownerId = "uid-old"))
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()
                assertTrue(expectMostRecentItem().pendingSwitch != null)
                assertTrue(account.journal.getPendingSync("uid-new").isEmpty())
                assertEquals("uid-old", account.journal.getById("j1")?.ownerId)

                viewModel.onConfirmMove()
                advanceUntilIdle()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals("uid-new", account.journal.getById("j1")?.ownerId)
            assertEquals(listOf("j1"), account.journal.getPendingSync("uid-new").map { it.id })
        }

    @Test
    fun `delete local removes the old owner's journal entries too`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = UserId("uid-old"))
            account.journal.upsert(journalEntry("j1", ownerId = "uid-old"))
            account.journal.upsert(journalEntry("j2", ownerId = null))
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()

                viewModel.onDeleteLocal()
                advanceUntilIdle()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(null, account.journal.getById("j1"))
            assertEquals("uid-new", account.journal.getById("j2")?.ownerId)
            assertTrue(account.journal.getPendingSync("uid-old").isEmpty())
        }

    @Test
    fun `sign-out clears the signed-in user`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = null)
            val viewModel = createViewModel(auth, account)

            viewModel.state.test {
                awaitItem()
                viewModel.onSignIn()
                advanceUntilIdle()
                assertTrue(expectMostRecentItem().isSignedIn)

                viewModel.onSignOut()
                advanceUntilIdle()

                val current = expectMostRecentItem()
                assertFalse(current.isSignedIn)
                assertNull(current.userId)
            }
        }

    @Test
    fun `sync status from the provider is reflected in state`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = null)
            val syncStatus = MutableStateFlow<SyncIndicator>(SyncIndicator.Syncing)
            val viewModel = createViewModel(
                auth,
                account,
                syncStatusProvider = FakeSyncStatusProvider(syncStatus),
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                assertEquals(SyncIndicator.Syncing, expectMostRecentItem().syncStatus)

                syncStatus.value = SyncIndicator.Ok(42L)
                advanceUntilIdle()
                assertEquals(SyncIndicator.Ok(42L), expectMostRecentItem().syncStatus)
            }
        }

    @Test
    fun `a failed journal sync reaches the state as the Error indicator (R69)`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = null)
            val syncStatus = MutableStateFlow<SyncIndicator>(SyncIndicator.Syncing)
            val viewModel = createViewModel(
                auth,
                account,
                syncStatusProvider = FakeSyncStatusProvider(syncStatus),
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                syncStatus.value = SyncIndicator.Error()
                advanceUntilIdle()
                assertEquals(SyncIndicator.Error(), expectMostRecentItem().syncStatus)
            }
        }

    @Test
    fun `retry sync requests a sync from the scheduler`() =
        runTest(dispatcher.scheduler) {
            val auth = FakeAuthRepository(signInResult = Result.success(UserId("uid-new")))
            val account = FakeAccountRepository(owner = null)
            val scheduler = FakeSyncScheduler()
            val viewModel = createViewModel(auth, account, syncScheduler = scheduler)

            viewModel.onRetrySync()

            assertEquals(1, scheduler.requestCount)
        }

    @Test
    fun `gradient and grain size defaults are reflected in state`() =
        runTest(dispatcher.scheduler) {
            val viewModel = createViewModel(
                FakeAuthRepository(signInResult = Result.success(UserId("uid-new"))),
                FakeAccountRepository(owner = null),
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                val current = viewModel.state.value
                assertTrue(current.gradientEnabled)
                assertTrue(current.backgroundMotionEnabled)
                assertEquals(1, current.grainSize)
            }
        }

    @Test
    fun `gradient, motion and grain size setters reach preferences and state`() =
        runTest(dispatcher.scheduler) {
            val viewModel = createViewModel(
                FakeAuthRepository(signInResult = Result.success(UserId("uid-new"))),
                FakeAccountRepository(owner = null),
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()

                viewModel.setBackgroundMotionEnabled(false)
                advanceUntilIdle()
                val motionOff = expectMostRecentItem()
                assertTrue(motionOff.gradientEnabled)
                assertFalse(motionOff.backgroundMotionEnabled)

                viewModel.setGradientEnabled(false)
                viewModel.setGrainSize(3)
                advanceUntilIdle()
                val current = expectMostRecentItem()
                assertFalse(current.gradientEnabled)
                assertFalse(current.backgroundMotionEnabled)
                assertEquals(3, current.grainSize)
            }
        }

    @Test
    fun `classic material setter reaches preferences and state`() =
        runTest(dispatcher.scheduler) {
            val prefs = FakeUserPreferences()
            val viewModel = createViewModel(
                FakeAuthRepository(signInResult = Result.success(UserId("uid-new"))),
                FakeAccountRepository(owner = null),
                userPreferences = prefs,
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                assertFalse(viewModel.state.value.classicMaterial)

                viewModel.setClassicMaterial(true)
                advanceUntilIdle()
                assertTrue(expectMostRecentItem().classicMaterial)
                assertTrue(prefs.cachedClassicMaterial)
            }
        }

    @Test
    fun `serif setter reaches preferences and state without touching the background prefs`() =
        runTest(dispatcher.scheduler) {
            val prefs = FakeUserPreferences()
            val viewModel = createViewModel(
                FakeAuthRepository(signInResult = Result.success(UserId("uid-new"))),
                FakeAccountRepository(owner = null),
                userPreferences = prefs,
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                assertEquals(emptySet<SerifPlace>(), viewModel.state.value.serifOff)

                viewModel.setSerif(SerifPlace.HEADERS, false)
                advanceUntilIdle()
                val off = expectMostRecentItem()
                assertEquals(setOf(SerifPlace.HEADERS), off.serifOff)
                assertTrue(off.gradientEnabled)
                assertTrue(off.backgroundMotionEnabled)
                assertFalse(off.classicMaterial)
                assertEquals(setOf(SerifPlace.HEADERS), prefs.cachedSerifOff)

                viewModel.setSerif(SerifPlace.HEADERS, true)
                advanceUntilIdle()
                assertEquals(emptySet<SerifPlace>(), expectMostRecentItem().serifOff)
            }
        }

    @Test
    fun `the cover gradient follows its preference and the setter writes it`() =
        runTest(dispatcher.scheduler) {
            val prefs = FakeUserPreferences()
            val viewModel = createViewModel(
                FakeAuthRepository(signInResult = Result.success(UserId("uid-new"))),
                FakeAccountRepository(owner = null),
                userPreferences = prefs,
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                assertTrue(viewModel.state.value.coverGradient)

                viewModel.setCoverGradient(false)
                advanceUntilIdle()
                val off = expectMostRecentItem()
                assertFalse(off.coverGradient)
                assertFalse(prefs.cachedCoverGradient)
                assertTrue(off.gradientEnabled)
                assertFalse(off.classicMaterial)
            }
        }

    @Test
    fun `the cover attribution is shown until the hidden setting is switched on and the setter writes it`() =
        runTest(dispatcher.scheduler) {
            val prefs = FakeUserPreferences()
            val viewModel = createViewModel(
                FakeAuthRepository(signInResult = Result.success(UserId("uid-new"))),
                FakeAccountRepository(owner = null),
                userPreferences = prefs,
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                assertFalse(viewModel.state.value.coverAttributionHidden)

                viewModel.setCoverAttributionHidden(true)
                advanceUntilIdle()
                val on = expectMostRecentItem()
                assertTrue(on.coverAttributionHidden)
                assertTrue(prefs.cachedCoverAttributionHidden)
                assertTrue(on.coverGradient)

                viewModel.setCoverAttributionHidden(false)
                advanceUntilIdle()
                assertFalse(expectMostRecentItem().coverAttributionHidden)
            }
        }

    @Test
    fun `toggling classic material leaves the other appearance prefs untouched`() =
        runTest(dispatcher.scheduler) {
            val viewModel = createViewModel(
                FakeAuthRepository(signInResult = Result.success(UserId("uid-new"))),
                FakeAccountRepository(owner = null),
            )

            viewModel.state.test {
                awaitItem()
                advanceUntilIdle()
                viewModel.setDynamicColor(false)
                viewModel.setThemePalette(ThemePalette.SAGE)
                viewModel.setAmoled(true)
                viewModel.setGradientEnabled(false)
                viewModel.setGrainEnabled(false)
                advanceUntilIdle()

                viewModel.setClassicMaterial(true)
                advanceUntilIdle()
                viewModel.setClassicMaterial(false)
                advanceUntilIdle()

                val current = viewModel.state.value
                assertFalse(current.classicMaterial)
                assertFalse(current.dynamicColor)
                assertEquals(ThemePalette.SAGE, current.themePalette)
                assertTrue(current.amoled)
                assertFalse(current.gradientEnabled)
                assertFalse(current.grainEnabled)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun createViewModel(
        auth: AuthRepository,
        account: AccountRepository,
        userPreferences: UserPreferences = FakeUserPreferences(),
        syncScheduler: SyncScheduler = FakeSyncScheduler(),
        syncStatusProvider: SyncStatusProvider = FakeSyncStatusProvider(),
        notesRepository: NotesRepository = FakeNotesRepository(),
    ): SettingsViewModel =
        SettingsViewModel(
            authRepository = auth,
            accountRepository = account,
            signInUseCase = SignInUseCase(auth),
            signOutUseCase = SignOutUseCase(auth),
            handleAccountSwitchUseCase = HandleAccountSwitchUseCase(account),
            userPreferences = userPreferences,
            syncScheduler = syncScheduler,
            notesRepository = notesRepository,
            permanentlyDeleteNoteUseCase = PermanentlyDeleteNoteUseCase(
                notesRepository = notesRepository,
                syncRepository = FakeSyncRepository(),
                authRepository = auth,
            ),
            syncStatusProvider = syncStatusProvider,
        )
}

private class FakeSyncScheduler : SyncScheduler {
    var requestCount = 0
        private set

    override fun requestSync() {
        requestCount++
    }
}

private class FakeSyncStatusProvider(
    override val syncStatus: Flow<SyncIndicator> = MutableStateFlow(SyncIndicator.Ok()),
) : SyncStatusProvider

private class FakeUserPreferences : UserPreferences {
    private val theme = MutableStateFlow(ThemeMode.AUTO)
    private val dynamic = MutableStateFlow(true)
    private val palette = MutableStateFlow(ThemePalette.Default)
    private val lang = MutableStateFlow("")
    private val viewMode = MutableStateFlow(app.tessera.ui.notes.NotesViewMode.List)
    private val recent = MutableStateFlow<List<String>>(emptyList())
    private val journalViewModeFlow = MutableStateFlow(app.tessera.core.preferences.JournalViewMode.Feed)
    override val journalViewMode: Flow<app.tessera.core.preferences.JournalViewMode> get() = journalViewModeFlow
    override val cachedJournalViewMode: app.tessera.core.preferences.JournalViewMode? get() = journalViewModeFlow.value
    override suspend fun setJournalViewMode(mode: app.tessera.core.preferences.JournalViewMode) {
        journalViewModeFlow.value = mode
    }
    override val themeMode: Flow<ThemeMode> get() = theme
    override val cachedThemeMode: ThemeMode get() = theme.value
    override val dynamicColor: Flow<Boolean> get() = dynamic
    override val cachedDynamicColor: Boolean get() = dynamic.value
    override val themePalette: Flow<ThemePalette> get() = palette
    override val cachedThemePalette: ThemePalette get() = palette.value
    private val style = MutableStateFlow(app.tessera.core.preferences.ThemeStyle.Default)
    private val amoledFlow = MutableStateFlow(false)
    private val classicMaterialFlow = MutableStateFlow(false)
    override val themeStyle: Flow<app.tessera.core.preferences.ThemeStyle> get() = style
    override val cachedThemeStyle: app.tessera.core.preferences.ThemeStyle get() = style.value
    override val amoled: Flow<Boolean> get() = amoledFlow
    override val cachedAmoled: Boolean get() = amoledFlow.value
    override val classicMaterial: Flow<Boolean> get() = classicMaterialFlow
    override val cachedClassicMaterial: Boolean get() = classicMaterialFlow.value
    private val grainEnabledFlow = MutableStateFlow(true)
    private val grainIntensityFlow = MutableStateFlow(0.5f)
    private val grainSizeFlow = MutableStateFlow(1)
    private val gradientEnabledFlow = MutableStateFlow(true)
    private val backgroundMotionEnabledFlow = MutableStateFlow(true)
    override val grainEnabled: Flow<Boolean> get() = grainEnabledFlow
    override val cachedGrainEnabled: Boolean get() = grainEnabledFlow.value
    override val grainIntensity: Flow<Float> get() = grainIntensityFlow
    override val cachedGrainIntensity: Float get() = grainIntensityFlow.value
    override val grainSize: Flow<Int> get() = grainSizeFlow
    override val cachedGrainSize: Int get() = grainSizeFlow.value
    override val gradientEnabled: Flow<Boolean> get() = gradientEnabledFlow
    override val cachedGradientEnabled: Boolean get() = gradientEnabledFlow.value
    override val backgroundMotionEnabled: Flow<Boolean> get() = backgroundMotionEnabledFlow
    override val cachedBackgroundMotionEnabled: Boolean get() = backgroundMotionEnabledFlow.value
    private val serifOffFlow = MutableStateFlow(emptySet<SerifPlace>())
    private val coverGradientFlow = MutableStateFlow(true)
    private val coverAttributionHiddenFlow = MutableStateFlow(false)
    override val coverAttributionHidden: Flow<Boolean> get() = coverAttributionHiddenFlow
    override val cachedCoverAttributionHidden: Boolean get() = coverAttributionHiddenFlow.value
    override suspend fun setCoverAttributionHidden(hidden: Boolean) {
        coverAttributionHiddenFlow.value = hidden
    }
    override val coverGradient: Flow<Boolean> get() = coverGradientFlow
    override val cachedCoverGradient: Boolean get() = coverGradientFlow.value
    override suspend fun setCoverGradient(enabled: Boolean) {
        coverGradientFlow.value = enabled
    }
    override val serifOff: Flow<Set<SerifPlace>> get() = serifOffFlow
    override val cachedSerifOff: Set<SerifPlace> get() = serifOffFlow.value
    override suspend fun setSerif(place: SerifPlace, enabled: Boolean) {
        serifOffFlow.value = if (enabled) serifOffFlow.value - place else serifOffFlow.value + place
    }
    override val languageTag: Flow<String> get() = lang
    override val notesViewMode: Flow<app.tessera.ui.notes.NotesViewMode> get() = viewMode
    override val recentSearches: Flow<List<String>> get() = recent
    override suspend fun setThemeMode(mode: ThemeMode) {
        theme.value = mode
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        dynamic.value = enabled
    }

    override suspend fun setThemePalette(palette: ThemePalette) {
        this.palette.value = palette
    }

    override suspend fun setThemeStyle(style: app.tessera.core.preferences.ThemeStyle) {
        this.style.value = style
    }

    override suspend fun setAmoled(enabled: Boolean) {
        amoledFlow.value = enabled
    }

    override suspend fun setClassicMaterial(enabled: Boolean) {
        classicMaterialFlow.value = enabled
    }

    override suspend fun setGrainEnabled(enabled: Boolean) {
        grainEnabledFlow.value = enabled
    }

    override suspend fun setGrainIntensity(intensity: Float) {
        grainIntensityFlow.value = intensity.coerceIn(0f, 1f)
    }

    override suspend fun setGrainSize(size: Int) {
        grainSizeFlow.value = size.coerceIn(1, 4)
    }

    override suspend fun setGradientEnabled(enabled: Boolean) {
        gradientEnabledFlow.value = enabled
    }

    override suspend fun setBackgroundMotionEnabled(enabled: Boolean) {
        backgroundMotionEnabledFlow.value = enabled
    }

    override suspend fun setLanguageTag(tag: String) {
        lang.value = tag
    }

    override suspend fun setNotesViewMode(mode: app.tessera.ui.notes.NotesViewMode) {
        viewMode.value = mode
    }

    override suspend fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            recent.value = (listOf(trimmed) + recent.value.filterNot { it.equals(trimmed, ignoreCase = true) }).take(8)
        }
    }

    override suspend fun removeRecentSearch(query: String) {
        recent.value = recent.value.filterNot { it.equals(query, ignoreCase = true) }
    }

    override suspend fun clearRecentSearches() {
        recent.value = emptyList()
    }
}

private class FakeAuthRepository(
    private val signInResult: Result<UserId>,
    private val photoUrl: String? = null,
) : AuthRepository {
    private val mutableUser = MutableStateFlow<UserId?>(null)
    private val mutableProfile = MutableStateFlow<UserProfile?>(null)

    override val currentUser: StateFlow<UserId?> = mutableUser.asStateFlow()

    override val currentProfile: StateFlow<UserProfile?> = mutableProfile.asStateFlow()

    override suspend fun signIn(): Result<UserId> {
        signInResult.onSuccess {
            mutableUser.value = it
            mutableProfile.value = UserProfile(id = it, displayName = null, email = null, photoUrl = photoUrl)
        }
        return signInResult
    }

    override suspend fun signOut() {
        mutableUser.value = null
        mutableProfile.value = null
    }
}

private class FakeNotesRepository : NotesRepository {
    override fun observeNotes(): Flow<List<Note>> = flowOf(emptyList())
    override fun observeNote(id: NoteId): Flow<Note?> = flowOf(null)
    override fun searchNotes(query: String): Flow<List<Note>> = flowOf(emptyList())
    override fun observeArchivedNotes(): Flow<List<Note>> = flowOf(emptyList())
    override fun observeDeletedNotes(): Flow<List<Note>> = flowOf(emptyList())
    override suspend fun getNote(id: NoteId): Note? = null
    override suspend fun createNote(ownerId: UserId?): Note = error("unused")
    override suspend fun updateNote(note: Note): Note = note
    override suspend fun deleteNote(id: NoteId) = Unit
    override suspend fun permanentlyDeleteNote(id: NoteId) = Unit
    override suspend fun restoreNote(id: NoteId) = Unit
    override suspend fun togglePin(id: NoteId) = Unit
    override suspend fun setArchived(id: NoteId, archived: Boolean) = Unit
    override suspend fun shareNote(id: NoteId): Result<Unit> = Result.success(Unit)
    override suspend fun inviteByEmail(id: NoteId, email: String, role: ShareRole): Result<InviteResult> =
        Result.success(InviteResult.Added)
    override suspend fun changeRole(id: NoteId, uid: UserId, role: ShareRole): Result<Unit> =
        Result.success(Unit)
    override suspend fun removeMember(id: NoteId, uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun leaveSharedNote(id: NoteId): Result<Unit> = Result.success(Unit)
    override suspend fun unshareNote(id: NoteId): Result<Unit> = Result.success(Unit)
    override fun observeMembers(id: NoteId): Flow<List<ShareMember>> = flowOf(emptyList())
}

private class FakeSyncRepository : SyncRepository {
    override suspend fun syncNow(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun pushLocalChanges(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun purgeTombstones(uid: UserId): Result<Unit> = Result.success(Unit)
    override suspend fun purgeLocalTombstones(): Result<Unit> = Result.success(Unit)
    override suspend fun permanentlyDelete(uid: UserId, ids: List<NoteId>): Result<Unit> =
        Result.success(Unit)
    override fun observeRemote(uid: UserId): Flow<Unit> = flowOf(Unit)
}

private class FakeAccountRepository(
    private val owner: UserId?,
    val journal: FakeJournalDao = FakeJournalDao(),
) : AccountRepository {
    val adopted = mutableListOf<UserId>()
    val moved = mutableListOf<UserId>()
    val deletedOwners = mutableListOf<UserId>()

    override suspend fun currentOwnerId(): UserId? = owner

    override suspend fun adoptLocalNotes(uid: UserId) {
        adopted += uid
        journal.adoptLocalEntries(uid.value)
    }

    override suspend fun moveAllNotesTo(uid: UserId) {
        moved += uid
        journal.reassignAllEntries(uid.value)
    }

    override suspend fun deleteNotesOwnedBy(uid: UserId) {
        deletedOwners += uid
        journal.deleteByOwner(uid.value)
    }

    override suspend fun hasForeignData(uid: UserId): Boolean = false

    override suspend fun clearLocalData() = Unit
}
