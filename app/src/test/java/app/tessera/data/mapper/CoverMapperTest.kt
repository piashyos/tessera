package app.tessera.data.mapper

import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.remote.RemoteNote
import app.tessera.data.remote.RemoteNoteCover
import app.tessera.data.remote.RemoteSharedNote
import app.tessera.domain.model.Note
import app.tessera.domain.model.NoteCover
import app.tessera.domain.model.NoteId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class CoverMapperTest {
    private val noteMapper = NoteMapper()
    private val sharedMapper = SharedNoteMapper()

    private val cover =
        NoteCover(
            photoId = "p1",
            imageUrl = "https://images.unsplash.com/photo-1?ixid=abc&w=1080",
            color = "#112233",
            authorName = "Ann",
            authorUrl = "https://unsplash.com/@ann",
        )

    private val remoteCover =
        RemoteNoteCover(
            photoId = cover.photoId,
            imageUrl = cover.imageUrl,
            color = cover.color,
            authorName = cover.authorName,
            authorUrl = cover.authorUrl,
        )

    private fun entity() =
        NoteEntity(
            id = "n1",
            title = "T",
            content = "Body",
            isPinned = false,
            createdAt = 1L,
            updatedAt = 2L,
            deletedAt = null,
            syncedAt = null,
            ownerId = "u1",
        )

    private fun note(cover: NoteCover?) =
        Note(
            id = NoteId("n1"),
            title = "T",
            content = "Body",
            tags = emptyList(),
            isPinned = false,
            createdAt = 1L,
            updatedAt = 2L,
            deletedAt = null,
            syncedAt = null,
            ownerId = null,
            cover = cover,
        )

    @Test
    fun `domain note with cover round-trips through the entity`() {
        val entity = noteMapper.toEntity(note(cover))

        assertEquals(cover, noteMapper.toDomain(entity, emptyList()).cover)
    }

    @Test
    fun `domain note without cover gives null entity columns and null cover back`() {
        val entity = noteMapper.toEntity(note(null))

        assertNull(entity.coverPhotoId)
        assertNull(entity.coverImageUrl)
        assertNull(entity.coverColor)
        assertNull(entity.coverAuthorName)
        assertNull(entity.coverAuthorUrl)
        assertNull(noteMapper.toDomain(entity, emptyList()).cover)
    }

    @Test
    fun `cover with a null color survives`() {
        val withoutColor = cover.copy(color = null)

        val back = noteMapper.toDomain(noteMapper.toEntity(note(withoutColor)), emptyList()).cover

        assertEquals(withoutColor, back)
    }

    @Test
    fun `entity with an empty photoId or imageUrl reads as no cover`() {
        val full = noteMapper.toEntity(note(cover))

        assertNull(noteMapper.toDomain(full.copy(coverPhotoId = ""), emptyList()).cover)
        assertNull(noteMapper.toDomain(full.copy(coverImageUrl = ""), emptyList()).cover)
        assertNull(noteMapper.toDomain(full.copy(coverPhotoId = null), emptyList()).cover)
        assertNull(noteMapper.toDomain(full.copy(coverImageUrl = null), emptyList()).cover)
    }

    @Test
    fun `private note carries the cover to remote and back`() {
        val entity = noteMapper.toEntity(note(cover)).copy(ownerId = "u1")

        val remote = noteMapper.toRemote(entity, emptyList())
        val rebuilt = noteMapper.toEntity(remote, ownerId = "u1", syncedAt = null)

        assertEquals(remoteCover, remote.cover)
        assertEquals(entity.copy(syncedAt = null), rebuilt)
    }

    @Test
    fun `private note without cover has no remote cover`() {
        assertNull(noteMapper.toRemote(entity(), emptyList()).cover)
        assertNull(noteMapper.toRemote(entity().copy(coverPhotoId = "", coverImageUrl = ""), emptyList()).cover)
    }

    @Test
    fun `shared note carries the cover to remote content and back`() {
        val entity = noteMapper.toEntity(note(cover))

        val remote = sharedMapper.toRemoteContent(entity, emptyList())
        val rebuilt = sharedMapper.toEntity(remote.copy(ownerId = "u1"), myUid = "u1", syncedAt = null)

        assertEquals(remoteCover, remote.cover)
        assertEquals(cover, noteMapper.toDomain(rebuilt, emptyList()).cover)
    }

    @Test
    fun `shared note without cover has no remote cover`() {
        assertNull(sharedMapper.toRemoteContent(entity(), emptyList()).cover)
        assertNull(sharedMapper.toEntity(RemoteSharedNote(id = "s"), "u", null).coverPhotoId)
    }

    @Test
    fun `remote private note with a null cover yields no cover columns`() {
        val entity = noteMapper.toEntity(RemoteNote(id = "n"), ownerId = "u", syncedAt = null)

        assertNull(noteMapper.toDomain(entity, emptyList()).cover)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "http://images.unsplash.com/photo-1",
            "https://images.unsplash.com.evil.com/photo-1",
            "https://images.unsplash.com@evil.com/photo-1",
            "https://evil.com/photo-1",
            "https://unsplash.com/photo-1",
            "https://images.unsplash.com:8443/photo-1",
            "https://user@images.unsplash.com/photo-1",
            "ftp://images.unsplash.com/photo-1",
            "javascript:alert(1)",
            "images.unsplash.com/photo-1",
            "",
        ],
    )
    fun `remote cover with an untrusted image url is dropped in both note kinds`(imageUrl: String) {
        val hostile = remoteCover.copy(imageUrl = imageUrl)

        val privateEntity = noteMapper.toEntity(RemoteNote(id = "n", cover = hostile), ownerId = "u", syncedAt = null)
        val sharedEntity = sharedMapper.toEntity(RemoteSharedNote(id = "n", cover = hostile), "u", null)

        assertNull(noteMapper.toDomain(privateEntity, emptyList()).cover)
        assertNull(noteMapper.toDomain(sharedEntity, emptyList()).cover)
        assertNull(privateEntity.coverImageUrl)
        assertNull(sharedEntity.coverImageUrl)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "http://unsplash.com/@ann",
            "https://unsplash.com.evil.com/@ann",
            "https://unsplash.com@evil.com/@ann",
            "https://evil.com/@ann",
            "https://images.unsplash.com/@ann",
            "intent://unsplash.com/@ann",
            "javascript:alert(1)",
        ],
    )
    fun `remote cover with an untrusted author url keeps the cover and empties the url`(authorUrl: String) {
        val hostile = remoteCover.copy(authorUrl = authorUrl)

        val privateCover =
            noteMapper.toDomain(
                noteMapper.toEntity(RemoteNote(id = "n", cover = hostile), ownerId = "u", syncedAt = null),
                emptyList(),
            ).cover
        val sharedCover =
            noteMapper.toDomain(
                sharedMapper.toEntity(RemoteSharedNote(id = "n", cover = hostile), "u", null),
                emptyList(),
            ).cover

        assertEquals(cover.copy(authorUrl = ""), privateCover)
        assertEquals(cover.copy(authorUrl = ""), sharedCover)
    }

    @ParameterizedTest
    @ValueSource(strings = ["red", "#12", "#1122334", "112233", "#GG2233", ""])
    fun `remote cover with a malformed color keeps the cover and drops the color`(color: String) {
        val hostile = remoteCover.copy(color = color)

        val privateCover =
            noteMapper.toDomain(
                noteMapper.toEntity(RemoteNote(id = "n", cover = hostile), ownerId = "u", syncedAt = null),
                emptyList(),
            ).cover
        val sharedCover =
            noteMapper.toDomain(
                sharedMapper.toEntity(RemoteSharedNote(id = "n", cover = hostile), "u", null),
                emptyList(),
            ).cover

        assertEquals(cover.copy(color = null), privateCover)
        assertEquals(cover.copy(color = null), sharedCover)
    }

    @Test
    fun `remote cover with an empty photoId is dropped`() {
        val entity =
            noteMapper.toEntity(
                RemoteNote(id = "n", cover = remoteCover.copy(photoId = "")),
                ownerId = "u",
                syncedAt = null,
            )

        assertNull(noteMapper.toDomain(entity, emptyList()).cover)
    }
}
