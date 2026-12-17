package app.tessera.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "journal_entries",
    indices = [
        Index("epochDay"),
        Index("ownerId"),
    ],
)
data class JournalEntryEntity(
    @PrimaryKey val id: String,
    val ownerId: String? = null,
    val epochDay: Long,
    val minuteOfDay: Int,
    val text: String,
    val placedAt: Long,
    @ColumnInfo(defaultValue = "0") val isNew: Boolean = false,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncedAt: Long? = null,
)
