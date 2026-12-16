package app.tessera.data.update

import app.tessera.domain.model.ReleaseAsset
import app.tessera.domain.model.ReleaseCandidate
import org.json.JSONObject

fun parseGitHubRelease(json: String): ReleaseCandidate? =
    try {
        val root = JSONObject(json)
        val tag = root.optString("tag_name", "").takeIf { it.isNotEmpty() }
        if (tag == null) {
            null
        } else {
            val assets = root.optJSONArray("assets")
            ReleaseCandidate(
                tag = tag,
                draft = root.optBoolean("draft", false),
                prerelease = root.optBoolean("prerelease", false),
                notes = text(root, "body"),
                assets =
                    List(assets?.length() ?: 0) { index ->
                        val asset = assets!!.optJSONObject(index) ?: JSONObject()
                        ReleaseAsset(
                            name = text(asset, "name"),
                            url = text(asset, "browser_download_url"),
                            sizeBytes = asset.optLong("size", 0L),
                            digest = text(asset, "digest").takeIf { it.isNotEmpty() },
                        )
                    },
            )
        }
    } catch (e: org.json.JSONException) {
        null
    }

private fun text(obj: JSONObject, key: String): String = if (obj.isNull(key)) "" else obj.optString(key, "")
