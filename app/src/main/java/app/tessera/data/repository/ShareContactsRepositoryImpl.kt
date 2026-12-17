package app.tessera.data.repository

import app.tessera.data.local.dao.ShareContactRow
import app.tessera.data.local.dao.SharedMemberDao
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.UserId
import app.tessera.domain.repository.AuthRepository
import app.tessera.domain.repository.ShareContactsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@Singleton
class ShareContactsRepositoryImpl @Inject constructor(
    private val sharedMemberDao: SharedMemberDao,
    private val authRepository: AuthRepository,
) : ShareContactsRepository {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeShareContacts(): Flow<List<ShareContact>> =
        authRepository.currentUser.flatMapLatest { me ->
            if (me == null) {
                flowOf(emptyList())
            } else {
                sharedMemberDao.observeCoParticipants(me.value).map { rows -> rows.toContacts() }
            }
        }
}

private fun ShareContactRow.togetherSince(): Long = maxOf(myJoinedAt, theirJoinedAt)

private fun List<ShareContactRow>.toContacts(): List<ShareContact> =
    groupBy { it.uid }.map { (uid, rows) ->
        val freshest = rows.maxBy { it.togetherSince() }
        ShareContact(
            uid = UserId(uid),
            displayName = freshest.displayName,
            email = freshest.email,
            photoUrl = freshest.photoUrl,
            sharedAt = freshest.togetherSince(),
        )
    }
