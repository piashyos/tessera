package app.tessera.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.tessera.core.connectivity.ConnectivityObserver
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.data.repository.AccountRepositoryImpl
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.UserId
import app.tessera.domain.repository.AccountRepository
import app.tessera.domain.repository.SyncRepository
import app.tessera.test.fakes.FakeAuthRepository
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
class SyncManagerTest {
    private lateinit var db: NotesDatabase
    private lateinit var workManager: WorkManager
    private lateinit var account: CountingAccountRepository
    private val auth = FakeAuthRepository()
    private val sync = RecordingSyncRepository()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManager = WorkManager.getInstance(context)
        db = Room.inMemoryDatabaseBuilder(context, NotesDatabase::class.java).allowMainThreadQueries().build()
        account = CountingAccountRepository(AccountRepositoryImpl(db.noteDao(), db.journalDao(), db))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun manager() = SyncManager(
        workManager,
        auth,
        sync,
        account,
        object : ConnectivityObserver {
            override val isOnline: Flow<Boolean> = MutableStateFlow(true)
        },
    )

    private suspend fun journalEntry(id: String, ownerId: String?) =
        db.journalDao().upsert(JournalEntryEntity(id, ownerId, 20_000, 540, "text $id", 1, false, 1, null, 5))

    private fun await(condition: () -> Boolean) = runBlocking {
        withTimeout(5_000) {
            while (!condition()) delay(10)
        }
    }

    @Test
    fun `sign-in then sign-out wipes local data once and the journal is empty (R89)`() = runBlocking {
        journalEntry("j1", "u1")
        auth.setUser(UserId("u1"))
        manager().start()
        await { sync.observeCalls.get() == 1 }
        assertEquals(0, account.clears.get())

        auth.signOut()
        await { account.clears.get() == 1 }

        assertTrue(db.journalDao().getAll().isEmpty())
        delay(200)
        assertEquals(1, account.clears.get())
    }

    @Test
    fun `a cold start without sign-in does not clear anything, the journal stays (R89)`() = runBlocking {
        journalEntry("j1", null)
        manager().start()
        await { sync.purgeLocalCalls.get() == 1 }

        delay(300)

        assertEquals(0, account.clears.get())
        assertEquals(listOf("j1"), db.journalDao().getAll().map { it.id })
    }

    @Test
    fun `signing in over another account's journal flushes then wipes it for account isolation`() = runBlocking {
        journalEntry("theirs", "u2")
        auth.setUser(UserId("u1"))
        manager().start()

        await { account.clears.get() == 1 }

        assertTrue(sync.pushCalls.get() >= 1)
        assertTrue(db.journalDao().getAll().isEmpty())
    }

    @Test
    fun `an unflushed foreign journal is kept until the push succeeds`() = runBlocking {
        journalEntry("theirs", "u2")
        sync.pushResult = Result.failure(IllegalStateException("offline"))
        auth.setUser(UserId("u1"))
        manager().start()

        await { sync.pushCalls.get() == 1 }
        delay(200)

        assertEquals(0, account.clears.get())
        assertEquals(listOf("theirs"), db.journalDao().getAll().map { it.id })
    }

    class CountingAccountRepository(
        private val real: AccountRepository,
    ) : AccountRepository by real {
        val clears = AtomicInteger()

        override suspend fun clearLocalData() {
            clears.incrementAndGet()
            real.clearLocalData()
        }
    }

    class RecordingSyncRepository : SyncRepository {
        val observeCalls = AtomicInteger()
        val purgeLocalCalls = AtomicInteger()
        val pushCalls = AtomicInteger()

        @Volatile
        var pushResult: Result<Unit> = Result.success(Unit)

        override suspend fun syncNow(uid: UserId): Result<Unit> = Result.success(Unit)

        override suspend fun pushLocalChanges(uid: UserId): Result<Unit> {
            pushCalls.incrementAndGet()
            return pushResult
        }

        override suspend fun purgeTombstones(uid: UserId): Result<Unit> = Result.success(Unit)

        override suspend fun purgeLocalTombstones(): Result<Unit> {
            purgeLocalCalls.incrementAndGet()
            return Result.success(Unit)
        }

        override suspend fun permanentlyDelete(uid: UserId, ids: List<NoteId>): Result<Unit> = Result.success(Unit)

        override fun observeRemote(uid: UserId): Flow<Unit> {
            observeCalls.incrementAndGet()
            return emptyFlow()
        }
    }
}
