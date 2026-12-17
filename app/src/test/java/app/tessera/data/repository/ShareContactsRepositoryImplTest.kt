package app.tessera.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.RoomTransactor
import app.tessera.data.local.dao.SharedMemberDao
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.SharedMemberEntity
import app.tessera.data.mapper.NoteImageMapper
import app.tessera.data.mapper.NoteMapper
import app.tessera.data.mapper.SharedNoteMapper
import app.tessera.data.remote.RemoteShareMember
import app.tessera.data.remote.RemoteSharedNote
import app.tessera.data.repository.sharede2e.EmptyRemoteFolders
import app.tessera.data.repository.sharede2e.EmptyRemoteTags
import app.tessera.data.repository.sharede2e.InMemorySharedBackend
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.domain.repository.AuthRepository
import app.tessera.core.util.Clock
import app.tessera.domain.model.shareSuggestions
import app.tessera.test.fakes.FakeRemoteJournalDataSource
import app.cash.turbine.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShareContactsRepositoryImplTest {
    private lateinit var database: NotesDatabase
    private lateinit var auth: MutableAuth
    private lateinit var repository: ShareContactsRepositoryImpl

    @Before
    fun setUp() {
        database =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                NotesDatabase::class.java,
            ).allowMainThreadQueries().build()
        auth = MutableAuth(UserId("me"))
        repository = ShareContactsRepositoryImpl(database.sharedMemberDao(), auth)
    }

    @After
    fun tearDown() = database.close()

    private suspend fun contacts(): List<ShareContact> = repository.observeShareContacts().first()

    private suspend fun uids(): Set<String> = contacts().map { it.uid.value }.toSet()

    private suspend fun note(
        id: String,
        deletedAt: Long? = null,
        ownerId: String = "me",
        myRole: String = "OWNER",
    ) {
        database.noteDao().upsert(
            NoteEntity(
                id = id,
                title = id,
                content = "",
                isPinned = false,
                createdAt = 1L,
                updatedAt = 1L,
                deletedAt = deletedAt,
                syncedAt = 1L,
                ownerId = ownerId,
                shareState = NoteEntity.SHARE_STATE_SHARED,
                myRole = myRole,
            ),
        )
    }

    private fun member(
        noteId: String,
        uid: String,
        joinedAt: Long,
        name: String = uid.replaceFirstChar { it.uppercase() },
        email: String = "$uid@example.com",
        photoUrl: String? = null,
        role: String = "EDITOR",
    ) = SharedMemberEntity(noteId, uid, name, email, photoUrl, role, joinedAt)

    private suspend fun seed(
        noteId: String,
        vararg members: SharedMemberEntity,
        deletedAt: Long? = null,
        ownerId: String = "me",
        myRole: String = "OWNER",
    ) {
        note(noteId, deletedAt, ownerId, myRole)
        database.sharedMemberDao().upsertAll(members.toList())
    }

    @Test
    fun `R1 candidates come from own, foreign and trashed notes`() =
        runTest {
            seed("A", member("A", "me", 1, role = "OWNER"), member("A", "bob", 2))
            seed(
                "B",
                member("B", "ivan", 1, role = "OWNER"),
                member("B", "me", 2, role = "VIEWER"),
                member("B", "ann", 3),
                ownerId = "ivan",
                myRole = "VIEWER",
            )
            seed(
                "C",
                member("C", "me", 1, role = "OWNER"),
                member("C", "eve", 2, role = "VIEWER"),
                deletedAt = 99L,
            )

            assertEquals(setOf("bob", "ivan", "ann", "eve"), uids())
        }

    @Test
    fun `R1 the current user is not a candidate`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))

            assertTrue("me" !in uids())
        }

    @Test
    fun `R2 candidate stays while a shared note remains and goes with the last one`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))
            seed("D", member("D", "me", 1), member("D", "bob", 2))

            database.sharedMemberDao().replaceForNote("A", listOf(member("A", "me", 1)))
            assertEquals(setOf("bob"), uids())

            database.sharedMemberDao().replaceForNote("D", listOf(member("D", "me", 1)))
            assertTrue(uids().isEmpty())
        }

    @Test
    fun `R2 hard delete cascades the candidate away`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))
            seed("D", member("D", "me", 1), member("D", "bob", 2))
            database.sharedMemberDao().replaceForNote("A", listOf(member("A", "me", 1)))

            database.noteDao().hardDelete("D")

            assertTrue(uids().isEmpty())
        }

    @Test
    fun `R3 a note without me yields no candidates`() =
        runTest {
            seed("X", member("X", "zed", 1), member("X", "yan", 2))
            seed("Y", member("Y", "me", 1), member("Y", "bob", 2))

            assertEquals(setOf("bob"), uids())
        }

    @Test
    fun `R3 nobody signed in yields no candidates and sign in brings them`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))

            auth.user.value = null
            assertTrue(contacts().isEmpty())

            auth.user.value = UserId("me")
            assertEquals(setOf("bob"), uids())
        }

    @Test
    fun `R3 another signed in user sees only their own co-participants`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))
            seed("X", member("X", "zed", 1), member("X", "yan", 2))

            auth.user.value = UserId("zed")

            assertEquals(setOf("yan"), uids())
        }

    @Test
    fun `R5 one person is one contact with the profile of the latest shared note`() =
        runTest {
            seed(
                "A",
                member("A", "me", 1),
                member("A", "bob", 10, name = "Bobby Smith", email = "bob.lee@example.com", photoUrl = "old"),
            )
            seed(
                "D",
                member("D", "me", 20),
                member("D", "bob", 5, name = "Robert Lee", email = "bob.lee@example.com", photoUrl = "new"),
            )

            val bob = contacts().single()

            assertEquals("Robert Lee", bob.displayName)
            assertEquals("new", bob.photoUrl)
            assertEquals(20L, bob.sharedAt)
            assertEquals(listOf("bob"), shareSuggestions(listOf(bob), "rob").map { it.uid.value })
            assertTrue(shareSuggestions(listOf(bob), "smi").isEmpty())
        }

    @Test
    fun `R5 freshness from their join wins over insertion order`() =
        runTest {
            seed("A", member("A", "me", 5), member("A", "bob", 20, name = "Robert Lee", photoUrl = "new"))
            seed("D", member("D", "me", 15), member("D", "bob", 1, name = "Bobby Smith", photoUrl = "old"))

            val bob = contacts().single()

            assertEquals("Robert Lee", bob.displayName)
            assertEquals("new", bob.photoUrl)
            assertEquals(20L, bob.sharedAt)
        }

    @Test
    fun `R1 R2 saving a shared note keeps its members and candidates`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))

            database.noteDao().upsert(database.noteDao().getById("A")!!.copy(title = "Renamed"))

            assertEquals(2, database.sharedMemberDao().getForNote("A").size)
            assertEquals(setOf("bob"), uids())
        }

    @Test
    fun `R3 one subscription follows user switch sign out and database changes without leaks`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))
            seed("X", member("X", "zed", 1), member("X", "yan", 2))

            repository.observeShareContacts().test {
                assertEquals(setOf("bob"), awaitItem().ids())
                auth.user.value = UserId("zed")
                assertEquals(setOf("yan"), awaitItem().ids())
                auth.user.value = null
                assertEquals(emptySet<String>(), awaitItem().ids())
                auth.user.value = UserId("me")
                assertEquals(setOf("bob"), awaitItem().ids())
                database.noteDao().hardDelete("A")
                assertEquals(emptySet<String>(), awaitItem().ids())

                database.sharedMemberDao().upsertAll(listOf(member("X", "kim", 3)))
                seed("Y", member("Y", "me", 1), member("Y", "carol", 2))
                do {
                    val ids = awaitItem().ids()
                    assertTrue(ids.intersect(setOf("zed", "yan", "kim")).isEmpty())
                } while ("carol" !in ids)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun List<ShareContact>.ids(): Set<String> = map { it.uid.value }.toSet()

    @Test
    fun `R6 an empty database has no candidates until shared notes are merged`() =
        runTest {
            val sync = syncRepository()
            assertTrue(contacts().isEmpty())

            sync.mergeRemoteShared(
                UserId("me"),
                listOf(
                    RemoteSharedNote(
                        id = "S1",
                        ownerId = "me",
                        members = mapOf(
                            "me" to RemoteShareMember("OWNER", "Me", "me@example.com", null, 1L),
                            "bob" to RemoteShareMember("EDITOR", "Bob Lee", "bob.lee@example.com", null, 2L),
                        ),
                        memberIds = listOf("me", "bob"),
                    ),
                ),
            )

            val bob = contacts().single()
            assertEquals("bob", bob.uid.value)
            assertEquals("Bob Lee", bob.displayName)
        }

    @Test
    fun `R9 shared time is the later join of the two in one note`() =
        runTest {
            seed("N", member("N", "me", 20), member("N", "ann", 30))
            seed("B", member("B", "ivan", 20), member("B", "me", 35))

            assertEquals(listOf("ivan", "ann"), orderedUids())
        }

    @Test
    fun `R9 own note with a later invitee ranks above the older contact`() =
        runTest {
            seed("N", member("N", "me", 20), member("N", "ann", 30))
            seed("A", member("A", "me", 10), member("A", "bob", 40))

            assertEquals(listOf("bob", "ann"), orderedUids())
        }

    @Test
    fun `R9 a person takes the latest time over all shared notes`() =
        runTest {
            seed("N", member("N", "me", 20), member("N", "ann", 30))
            seed("A", member("A", "me", 5), member("A", "bob", 10))
            seed("D", member("D", "me", 5), member("D", "bob", 60))

            assertEquals(listOf("bob", "ann"), orderedUids())
            assertEquals(60L, contacts().first { it.uid.value == "bob" }.sharedAt)
        }

    @Test
    fun `R26 repository is built from the dao and auth only and needs no network`() =
        runTest {
            seed("A", member("A", "me", 1), member("A", "bob", 2))

            val parameterTypes =
                ShareContactsRepositoryImpl::class.java.constructors.single().parameterTypes.toSet()

            assertEquals(
                setOf(SharedMemberDao::class.java, AuthRepository::class.java),
                parameterTypes,
            )
            assertEquals(setOf("bob"), uids())
        }

    private suspend fun orderedUids(): List<String> =
        shareSuggestions(contacts().map { it.copy(email = "team.${it.uid.value}@x.com") }, "team")
            .map { it.uid.value }

    private fun syncRepository(): SyncRepositoryImpl {
        val backend = InMemorySharedBackend()
        val clock = object : Clock {
            override fun nowMs(): Long = 1_000L
        }
        return SyncRepositoryImpl(
            RoomTransactor(database),
            database.noteDao(),
            database.tagDao(),
            database.folderDao(),
            database.sharedMemberDao(),
            database.noteImageDao(),
            backend.privateFor("me"),
            EmptyRemoteFolders(),
            backend.sharedFor("me"),
            EmptyRemoteTags(),
            NoteMapper(),
            SharedNoteMapper(),
            NoteImageMapper(),
            clock,
            JournalSyncer(
                RoomTransactor(database),
                database.journalDao(),
                FakeRemoteJournalDataSource(),
                clock,
            ),
        )
    }
}

private class MutableAuth(initial: UserId?) : AuthRepository {
    val user = MutableStateFlow(initial)
    override val currentUser: StateFlow<UserId?> = user
    override val currentProfile: StateFlow<UserProfile?> = MutableStateFlow(null)

    override suspend fun signIn(): Result<UserId> = Result.success(user.value!!)

    override suspend fun signOut() {}
}
