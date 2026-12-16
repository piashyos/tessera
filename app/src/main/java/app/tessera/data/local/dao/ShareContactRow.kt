package app.tessera.data.local.dao

data class ShareContactRow(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String?,
    val theirJoinedAt: Long,
    val myJoinedAt: Long,
)
