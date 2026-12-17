package app.tessera.ui.journal

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tessera.core.util.Clock
import app.tessera.data.local.NotesDatabase
import app.tessera.data.local.RoomTransactor
import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.data.remote.RemoteJournalEntry
import app.tessera.data.repository.JournalRepositoryImpl
import app.tessera.data.repository.JournalSyncer
import app.tessera.domain.model.UserId
import app.tessera.domain.repository.SyncScheduler
import app.tessera.test.fakes.FakeAuthRepository
import app.tessera.test.fakes.FakeRemoteJournalDataSource
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.tessera.test.fakes.FakeUserPreferences

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JournalEntriesRealRepositoryTest {
    private val uid = UserId("u1")
    private val day = LocalDate.of(2026, 12, 14)
    private val other = LocalDate.of(2026, 12, 3)
    private val ticks = AtomicLong(1_000)
    private val repoClock = object : Clock {
        override fun nowMs() = ticks.incrementAndGet()
    }
    private val viewClock = object : Clock {
        override fun nowMs() = day.atTime(14, 7).toInstant(ZoneOffset.UTC).toEpochMilli()
    }
    private val dispatcher = UnconfinedTestDispatcher()
    private val previousZone = TimeZone.getDefault()
    private lateinit var db: NotesDatabase
    private lateinit var syncer: JournalSyncer
    private lateinit var viewModel: JournalViewModel

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))
        Dispatchers.setMain(dispatcher)
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NotesDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        syncer = JournalSyncer(RoomTransactor(db), db.journalDao(), FakeRemoteJournalDataSource(), repoClock)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(previousZone)
        db.close()
    }

    private suspend fun until(condition: suspend () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(10_000) {
                while (!condition()) delay(10)
            }
        }
    }

    private suspend fun entry(id: String) = db.journalDao().getById(id)

    private fun kotlinx.coroutines.test.TestScope.start(vararg rows: JournalEntryEntity) {
        rows.forEach { runBlockingInsert(it) }
        val repository = JournalRepositoryImpl(
            db.journalDao(),
            FakeAuthRepository(uid),
            repoClock,
            object : SyncScheduler {
                override fun requestSync() = Unit
            },
        )
        viewModel = JournalViewModel(repository, FakeUserPreferences(), viewClock)
        backgroundScope.launch(dispatcher) { viewModel.state.collect { } }
    }

    private fun runBlockingInsert(row: JournalEntryEntity) = kotlinx.coroutines.runBlocking { db.journalDao().upsert(row) }

    private fun saved(id: String, minute: Int = 600, date: LocalDate = day, text: String = "абв") =
        JournalEntryEntity(id, "u1", date.toEpochDay(), minute, text, 5, false, 10)

    private suspend fun beginEdit(id: String, typed: String) {
        until { (viewModel.state.value as? JournalState.Content)?.byDate?.get(day)?.any { it.id.value == id } == true }
        val line = (viewModel.state.value as JournalState.Content).byDate.getValue(day).first { it.id.value == id }
        viewModel.onStartEdit(day, line)
        viewModel.onTextChange(typed)
    }

    private suspend fun remote(id: String, date: LocalDate, minute: Int, text: String, deletedAt: Long?, placedAt: Long = 5) =
        syncer.merge(uid, listOf(RemoteJournalEntry(id, date.toString(), minute, text, placedAt, 9_000_000, deletedAt)))

    @Test
    fun `a deletion merged during edit continues the field text as a new entry that becomes regular on finish`() = runTest(dispatcher) {
        start(saved("x"))
        beginEdit("x", "абвг")
        remote("x", day, 600, "абв", deletedAt = 8_000_000)
        until { viewModel.edit.value?.id?.value != "x" }
        val edit = viewModel.edit.value!!
        val created = entry(edit.id.value)!!
        assertTrue(created.isNew)
        assertEquals("абвг", created.text)
        assertEquals(600, created.minuteOfDay)
        assertEquals(day.toEpochDay(), created.epochDay)
        assertEquals(5L, created.placedAt)
        assertNotNull(entry("x")!!.deletedAt)
        viewModel.onFinish()
        until { entry(edit.id.value)?.isNew == false }
        assertEquals("абвг", entry(edit.id.value)!!.text)
        assertNull(entry(edit.id.value)!!.deletedAt)
        assertNotNull(entry("x")!!.deletedAt)
        assertNull(viewModel.edit.value)
    }

    @Test
    fun `a journal wiped during edit ends the edit without a copy`() = runTest(dispatcher) {
        start(saved("x"))
        beginEdit("x", "абвг")
        db.journalDao().deleteByOwner("u1")
        until { viewModel.edit.value == null }
        assertTrue(db.journalDao().getLive().isEmpty())
        assertNull(entry("x"))
    }

    @Test
    fun `a version of the entry on another day merged during edit makes no copy and the finish writes the field text there`() = runTest(dispatcher) {
        start(saved("x"))
        beginEdit("x", "абвг")
        remote("x", other, 660, "абв", deletedAt = null)
        until { entry("x")?.epochDay == other.toEpochDay() }
        runCurrent()
        assertEquals("x", viewModel.edit.value!!.id.value)
        assertEquals("абвг", viewModel.edit.value!!.text)
        assertEquals(1, db.journalDao().getLive().size)
        viewModel.onFinish()
        until { entry("x")?.text == "абвг" }
        val moved = entry("x")!!
        assertEquals(other.toEpochDay(), moved.epochDay)
        assertEquals(660, moved.minuteOfDay)
        assertFalse(moved.isNew)
        assertNotEquals(day.toEpochDay(), moved.epochDay)
    }

    @Test
    fun `the continued entry takes the place of the card and not of the arrived tombstone`() = runTest(dispatcher) {
        start(saved("x"))
        beginEdit("x", "абвг")
        remote("x", day, 660, "абв", deletedAt = 8_000_000, placedAt = 7)
        until { viewModel.edit.value?.id?.value != "x" }
        val edit = viewModel.edit.value!!
        val created = entry(edit.id.value)!!
        assertEquals(600, created.minuteOfDay)
        assertEquals(5L, created.placedAt)
        viewModel.onFinish()
        until { entry(edit.id.value)?.isNew == false }
        assertEquals(600, entry(edit.id.value)!!.minuteOfDay)
        assertEquals(5L, entry(edit.id.value)!!.placedAt)
    }

    @Test
    fun `clearing all tables during edit ends the edit without a copy`() = runTest(dispatcher) {
        start(saved("x"))
        beginEdit("x", "абвг")
        withContext(Dispatchers.IO) { db.clearAllTables() }
        until { viewModel.edit.value == null }
        assertTrue(db.journalDao().getLive().isEmpty())
        assertNull(entry("x"))
    }
}
