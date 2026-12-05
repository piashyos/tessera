package app.tessera.domain.usecase

import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderSaveResult
import app.tessera.domain.model.NoteId
import app.tessera.domain.model.inDisplayOrder
import app.tessera.domain.repository.FolderRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class ObserveFoldersUseCase @Inject constructor(private val repo: FolderRepository) {
    operator fun invoke() = repo.observeFolders()
}

class ObserveFolderTreeUseCase @Inject constructor(private val repo: FolderRepository) {
    operator fun invoke() = repo.observeFolderTree()
}

class ObserveNotesInFolderUseCase @Inject constructor(private val repo: FolderRepository) {
    operator fun invoke(folderId: FolderId) = repo.observeNotesInFolder(folderId)
}

class ObserveFolderForNoteUseCase @Inject constructor(private val repo: FolderRepository) {
    operator fun invoke(noteId: NoteId) = repo.observeFolderForNote(noteId)
}

class ObserveFolderAssignmentsUseCase @Inject constructor(private val repo: FolderRepository) {
    operator fun invoke() = repo.observeFolderAssignments()
}

class CreateFolderUseCase @Inject constructor(private val repo: FolderRepository) {
    suspend operator fun invoke(name: String, color: String? = null, icon: String? = null) =
        repo.createFolder(name, color, icon)
}

class CreateSubfolderUseCase @Inject constructor(private val repo: FolderRepository) {
    suspend operator fun invoke(
        parentId: FolderId,
        name: String,
        color: String? = null,
        icon: String? = null,
    ): FolderSaveResult {
        val folders = repo.observeFolders().first()
        val parent = folders.firstOrNull { it.id == parentId }
            ?: return FolderSaveResult.Invalid("parent not found")
        if (parent.parentId != null) {
            return FolderSaveResult.Invalid("depth")
        }
        return repo.createSubfolder(parentId, name, color, icon)
    }
}

class UpdateFolderUseCase @Inject constructor(private val repo: FolderRepository) {
    suspend operator fun invoke(id: FolderId, name: String, color: String?, icon: String?) =
        repo.updateFolder(id, name, color, icon)
}

class ReorderFolderUseCase @Inject constructor(private val repo: FolderRepository) {
    suspend operator fun invoke(placement: FolderPlacement): Result<Unit> {
        val folders = repo.observeFolders().first()
        val folder = folders.firstOrNull { it.id == placement.folderId }
            ?: return Result.failure(FolderValidationException("folder not found"))
        if ((folder.parentId == null) != (placement.parentId == null)) {
            return Result.failure(FolderValidationException("level"))
        }
        if (placement.parentId != null) {
            val parent = folders.firstOrNull { it.id == placement.parentId }
            if (parent == null || parent.parentId != null || parent.id == folder.id) {
                return Result.failure(FolderValidationException("parent"))
            }
        }
        val siblings = folders
            .filter { it.parentId == placement.parentId && it.id != folder.id }
            .inDisplayOrder()
        if (placement.index !in 0..siblings.size) {
            return Result.failure(FolderValidationException("index"))
        }
        if (folder.parentId == placement.parentId) {
            val currentIndex = folders
                .filter { it.parentId == folder.parentId }
                .inDisplayOrder()
                .indexOfFirst { it.id == folder.id }
            if (currentIndex == placement.index) return Result.success(Unit)
        }
        val positions = planFolderPositions(siblings, folder.id, placement.index)
        return runCatching { repo.placeFolder(folder.id, placement.parentId, positions) }
    }
}

class DeleteFolderUseCase @Inject constructor(private val repo: FolderRepository) {
    suspend operator fun invoke(id: FolderId) = repo.deleteFolder(id)
}

class MoveNoteToFolderUseCase @Inject constructor(private val repo: FolderRepository) {
    suspend operator fun invoke(noteId: NoteId, folderId: FolderId?) = repo.assignNote(noteId, folderId)
}

class FolderValidationException(message: String) : RuntimeException(message)
