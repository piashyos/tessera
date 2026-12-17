package app.tessera.domain.model

private const val MAX_SUGGESTIONS = 5
private val EMAIL_PART_SEPARATORS = charArrayOf('.', '_', '-', '+')

data class ShareContact(
    val uid: UserId,
    val displayName: String,
    val email: String,
    val photoUrl: String?,
    val sharedAt: Long,
) {
    val label: String
        get() = displayName.takeIf { it.isNotBlank() && !it.equals(email, ignoreCase = true) } ?: email

    val secondLine: String?
        get() = email.takeIf { label != email }
}

fun shareSuggestions(
    candidates: List<ShareContact>,
    input: String,
    exclude: Set<UserId> = emptySet(),
): List<ShareContact> {
    val query = input.trim().lowercase()
    if (query.isEmpty()) return emptyList()
    val pool = candidates.filter { it.uid !in exclude }
    if (pool.any { it.email.lowercase() == query }) return emptyList()
    return pool
        .filter { it.matches(query) }
        .sortedWith(compareByDescending<ShareContact> { it.sharedAt }.thenBy { it.label.lowercase() })
        .take(MAX_SUGGESTIONS)
}

private fun ShareContact.matches(query: String): Boolean {
    val lowerEmail = email.lowercase()
    val lowerName = if (secondLine != null) displayName.lowercase() else ""
    return emailPartStarts(lowerEmail).any { lowerEmail.startsWith(query, it) } ||
        (lowerName.isNotEmpty() && nameWordStarts(lowerName).any { lowerName.startsWith(query, it) })
}

private fun emailPartStarts(email: String): List<Int> {
    val localEnd = email.indexOf('@').let { if (it < 0) email.length else it }
    return listOf(0) +
        (0 until localEnd).filter { email[it] in EMAIL_PART_SEPARATORS }.map { it + 1 }
}

private fun nameWordStarts(name: String): List<Int> =
    listOf(0) + name.indices.filter { name[it].isLetterOrDigit() && (it == 0 || !name[it - 1].isLetterOrDigit()) }
