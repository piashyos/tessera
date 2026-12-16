package app.tessera.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateRulesTest {
    private fun asset(
        name: String = "tessera-0.18.0.apk",
        url: String = "https://github.com/piashyos/tessera/releases/download/v0.18.0/tessera-0.18.0.apk",
        size: Long = 1000L,
        digest: String? = null,
    ) = ReleaseAsset(name, url, size, digest)

    private fun candidate(
        tag: String = "v0.18.0",
        draft: Boolean = false,
        prerelease: Boolean = false,
        assets: List<ReleaseAsset> = listOf(asset()),
    ) = ReleaseCandidate(tag, draft, prerelease, "notes", assets)

    private fun updateAvailable(candidate: ReleaseCandidate, installed: String?): Boolean =
        candidate.toAppRelease()?.let { isNewerVersion(it.version, installed) } ?: false

    @Test
    fun `v0_18_0 is newer than installed 0_17_1`() = assertTrue(updateAvailable(candidate("v0.18.0"), "0.17.1"))

    @Test
    fun `v1_0_0 is newer than installed 0_17_1`() = assertTrue(updateAvailable(candidate("v1.0.0"), "0.17.1"))

    @Test
    fun `same version is not newer`() = assertFalse(updateAvailable(candidate("v0.17.1"), "0.17.1"))

    @Test
    fun `older version is not newer`() = assertFalse(updateAvailable(candidate("v0.17.0"), "0.17.1"))

    @Test
    fun `segments compare as numbers so 0_10_0 beats 0_9_9`() = assertTrue(updateAvailable(candidate("v0.10.0"), "0.9.9"))

    @Test
    fun `segments compare as numbers so 0_9_9 loses to 0_10_0`() = assertFalse(updateAvailable(candidate("v0.9.9"), "0.10.0"))

    @Test
    fun `tag without v is rejected`() = assertFalse(updateAvailable(candidate("0.18.0"), "0.17.1"))

    @Test
    fun `tag with two segments is rejected`() = assertFalse(updateAvailable(candidate("v0.18"), "0.17.1"))

    @Test
    fun `tag with suffix is rejected`() = assertFalse(updateAvailable(candidate("v0.18.0-rc1"), "0.17.1"))

    @Test
    fun `non numeric tag is rejected`() = assertFalse(updateAvailable(candidate("latest"), "0.17.1"))

    @Test
    fun `release without apk asset is rejected`() =
        assertFalse(updateAvailable(candidate(assets = listOf(asset(name = "notes.txt"))), "0.17.1"))

    @Test
    fun `release without assets is rejected`() = assertFalse(updateAvailable(candidate(assets = emptyList()), "0.17.1"))

    @Test
    fun `http asset url is rejected`() =
        assertFalse(updateAvailable(candidate(assets = listOf(asset(url = "http://github.com/a/tessera-0.18.0.apk"))), "0.17.1"))

    @Test
    fun `draft release is rejected`() = assertFalse(updateAvailable(candidate(draft = true), "0.17.1"))

    @Test
    fun `prerelease is rejected`() = assertFalse(updateAvailable(candidate(prerelease = true), "0.17.1"))

    @Test
    fun `unparsable installed version means no update`() = assertFalse(updateAvailable(candidate("v0.18.0"), "abc"))

    @Test
    fun `missing installed version means no update`() = assertFalse(updateAvailable(candidate("v0.18.0"), null))

    @Test
    fun `release maps version without the v prefix and the apk asset`() {
        val release =
            candidate(assets = listOf(asset(name = "x.txt"), asset(size = 42L, digest = "sha256:ABCDEF"))).toAppRelease()!!
        assertEquals("0.18.0", release.version)
        assertEquals(42L, release.sizeBytes)
        assertEquals("abcdef", release.sha256)
        assertEquals("notes", release.notes)
    }

    @Test
    fun `digest of an unknown algorithm is dropped`() {
        assertNull(candidate(assets = listOf(asset(digest = "md5:abc"))).toAppRelease()!!.sha256)
    }

    private val ownKey = setOf("own")
    private val otherKey = setOf("other")

    private fun verdict(
        expectedSize: Long = 100L,
        actualSize: Long? = 100L,
        expectedSha: String? = null,
        actualSha: String? = null,
        archive: ArchiveInfo? = ArchiveInfo("app.tessera", ownKey),
        installed: Set<String>? = ownKey,
    ) = decideFileVerdict(expectedSize, actualSize, expectedSha, actualSha, archive, installed)

    @Test
    fun `everything matches and the key is the same allows install`() = assertEquals(FileVerdict.Install, verdict())

    @Test
    fun `wrong size is corrupt`() = assertEquals(FileVerdict.Corrupt, verdict(actualSize = 99L))

    @Test
    fun `unreadable file is corrupt`() = assertEquals(FileVerdict.Corrupt, verdict(actualSize = null))

    @Test
    fun `wrong digest is corrupt`() = assertEquals(FileVerdict.Corrupt, verdict(expectedSha = "aa", actualSha = "bb"))

    @Test
    fun `missing actual digest when one is expected is corrupt`() =
        assertEquals(FileVerdict.Corrupt, verdict(expectedSha = "aa", actualSha = null))

    @Test
    fun `matching digest ignores case`() = assertEquals(FileVerdict.Install, verdict(expectedSha = "aa", actualSha = "AA"))

    @Test
    fun `foreign package is corrupt`() =
        assertEquals(FileVerdict.Corrupt, verdict(archive = ArchiveInfo("com.other", ownKey)))

    @Test
    fun `file that is not an apk is corrupt`() = assertEquals(FileVerdict.Corrupt, verdict(archive = null))

    @Test
    fun `both signatures read and different is another key`() =
        assertEquals(FileVerdict.DifferentKey, verdict(archive = ArchiveInfo("app.tessera", otherKey)))

    @Test
    fun `archive signature null allows install`() =
        assertEquals(FileVerdict.Install, verdict(archive = ArchiveInfo("app.tessera", null)))

    @Test
    fun `archive signature empty allows install`() =
        assertEquals(FileVerdict.Install, verdict(archive = ArchiveInfo("app.tessera", emptySet())))

    @Test
    fun `installed signature null allows install`() =
        assertEquals(FileVerdict.Install, verdict(archive = ArchiveInfo("app.tessera", otherKey), installed = null))

    @Test
    fun `overlapping signer sets allow install`() =
        assertEquals(
            FileVerdict.Install,
            verdict(archive = ArchiveInfo("app.tessera", setOf("own", "extra")), installed = ownKey),
        )

    @Test
    fun `size is checked before the key`() =
        assertEquals(FileVerdict.Corrupt, verdict(actualSize = 1L, archive = ArchiveInfo("app.tessera", otherKey)))
}
