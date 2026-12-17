package app.tessera.data.remote

import app.tessera.data.mapper.JournalEntryMapper
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

@Singleton
class FirestoreJournalClient @Inject constructor(
    private val firestore: FirebaseFirestore,
) : RemoteJournalDataSource {
    private fun journalCollection(uid: String) =
        firestore.collection(USERS).document(uid).collection(JOURNAL)

    private fun parse(document: DocumentSnapshot): RemoteJournalEntry? =
        JournalEntryMapper.fromWire(document.id, document.data)

    override suspend fun fetchAll(uid: String): List<RemoteJournalEntry> =
        journalCollection(uid)
            .get()
            .await()
            .documents
            .mapNotNull(::parse)

    override suspend fun upsertAll(uid: String, entries: List<RemoteJournalEntry>) {
        if (entries.isEmpty()) return
        val collection = journalCollection(uid)
        val batch = firestore.batch()
        entries.forEach { entry ->
            batch.set(collection.document(entry.id), JournalEntryMapper.toWire(entry))
        }
        batch.commit().await()
    }

    override fun observeEntries(uid: String): Flow<List<RemoteJournalEntry>> =
        callbackFlow {
            val registration =
                journalCollection(uid).addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(error)
                        return@addSnapshotListener
                    }
                    trySend(snapshot?.documents?.mapNotNull(::parse).orEmpty())
                }
            awaitClose { registration.remove() }
        }

    override suspend fun deleteOlderTombstones(uid: String, threshold: Long): Int {
        val stale =
            journalCollection(uid)
                .whereLessThan(JournalEntryMapper.FIELD_DELETED_AT, threshold)
                .get()
                .await()
                .documents
        if (stale.isEmpty()) return 0
        val batch = firestore.batch()
        stale.forEach { batch.delete(it.reference) }
        batch.commit().await()
        return stale.size
    }

    private companion object {
        const val USERS = "users"
        const val JOURNAL = "journal"
    }
}
