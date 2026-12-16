package app.tessera.ui.update

import app.tessera.domain.model.AppRelease
import app.tessera.domain.model.AppUpdateState
import app.tessera.domain.repository.AppUpdateRepository
import app.tessera.test.fakes.ReleaseFixtures
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal fun resetFileProviderCache() {
    val cache = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null)
    (cache as MutableMap<*, *>).clear()
}

internal const val SIZE_25_MB = 25_104_869L

internal fun testRelease(
    version: String = "0.18.0",
    notes: String = ReleaseFixtures.V0_17_1_BODY,
    sizeBytes: Long = SIZE_25_MB,
) = AppRelease(
    version = version,
    apkUrl = "https://github.com/piashyos/tessera/releases/download/v$version/tessera-$version.apk",
    sizeBytes = sizeBytes,
    sha256 = null,
    notes = notes,
)

internal fun available(notes: String = ReleaseFixtures.V0_17_1_BODY) = AppUpdateState.Available(testRelease(notes = notes))

internal fun downloading(percent: Int = 42, verifying: Boolean = false) =
    AppUpdateState.Downloading(testRelease(), SIZE_25_MB * percent / 100, SIZE_25_MB, verifying)

internal class FakeAppUpdateRepository(initial: AppUpdateState = AppUpdateState.None) : AppUpdateRepository {
    private val mutable = MutableStateFlow(initial)
    override val state: StateFlow<AppUpdateState> = mutable.asStateFlow()

    val sheetCalls = mutableListOf<Boolean>()
    var refreshCount = 0
    var downloadCount = 0
    var cancelCount = 0

    fun set(state: AppUpdateState) {
        mutable.value = state
    }

    override suspend fun refresh() {
        refreshCount++
    }

    override fun startDownload() {
        downloadCount++
    }

    override fun cancelDownload() {
        cancelCount++
    }

    override fun setSheetOpen(open: Boolean) {
        sheetCalls += open
    }
}
