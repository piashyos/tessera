package app.tessera.data.repository

import app.tessera.domain.model.ShareContact
import app.tessera.domain.repository.ShareContactsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeShareContactsRepository(
    initial: List<ShareContact> = emptyList(),
) : ShareContactsRepository {
    val contacts = MutableStateFlow(initial)

    override fun observeShareContacts(): Flow<List<ShareContact>> = contacts
}
