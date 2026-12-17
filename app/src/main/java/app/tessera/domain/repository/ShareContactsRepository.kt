package app.tessera.domain.repository

import app.tessera.domain.model.ShareContact
import kotlinx.coroutines.flow.Flow

interface ShareContactsRepository {
    fun observeShareContacts(): Flow<List<ShareContact>>
}
