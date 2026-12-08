package app.tessera.data.remote

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.util.CustomClassMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RemoteNoteCoverWireTest {
    private val cover =
        RemoteNoteCover(
            photoId = "p1",
            imageUrl = "https://images.unsplash.com/photo-1",
            color = null,
            authorName = "Ann",
            authorUrl = "https://unsplash.com/@ann",
        )

    private fun plain(value: Any): Map<String, Any?> =
        (CustomClassMapper.convertToPlainJavaTypes(value) as Map<*, *>).entries.associate { (k, v) -> k as String to v }

    @Test
    fun `private note push carries the cover as a map of all five fields including null`() {
        val fields = RemoteNote(id = "n", cover = cover).contentFields()

        assertEquals(
            mapOf(
                "photoId" to "p1",
                "imageUrl" to "https://images.unsplash.com/photo-1",
                "color" to null,
                "authorName" to "Ann",
                "authorUrl" to "https://unsplash.com/@ann",
            ),
            fields["cover"],
        )
    }

    @Test
    fun `private note push without cover writes null under the cover key`() {
        val fields = RemoteNote(id = "n").contentFields()

        assertTrue(fields.containsKey("cover"))
        assertNull(fields["cover"])
    }

    @Test
    fun `private note push fields match the reflective serialization with and without cover`() {
        for (note in listOf(RemoteNote(id = "n", cover = cover), RemoteNote(id = "n"))) {
            assertEquals(plain(note) - "images", note.contentFields())
        }
    }

    @Test
    fun `cover survives the firestore mapper round trip on both documents`() {
        val restoredPrivate =
            CustomClassMapper.convertToCustomClass(plain(RemoteNote(id = "n", cover = cover)), RemoteNote::class.java, null)
        val restoredShared =
            CustomClassMapper.convertToCustomClass(
                plain(RemoteSharedNote(id = "s", cover = cover)),
                RemoteSharedNote::class.java,
                null,
            )

        assertEquals(cover, restoredPrivate.cover)
        assertEquals(cover, restoredShared.cover)
    }

    @Test
    fun `document without a cover key deserializes to null`() {
        val restored = CustomClassMapper.convertToCustomClass(mapOf("id" to "n"), RemoteSharedNote::class.java, null)

        assertNull(restored.cover)
    }

    @Test
    fun `shared push sends the cover map when there is a cover`() {
        val update = FirestoreSharedNotesClient.contentUpdate(RemoteSharedNote(id = "s", cover = cover))

        assertEquals(cover.toFields(), update["cover"])
    }

    @Test
    fun `shared push deletes the cover field when there is none`() {
        val update = FirestoreSharedNotesClient.contentUpdate(RemoteSharedNote(id = "s"))

        assertEquals(FieldValue.delete(), update["cover"])
    }

    @Test
    fun `shared push still carries the content fields and never membership`() {
        val update = FirestoreSharedNotesClient.contentUpdate(RemoteSharedNote(id = "s", cover = cover))

        assertEquals(
            setOf("title", "content", "tags", "pinned", "archived", "updatedAt", "deletedAt", "cover"),
            update.keys,
        )
    }
}
