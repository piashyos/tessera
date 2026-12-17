package app.tessera.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.UserId
import app.tessera.domain.repository.SyncRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncWorkerTest {
    private class FakeSyncRepository(private val result: Result<Unit>) : SyncRepository {
        override suspend fun syncNow(uid: UserId): Result<Unit> = result
        override suspend fun pushLocalChanges(uid: UserId): Result<Unit> = Result.success(Unit)
        override suspend fun purgeTombstones(uid: UserId): Result<Unit> = Result.success(Unit)
        override suspend fun purgeLocalTombstones(): Result<Unit> = Result.success(Unit)
        override suspend fun permanentlyDelete(uid: UserId, ids: List<NoteId>): Result<Unit> = Result.success(Unit)
        override fun observeRemote(uid: UserId): Flow<Unit> = emptyFlow()
    }

    private fun run(result: Result<Unit>): ListenableWorker.Result {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = SyncWorker(appContext, workerParameters, FakeSyncRepository(result))
        }
        val worker = TestListenableWorkerBuilder<SyncWorker>(context)
            .setWorkerFactory(factory)
            .setInputData(workDataOf(SyncWorker.KEY_UID to "u1"))
            .build()
        return runBlocking { worker.doWork() }
    }

    private fun denied() =
        FirebaseFirestoreException("PERMISSION_DENIED", FirebaseFirestoreException.Code.PERMISSION_DENIED)

    @Test
    fun `a successful sync is a success`() {
        assertEquals(ListenableWorker.Result.success(), run(Result.success(Unit)))
    }

    @Test
    fun `permission denied is not retried, so the status turns to error`() {
        assertEquals(ListenableWorker.Result.failure(), run(Result.failure(denied())))
    }

    @Test
    fun `permission denied wrapped in a cause chain is not retried`() {
        assertEquals(
            ListenableWorker.Result.failure(),
            run(Result.failure(IllegalStateException("sync", RuntimeException("wrapped", denied())))),
        )
    }

    @Test
    fun `other firestore errors are retried`() {
        val unavailable = FirebaseFirestoreException("UNAVAILABLE", FirebaseFirestoreException.Code.UNAVAILABLE)

        assertEquals(ListenableWorker.Result.retry(), run(Result.failure(unavailable)))
    }

    @Test
    fun `a network error is retried`() {
        assertEquals(ListenableWorker.Result.retry(), run(Result.failure(IOException("offline"))))
    }
}
