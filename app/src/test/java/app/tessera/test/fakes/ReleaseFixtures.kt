package app.tessera.test.fakes

import org.json.JSONArray
import org.json.JSONObject

object ReleaseFixtures {
    const val V0_17_1_TAG = "v0.17.1"
    const val V0_17_1_ASSET_NAME = "tessera-0.17.1.apk"
    const val V0_17_1_ASSET_URL = "https://github.com/piashyos/tessera/releases/download/v0.17.1/tessera-0.17.1.apk"
    const val V0_17_1_ASSET_SIZE = 25104869L
    const val V0_17_1_ASSET_DIGEST = "sha256:1ee50e92c4ae2c5ccf07b5110d890495b452879e64a308b132b512873d1685b7"

    val V0_17_1_BODY: String = """This release adds photo covers for notes and redraws the menus and icons across the app. Versions 0.15.1 to 0.17.0 were not published here, so their changes ship in this release as well.

## What's new

- **Note covers from Unsplash.** In a note's menu, choose Add cover and pick a landscape photo: search Unsplash or start from presets like Nature, Mountains and Ocean. The cover runs edge to edge under the status bar, and the page fades over it. As you scroll, the photo slides away and the header fills in smoothly. Change cover and Remove cover are in the same menu. Covers sync with your notes, shared notes included.
- **Photo credit.** Each cover reads "Photo by *author* on Unsplash"; the name opens the author's profile and "Unsplash" opens the site.
- **Cover gradient switch.** Turn it off in settings and the photo sits as a block under the header instead of fading into the page.
- **Grouped menus.** Menus show their items in rounded groups with space between them, and destructive items such as Delete are red. This covers the note menu, the folder menu and the role menus for shared notes.
- **New icons.** Icons across the app are now filled Fluent System Icons.
- **Hidden settings.** Tap the version row in settings ten times to open a sheet with an option to hide the photo credit on covers.

## Fixes

- The header over a cover no longer shows a hard line at its lower edge while scrolling, and the tag chips lose their backdrop once the photo is gone.
- Image selection handles sit on the rounded corner and are no longer cut off at the edge of the text column.
- Inline images have rounded corners and smaller handles, checkboxes are round, and the image selection frame stays inside the editor.

## Install

Download `tessera-0.17.1.apk` below and open it on the phone (Android 8.0 or newer). Version 0.17.1, build 33. It installs over 0.13.0.
"""

    fun assetJson(
        name: String,
        url: String,
        size: Long,
        digest: String? = null,
    ): JSONObject =
        JSONObject().apply {
            put("name", name)
            put("content_type", "application/vnd.android.package-archive")
            put("size", size)
            put("browser_download_url", url)
            if (digest != null) put("digest", digest)
        }

    fun releaseJson(
        tag: String,
        body: String = "",
        draft: Boolean = false,
        prerelease: Boolean = false,
        assets: List<JSONObject> =
            listOf(assetJson("tessera-${tag.removePrefix("v")}.apk", "https://github.com/piashyos/tessera/releases/download/$tag/tessera-${tag.removePrefix("v")}.apk", 1_000L)),
    ): String =
        JSONObject().apply {
            put("tag_name", tag)
            put("name", "Tessera ${tag.removePrefix("v")}")
            put("draft", draft)
            put("prerelease", prerelease)
            put("body", body)
            put("assets", JSONArray(assets))
        }.toString()

    fun v0_17_1Json(): String =
        releaseJson(
            tag = V0_17_1_TAG,
            body = V0_17_1_BODY,
            assets = listOf(assetJson(V0_17_1_ASSET_NAME, V0_17_1_ASSET_URL, V0_17_1_ASSET_SIZE, V0_17_1_ASSET_DIGEST)),
        )
}
