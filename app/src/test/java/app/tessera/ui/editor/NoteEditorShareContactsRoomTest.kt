package app.tessera.ui.editor

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.SharedMemberEntity
import app.tessera.data.repository.ShareContactsRepositoryImpl
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.domain.repository.AuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteEditorShareContactsRoomTest {
    private lateinit var database: NotesDatabase
    private lateinit var vm: NoteEditorViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        database =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                NotesDatabase::class.java,
            ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    private suspend fun seed(noteId: String, vararg members: SharedMemberEntity) {
        database.noteDao().upsert(
            NoteEntity(
                id = noteId,
                title = noteId,
                content = "",
                isPinned = false,
                createdAt = 1L,
                updatedAt = 1L,
                deletedAt = null,
                syncedAt = 1L,
                ownerId = "me",
                shareState = NoteEntity.SHARE_STATE_SHARED,
                myRole = "OWNER",
            ),
        )
        database.sharedMemberDao().upsertAll(members.toList())
    }

    private fun row(
        noteId: String,
        uid: String,
        joinedAt: Long = 1L,
        name: String = uid.replaceFirstChar { it.uppercase() },
        photoUrl: String? = null,
    ) = SharedMemberEntity(noteId, uid, name, "$uid@example.com", photoUrl, "EDITOR", joinedAt)

    private fun openEditor() {
        val repo = FakeEditorRepository(notes = listOf(sampleNote("open", owner = "me")))
        vm = repo.createViewModel(
            noteId = "open",
            currentUser = "me",
            shareContactsRepository = ShareContactsRepositoryImpl(database.sharedMemberDao(), MeAuth),
        )
    }

    private suspend fun awaitCandidates(condition: (List<app.tessera.domain.model.ShareContact>) -> Boolean) =
        withContext(Dispatchers.Default) {
            withTimeout(10_000) { vm.state.first { condition(it.inviteCandidates) } }.inviteCandidates
        }

    @Test
    fun `R29 a person from a past share reaches the editor state`() = runTest {
        seed("A", row("A", "me"), row("A", "bob"))
        openEditor()

        val candidates = awaitCandidates { it.isNotEmpty() }

        assertEquals(listOf("bob"), candidates.map { it.uid.value })
    }

    @Test
    fun `R29 a shared note that arrives while the editor is open adds its person`() = runTest {
        seed("A", row("A", "me"), row("A", "bob"))
        openEditor()
        awaitCandidates { it.size == 1 }

        seed("B", row("B", "me"), row("B", "bea"))
        val candidates = awaitCandidates { it.size == 2 }

        assertEquals(setOf("bob", "bea"), candidates.map { it.uid.value }.toSet())
    }

    @Test
    fun `R29 a new name and photo of a person reach the open editor`() = runTest {
        seed("A", row("A", "me"), row("A", "bob", name = "Bob Lee", photoUrl = "https://x/old.png"))
        openEditor()
        awaitCandidates { it.singleOrNull()?.displayName == "Bob Lee" }

        database.sharedMemberDao().replaceForNote(
            "A",
            listOf(row("A", "me"), row("A", "bob", name = "Robert Lee", photoUrl = "https://x/new.png")),
        )
        val bob = awaitCandidates { it.singleOrNull()?.displayName == "Robert Lee" }.single()

        assertEquals("Robert Lee", bob.displayName)
        assertEquals("https://x/new.png", bob.photoUrl)
    }

    private object MeAuth : AuthRepository {
        override val currentUser: StateFlow<UserId?> = MutableStateFlow(UserId("me"))
        override val currentProfile: StateFlow<UserProfile?> = MutableStateFlow(null)
        override suspend fun signIn(): Result<UserId> = Result.success(UserId("me"))
        override suspend fun signOut() {}
    }
}
