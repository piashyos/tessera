package app.tessera.ui.editor.share

import app.tessera.core.di.AuthModule
import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.domain.repository.AuthRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AuthModule::class])
object FakeAuthRepositoryModule {
    @Provides
    @Singleton
    fun provideAuthRepository(): AuthRepository = FakeAuth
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
