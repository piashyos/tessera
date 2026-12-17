package app.tessera.data.remote

data class RemoteJournalEntry(
    val id: String,
    val date: String,
    val minute: Int,
    val text: String,
    val placedAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)
