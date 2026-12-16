package app.tessera.data.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.tessera.domain.model.AppRelease
import kotlinx.coroutines.flow.first
import org.json.JSONException
import org.json.JSONObject

private val Context.appUpdateDataStore by preferencesDataStore(name = "app_update")
private val KEY_LAST_ANSWER_AT = longPreferencesKey("last_answer_at")
private val KEY_RELEASE = stringPreferencesKey("release")
private val KEY_SIGNATURE_MISMATCH_VERSION = stringPreferencesKey("signature_mismatch_version")

fun Context.appUpdateStore(): AppUpdateStore = AppUpdateStore(appUpdateDataStore)

class AppUpdateStore(private val store: DataStore<Preferences>) {
    suspend fun lastAnswerAt(): Long? = store.data.first()[KEY_LAST_ANSWER_AT]

    suspend fun recordAnswer(atMs: Long) {
        store.edit { it[KEY_LAST_ANSWER_AT] = atMs }
    }

    suspend fun release(): AppRelease? = store.data.first()[KEY_RELEASE]?.let(::decode)

    suspend fun saveRelease(release: AppRelease?) {
        store.edit {
            if (release == null) it.remove(KEY_RELEASE) else it[KEY_RELEASE] = encode(release)
        }
    }

    suspend fun signatureMismatchVersion(): String? = store.data.first()[KEY_SIGNATURE_MISMATCH_VERSION]

    suspend fun saveSignatureMismatchVersion(version: String?) {
        store.edit {
            if (version == null) it.remove(KEY_SIGNATURE_MISMATCH_VERSION) else it[KEY_SIGNATURE_MISMATCH_VERSION] = version
        }
    }

    private fun encode(release: AppRelease): String =
        JSONObject()
            .put("version", release.version)
            .put("url", release.apkUrl)
            .put("size", release.sizeBytes)
            .put("sha256", release.sha256 ?: JSONObject.NULL)
            .put("notes", release.notes)
            .toString()

    private fun decode(json: String): AppRelease? =
        try {
            val root = JSONObject(json)
            AppRelease(
                version = root.getString("version"),
                apkUrl = root.getString("url"),
                sizeBytes = root.getLong("size"),
                sha256 = if (root.isNull("sha256")) null else root.getString("sha256"),
                notes = root.optString("notes", ""),
            )
        } catch (e: JSONException) {
            null
        }
}
