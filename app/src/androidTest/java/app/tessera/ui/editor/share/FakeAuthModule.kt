package app.tessera.ui.editor.share

import app.tessera.core.di.RepositoryModule
import app.tessera.data.drive.DataStoreDriveFolderCache
import app.tessera.data.drive.DriveAuthManager
import app.tessera.data.drive.DriveFolderCache
import app.tessera.data.drive.PlayServicesDriveAuthManager
import app.tessera.data.remote.FirestoreFoldersClient
import app.tessera.data.remote.FirestoreNotesClient
import app.tessera.data.remote.FirestoreSharedNotesClient
import app.tessera.data.remote.FirestoreTagsClient
import app.tessera.data.remote.FirestoreUserDirectory
import app.tessera.data.remote.RemoteFoldersDataSource
import app.tessera.data.remote.RemoteNotesDataSource
import app.tessera.data.remote.RemoteSharedNotesDataSource
import app.tessera.data.remote.RemoteTagsDataSource
import app.tessera.data.remote.UserDirectoryDataSource
import app.tessera.data.repository.AccountRepositoryImpl
import app.tessera.data.repository.FolderRepositoryImpl
import app.tessera.data.repository.LinkPreviewRepositoryImpl
import app.tessera.data.repository.NoteImagesRepositoryImpl
import app.tessera.data.repository.NotesRepositoryImpl
import app.tessera.data.repository.ShareContactsRepositoryImpl
import app.tessera.data.repository.SharedNotesGateway
import app.tessera.data.repository.SharedNotesGatewayImpl
import app.tessera.data.repository.SyncRepositoryImpl
import app.tessera.data.repository.TagRepositoryImpl
import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.domain.repository.AccountRepository
import app.tessera.domain.repository.AuthRepository
import app.tessera.domain.repository.FolderRepository
import app.tessera.domain.repository.LinkPreviewRepository
import app.tessera.domain.repository.NoteImagesRepository
import app.tessera.domain.repository.NotesRepository
import app.tessera.domain.repository.ShareContactsRepository
import app.tessera.domain.repository.SyncRepository
import app.tessera.domain.repository.SyncScheduler
import app.tessera.domain.repository.TagRepository
import app.tessera.sync.DefaultImageUploadNotifier
import app.tessera.sync.ImageUploadNotifier
import app.tessera.sync.ImageWorkScheduler
import app.tessera.sync.WorkManagerImageWorkScheduler
import app.tessera.sync.WorkManagerSyncScheduler
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [RepositoryModule::class])
abstract class FakeAuthRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindNotesRepository(impl: NotesRepositoryImpl): NotesRepository

    @Binds
    @Singleton
    abstract fun bindSyncRepository(impl: SyncRepositoryImpl): SyncRepository

    @Binds
    @Singleton
    abstract fun bindAccountRepository(impl: AccountRepositoryImpl): AccountRepository

    @Binds
    @Singleton
    abstract fun bindRemoteNotesDataSource(impl: FirestoreNotesClient): RemoteNotesDataSource

    @Binds
    @Singleton
    abstract fun bindRemoteFoldersDataSource(impl: FirestoreFoldersClient): RemoteFoldersDataSource

    @Binds
    @Singleton
    abstract fun bindRemoteTagsDataSource(impl: FirestoreTagsClient): RemoteTagsDataSource

    @Binds
    @Singleton
    abstract fun bindRemoteSharedNotesDataSource(impl: FirestoreSharedNotesClient): RemoteSharedNotesDataSource

    @Binds
    @Singleton
    abstract fun bindUserDirectoryDataSource(impl: FirestoreUserDirectory): UserDirectoryDataSource

    @Binds
    @Singleton
    abstract fun bindSyncScheduler(impl: WorkManagerSyncScheduler): SyncScheduler

    @Binds
    @Singleton
    abstract fun bindFolderRepository(impl: FolderRepositoryImpl): FolderRepository

    @Binds
    @Singleton
    abstract fun bindTagRepository(impl: TagRepositoryImpl): TagRepository

    @Binds
    @Singleton
    abstract fun bindSharedNotesGateway(impl: SharedNotesGatewayImpl): SharedNotesGateway

    @Binds
    @Singleton
    abstract fun bindDriveAuthManager(impl: PlayServicesDriveAuthManager): DriveAuthManager

    @Binds
    @Singleton
    abstract fun bindNoteImagesRepository(impl: NoteImagesRepositoryImpl): NoteImagesRepository

    @Binds
    @Singleton
    abstract fun bindImageWorkScheduler(impl: WorkManagerImageWorkScheduler): ImageWorkScheduler

    @Binds
    @Singleton
    abstract fun bindDriveFolderCache(impl: DataStoreDriveFolderCache): DriveFolderCache

    @Binds
    @Singleton
    abstract fun bindImageUploadNotifier(impl: DefaultImageUploadNotifier): ImageUploadNotifier

    @Binds
    @Singleton
    abstract fun bindLinkPreviewRepository(impl: LinkPreviewRepositoryImpl): LinkPreviewRepository

    @Binds
    @Singleton
    abstract fun bindShareContactsRepository(impl: ShareContactsRepositoryImpl): ShareContactsRepository

    companion object {
        @Provides
        @Singleton
        fun provideAuthRepository(): AuthRepository = FakeAuth
    }
}

object FakeAuth : AuthRepository {
    private val user = MutableStateFlow<UserId?>(null)
    private val profile = MutableStateFlow<UserProfile?>(null)

    override val currentUser: StateFlow<UserId?> = user.asStateFlow()

    override val currentProfile: StateFlow<UserProfile?> = profile.asStateFlow()

    override suspend fun signIn(): Result<UserId> =
        user.value?.let { Result.success(it) } ?: Result.failure(IllegalStateException("FakeAuth: no test user set"))

    override suspend fun signOut() {
        reset()
    }

    fun signInAs(who: UserProfile) {
        profile.value = who
        user.value = who.id
    }

    fun reset() {
        user.value = null
        profile.value = null
    }
}
