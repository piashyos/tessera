package app.tessera.domain.usecase

import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReorderFolderUseCaseTest {
    private data class Call(val id: FolderId, val parentId: FolderId?, val positions: Map<FolderId, Double>)

    private val foldersFlow = MutableStateFlow<List<Folder>>(emptyList())
    private val calls = mutableListOf<Call>()
    private var failure: Throwable? = null
    private val fake = object : FakeFolderRepo() {
        override fun observeFolders(): Flow<List<Folder>> = foldersFlow
        override suspend fun placeFolder(id: FolderId, parentId: FolderId?, positions: Map<FolderId, Double>) {
            failure?.let { throw it }
            calls += Call(id, parentId, positions)
        }
    }
    private val useCase = ReorderFolderUseCase(fake)

    private fun folder(id: String, parent: String? = null, position: Double? = null) =
        Folder(FolderId(id), id, parent?.let(::FolderId), 0L, position = position)

    private fun place(id: String, parent: String?, index: Int) =
        FolderPlacement(FolderId(id), parent?.let(::FolderId), index)

    private fun assertRejected(result: Result<Unit>) {
        assertTrue(result.exceptionOrNull() is FolderValidationException)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `root moves among roots and writes one position`() = runTest {
        foldersFlow.value = listOf(folder("a", position = 0.0), folder("b", position = 1.0), folder("c", position = 2.0))

        val result = useCase(place("c", null, 0))

        assertTrue(result.isSuccess)
        assertEquals(listOf(Call(FolderId("c"), null, mapOf(FolderId("c") to -1.0))), calls)
    }

    @Test
    fun `index counts siblings without the moved folder`() = runTest {
        foldersFlow.value = listOf(folder("a", position = 0.0), folder("b", position = 1.0), folder("c", position = 2.0))

        useCase(place("a", null, 2))

        assertEquals(mapOf(FolderId("a") to 3.0), calls.single().positions)
    }

    @Test
    fun `order of siblings follows position, not the input list`() = runTest {
        foldersFlow.value = listOf(folder("a", position = 5.0), folder("b", position = 1.0), folder("c", position = 3.0))

        useCase(place("a", null, 1))

        assertEquals(mapOf(FolderId("a") to 2.0), calls.single().positions)
    }

    @Test
    fun `subfolder moves into another root`() = runTest {
        foldersFlow.value = listOf(folder("r1"), folder("r2"), folder("c", "r1"))

        val result = useCase(place("c", "r2", 0))

        assertTrue(result.isSuccess)
        assertEquals(listOf(Call(FolderId("c"), FolderId("r2"), mapOf(FolderId("c") to 0.0))), calls)
    }

    @Test
    fun `subfolder moves into a folder with positioned subfolders`() = runTest {
        foldersFlow.value = listOf(
            folder("r1"),
            folder("r2"),
            folder("c", "r1"),
            folder("x", "r2", 1.0),
            folder("y", "r2", 2.0),
        )

        useCase(place("c", "r2", 1))

        assertEquals(mapOf(FolderId("c") to 1.5), calls.single().positions)
    }

    @Test
    fun `missing folder is rejected`() = runTest {
        foldersFlow.value = listOf(folder("a"))

        assertRejected(useCase(place("ghost", null, 0)))
    }

    @Test
    fun `root cannot become a subfolder`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("b"))

        assertRejected(useCase(place("a", "b", 0)))
    }

    @Test
    fun `subfolder cannot become a root`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("c", "a"))

        assertRejected(useCase(place("c", null, 0)))
    }

    @Test
    fun `missing parent is rejected`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("c", "a"))

        assertRejected(useCase(place("c", "ghost", 0)))
    }

    @Test
    fun `parent that is a subfolder is rejected`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("b"), folder("c", "a"), folder("d", "b"))

        assertRejected(useCase(place("c", "d", 0)))
    }

    @Test
    fun `parent equal to the folder itself is rejected`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("c", "a"))

        assertRejected(useCase(place("c", "c", 0)))
    }

    @Test
    fun `index out of range is rejected`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("b"), folder("c"))

        assertRejected(useCase(place("a", null, -1)))
        assertRejected(useCase(place("a", null, 3)))
    }

    @Test
    fun `last valid index is the sibling count`() = runTest {
        foldersFlow.value = listOf(folder("a", position = 0.0), folder("b", position = 1.0), folder("c", position = 2.0))

        assertTrue(useCase(place("a", null, 2)).isSuccess)
        assertEquals(1, calls.size)
    }

    @Test
    fun `same parent and same place is a no-op without a write`() = runTest {
        foldersFlow.value = listOf(folder("a", position = 0.0), folder("b", position = 1.0), folder("c", position = 2.0))

        val result = useCase(place("b", null, 1))

        assertTrue(result.isSuccess)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `no-op also holds for unpositioned alphabetical folders and subfolders`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("b"), folder("x", "a"), folder("y", "a"))

        assertTrue(useCase(place("b", null, 1)).isSuccess)
        assertTrue(useCase(place("y", "a", 1)).isSuccess)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `same parent different place writes`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("b"), folder("c"))

        useCase(place("a", null, 1))

        assertEquals(
            listOf(Call(FolderId("a"), null, mapOf(FolderId("b") to 0.0, FolderId("a") to 1.0))),
            calls,
        )
    }

    @Test
    fun `same index under another parent is not a no-op`() = runTest {
        foldersFlow.value = listOf(folder("r1"), folder("r2"), folder("c", "r1"))

        useCase(place("c", "r2", 0))

        assertEquals(1, calls.size)
    }

    @Test
    fun `repository failure comes back as a failed result`() = runTest {
        foldersFlow.value = listOf(folder("a"), folder("b"))
        failure = IllegalStateException("boom")

        val result = useCase(place("a", null, 1))

        assertEquals("boom", result.exceptionOrNull()?.message)
    }
}
