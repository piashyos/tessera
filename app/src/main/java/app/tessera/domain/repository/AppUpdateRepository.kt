package app.tessera.domain.repository

import app.tessera.domain.model.AppUpdateState
import kotlinx.coroutines.flow.StateFlow

interface AppUpdateRepository {
    val state: StateFlow<AppUpdateState>

    suspend fun refresh()

    fun startDownload()

    fun cancelDownload()

    fun setSheetOpen(open: Boolean)
}
