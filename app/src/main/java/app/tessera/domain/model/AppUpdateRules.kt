package app.tessera.domain.model

const val UPDATE_PACKAGE_NAME = "app.tessera"

private val TAG_PATTERN = Regex("""^v(\d+)\.(\d+)\.(\d+)$""")
private val VERSION_PATTERN = Regex("""^(\d+)\.(\d+)\.(\d+)$""")
private const val DIGEST_PREFIX = "sha256:"

private fun Regex.segments(text: String): List<Int>? {
    val groups = matchEntire(text)?.groupValues ?: return null
    val numbers = groups.drop(1).map { it.toIntOrNull() }
    return if (numbers.any { it == null }) null else numbers.filterNotNull()
}

private fun compareSegments(a: List<Int>, b: List<Int>): Int {
    for (i in a.indices) {
        val diff = a[i].compareTo(b[i])
        if (diff != 0) return diff
    }
    return 0
}

fun isNewerVersion(version: String, installed: String?): Boolean {
    if (installed == null) return false
    val candidate = VERSION_PATTERN.segments(version) ?: return false
    val current = VERSION_PATTERN.segments(installed) ?: return false
    return compareSegments(candidate, current) > 0
}

fun ReleaseCandidate.toAppRelease(): AppRelease? {
    if (draft || prerelease) return null
    if (TAG_PATTERN.segments(tag) == null) return null
    val asset =
        assets.firstOrNull {
            it.name.endsWith(".apk", ignoreCase = true) && it.url.startsWith("https://") && it.sizeBytes > 0
        } ?: return null
    return AppRelease(
        version = tag.removePrefix("v"),
        apkUrl = asset.url,
        sizeBytes = asset.sizeBytes,
        sha256 = asset.digest?.takeIf { it.startsWith(DIGEST_PREFIX) }?.removePrefix(DIGEST_PREFIX)?.lowercase(),
        notes = notes,
    )
}

fun decideFileVerdict(
    expectedSizeBytes: Long,
    actualSizeBytes: Long?,
    expectedSha256: String?,
    actualSha256: String?,
    archive: ArchiveInfo?,
    installedSigners: Set<String>?,
): FileVerdict {
    if (actualSizeBytes == null || actualSizeBytes != expectedSizeBytes) return FileVerdict.Corrupt
    if (expectedSha256 != null && !expectedSha256.equals(actualSha256, ignoreCase = true)) return FileVerdict.Corrupt
    if (archive == null || archive.packageName != UPDATE_PACKAGE_NAME) return FileVerdict.Corrupt
    val archiveSigners = archive.signers.orEmpty()
    val current = installedSigners.orEmpty()
    val bothRead = archiveSigners.isNotEmpty() && current.isNotEmpty()
    return if (bothRead && archiveSigners.intersect(current).isEmpty()) FileVerdict.DifferentKey else FileVerdict.Install
}
