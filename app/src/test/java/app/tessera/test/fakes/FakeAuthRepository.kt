package app.tessera.test.fakes

import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.domain.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeAuthRepository(initial: UserId? = null) : AuthRepository {
    private val user = MutableStateFlow(initial)
    private val profile = MutableStateFlow(initial?.let { UserProfile(it, null, null, null) })

    override val currentUser: StateFlow<UserId?> = user.asStateFlow()
    override val currentProfile: StateFlow<UserProfile?> = profile.asStateFlow()

    fun setUser(uid: UserId?) {
        user.value = uid
        profile.value = uid?.let { UserProfile(it, null, null, null) }
    }

    override suspend fun signIn(): Result<UserId> = Result.failure(UnsupportedOperationException())

    override suspend fun signOut() = setUser(null)
}
