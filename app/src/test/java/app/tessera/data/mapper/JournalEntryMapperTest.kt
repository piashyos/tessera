package app.tessera.data.mapper

import app.tessera.data.local.entity.JournalEntryEntity
import app.tessera.data.remote.RemoteJournalEntry
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JournalEntryMapperTest {
    private val entity = JournalEntryEntity(
        id = "e1",
        ownerId = "u1",
        epochDay = LocalDate.of(2026, 12, 14).toEpochDay(),
        minuteOfDay = 575,
        text = "text",
        placedAt = 11,
        isNew = false,
        updatedAt = 12,
        deletedAt = null,
        syncedAt = null,
    )

    @Test
    fun `remote carries date as ISO string and minute as in the entity`() {
        val remote = JournalEntryMapper.toRemote(entity)

        assertEquals(RemoteJournalEntry("e1", "2026-12-14", 575, "text", 11, 12, null), remote)
    }

    @Test
    fun `wire map has exactly the keys the Firestore rules allow`() {
        val wire = JournalEntryMapper.toWire(JournalEntryMapper.toRemote(entity))

        assertEquals(setOf("date", "minute", "text", "placedAt", "updatedAt", "deletedAt"), wire.keys)
        assertEquals("2026-12-14", wire["date"])
        assertEquals(575, wire["minute"])
        assertNull(wire["deletedAt"])
    }

    @Test
    fun `wire round trip keeps every field`() {
        val remote = JournalEntryMapper.toRemote(entity.copy(deletedAt = 99))

        assertEquals(remote, JournalEntryMapper.fromWire("e1", JournalEntryMapper.toWire(remote)))
    }

    @Test
    fun `wire numbers may arrive as any Number type`() {
        val parsed = JournalEntryMapper.fromWire(
            "e1",
            mapOf("date" to "2026-12-14", "minute" to 575L, "text" to "t", "placedAt" to 1, "updatedAt" to 2.0),
        )

        assertEquals(575, parsed?.minute)
        assertEquals(2L, parsed?.updatedAt)
        assertEquals(1L, parsed?.placedAt)
    }

    @Test
    fun `malformed documents are skipped`() {
        assertNull(JournalEntryMapper.fromWire("e1", null))
        assertNull(JournalEntryMapper.fromWire("e1", mapOf("date" to "2026-12-14", "minute" to 5)))
        assertNull(
            JournalEntryMapper.toEntity(
                RemoteJournalEntry("e1", "not-a-date", 5, "t", 1, 1),
                ownerId = "u1",
                syncedAt = 1,
            ),
        )
    }

    @Test
    fun `remote entry becomes a synced regular entity owned by the account, minute snapped`() {
        val local = JournalEntryMapper.toEntity(
            RemoteJournalEntry("e1", "2026-12-14", 577, "t", 1, 2, deletedAt = 3),
            ownerId = "u1",
            syncedAt = 50,
        )!!

        assertEquals(575, local.minuteOfDay)
        assertEquals("u1", local.ownerId)
        assertEquals(50L, local.syncedAt)
        assertEquals(3L, local.deletedAt)
        assertFalse(local.isNew)
        assertTrue(local.epochDay == LocalDate.of(2026, 12, 14).toEpochDay())
    }
}
