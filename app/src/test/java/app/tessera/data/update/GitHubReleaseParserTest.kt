package app.tessera.data.update

import app.tessera.test.fakes.ReleaseFixtures
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseParserTest {
    @Test
    fun `real v0_17_1 response parses with asset size digest and url`() {
        val candidate = parseGitHubRelease(ReleaseFixtures.v0_17_1Json())!!
        assertEquals("v0.17.1", candidate.tag)
        assertFalse(candidate.draft)
        assertFalse(candidate.prerelease)
        assertEquals(ReleaseFixtures.V0_17_1_BODY, candidate.notes)
        val asset = candidate.assets.single()
        assertEquals(ReleaseFixtures.V0_17_1_ASSET_NAME, asset.name)
        assertEquals(ReleaseFixtures.V0_17_1_ASSET_URL, asset.url)
        assertEquals(25_104_869L, asset.sizeBytes)
        assertEquals(ReleaseFixtures.V0_17_1_ASSET_DIGEST, asset.digest)
    }

    @Test
    fun `fixture body survives a json round trip`() {
        val body = JSONObject(ReleaseFixtures.v0_17_1Json()).getString("body")
        assertEquals(ReleaseFixtures.V0_17_1_BODY, body)
        assertTrue(body.contains("## Install"))
    }

    @Test
    fun `draft and prerelease flags are read`() {
        val candidate = parseGitHubRelease(ReleaseFixtures.releaseJson("v1.0.0", draft = true, prerelease = true))!!
        assertTrue(candidate.draft)
        assertTrue(candidate.prerelease)
    }

    @Test
    fun `null body becomes empty notes and missing digest stays null`() {
        val json =
            JSONObject(ReleaseFixtures.releaseJson("v1.0.0", assets = listOf(ReleaseFixtures.assetJson("a.apk", "https://x/a.apk", 5L))))
                .put("body", JSONObject.NULL)
                .toString()
        val candidate = parseGitHubRelease(json)!!
        assertEquals("", candidate.notes)
        assertNull(candidate.assets.single().digest)
    }

    @Test
    fun `release without assets key has an empty asset list`() {
        val candidate = parseGitHubRelease("""{"tag_name":"v1.0.0"}""")!!
        assertTrue(candidate.assets.isEmpty())
    }

    @Test
    fun `broken json is null`() = assertNull(parseGitHubRelease("{not json"))

    @Test
    fun `json array is null`() = assertNull(parseGitHubRelease("[]"))

    @Test
    fun `object without tag is null`() = assertNull(parseGitHubRelease("""{"message":"Not Found"}"""))

    @Test
    fun `real fixture parses and is not null`() = assertNotNull(parseGitHubRelease(ReleaseFixtures.v0_17_1Json()))
}
