package app.tessera.ui.editor.share

import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.core.ui.tessera.MembersSheetTags
import app.tessera.core.ui.tessera.TesseraMenuTags
import app.tessera.core.ui.tessera.awaitCardStill
import app.tessera.core.ui.tessera.fieldNode
import app.tessera.core.ui.tessera.fieldText
import app.tessera.core.ui.tessera.focusInviteField
import app.tessera.core.ui.tessera.rowTexts
import app.tessera.core.ui.tessera.shotTo
import app.tessera.core.ui.tessera.suggestFact
import app.tessera.core.ui.tessera.suggestionRows
import app.tessera.core.ui.tessera.tapCenter
import app.tessera.core.ui.tessera.typeKeys
import app.tessera.data.local.dao.SharedMemberDao
import app.tessera.data.local.entity.NoteEntity
import app.tessera.data.local.entity.SharedMemberEntity
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.domain.model.UserProfile
import app.tessera.ui.notes.AppearanceAppTest
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@HiltAndroidTest
class ShareSuggestionsAppTest : AppearanceAppTest() {
    @Inject lateinit var sharedMemberDao: SharedMemberDao

    private var airplaneSet = false

    @Before
    fun seedSharedNotesAndSignIn() {
        assertEquals(
            "adb shell settings put secure show_ime_with_hard_keyboard 1 first",
            "1",
            d.shell("settings get secure show_ime_with_hard_keyboard").trim(),
        )
        runBlocking {
            noteDao.upsertAll(
                listOf(
                    sharedNote(Trip, "План поездки", owner = Me, role = ShareRole.OWNER, at = 3_000L),
                    sharedNote(Shop, "Покупки", owner = Me, role = ShareRole.OWNER, at = 2_000L),
                    sharedNote(Recipes, "Рецепты", owner = Ivan, role = ShareRole.VIEWER, at = 1_000L),
                    sharedNote(Ideas, "Идеи", owner = Ivan, role = ShareRole.EDITOR, at = 500L),
                ),
            )
            sharedMemberDao.upsertAll(
                listOf(
                    member(Trip, Me, MyName, MyEmail, ShareRole.OWNER, 100L),
                    member(Trip, Bob, "Bob Lee", BobEmail, ShareRole.EDITOR, 200L),
                    member(Shop, Me, MyName, MyEmail, ShareRole.OWNER, 300L),
                    member(Recipes, Ivan, "Иван Петров", "ivan.petrov@example.com", ShareRole.OWNER, 50L),
                    member(Recipes, Me, MyName, MyEmail, ShareRole.VIEWER, 60L),
                    member(Recipes, Ann, "Ann Park", AnnEmail, ShareRole.EDITOR, 70L),
                    member(Ideas, Ivan, "Иван Петров", "ivan.petrov@example.com", ShareRole.OWNER, 30L),
                    member(Ideas, Me, MyName, MyEmail, ShareRole.EDITOR, 40L),
                ),
            )
        }
        FakeAuth.signInAs(UserProfile(UserId(Me), MyName, MyEmail, null))
    }

    @After
    fun signOutAndLand() {
        FakeAuth.reset()
        if (airplaneSet) airplane(false)
    }

    @Test
    fun r30_c1_ownSharedNoteSuggestsBobFromTheDeviceAndThePickPutsHisEmail() {
        d.launch()
        assertSeedIntact("R30: after the start")
        openNote(Shop)
        openManageAccess()
        d.focusInviteField("R30")
        d.typeKeys("b")
        d.awaitCardStill("R30: «b»")
        val rows = d.suggestionRows()
        val texts = d.rowTexts(Bob)
        suggestFact("R30", "rows=$rows bob texts=$texts")
        d.shotTo("r30-card")
        assertEquals("R30: «b» in «Покупки» suggests Bob only", listOf(Bob), rows.map { it.first })
        assertTrue("R30: Bob's row reads «Bob Lee» / $BobEmail: $texts", "Bob Lee" in texts && BobEmail in texts)
        d.tapCenter(rows.first().second)
        d.awaitTrue("R30: Bob's email in the field") { d.fieldText() == BobEmail }
        d.shotTo("r30-picked")
        assertSeedIntact("R30: at the end")
    }

    @Test
    fun r33_readerOfSomeoneElsesNoteHasNoManageAccess() = assertNoManageAccess(Recipes, "R33 reader", "r33-reader-menu")

    @Test
    fun r33_editorOfSomeoneElsesNoteHasNoManageAccess() = assertNoManageAccess(Ideas, "R33 editor", "r33-editor-menu")

    private fun assertNoManageAccess(note: String, what: String, shot: String) {
        d.launch()
        assertSeedIntact("$what: after the start")
        openNote(note)
        d.tap(d.await("⋮ of the editor") { d.byTag(UiTestTags.EditorOverflow).firstOrNull() })
        d.await("the note menu") { d.byTag(TesseraMenuTags.Group).firstOrNull() }
        d.settle(600)
        val items = d.nodes().filter { TesseraMenuTags.Group in it.tags && it.text.isNotEmpty() }.map { it.text }
        suggestFact(what, "menu items $items")
        d.shotTo(shot)
        assertTrue("$what: the menu knows the note is shared (it offers «Leave»): $items", s(R.string.editor_leave) in items)
        assertFalse("$what: «Manage access» in the menu: $items", s(R.string.editor_manage_access) in items)
        d.back()
        d.settle(800)
        assertNull("$what: an invite field on the screen", d.fieldNode())
        assertTrue("$what: a members sheet on the screen", d.byTag(MembersSheetTags.Root).isEmpty())
    }

    @Test
    fun r26_offlineTheSuggestionStillComesAndThePickWorks() {
        airplane(true)
        d.launch()
        openNote(Shop)
        openManageAccess()
        d.focusInviteField("R26")
        d.typeKeys("an")
        d.awaitCardStill("R26: «an» offline")
        val rows = d.suggestionRows()
        suggestFact("R26", "offline rows=$rows texts=${d.rowTexts(Ann)}")
        d.shotTo("r26-offline-card")
        assertEquals("R26: «an» offline suggests Ann", listOf(Ann), rows.map { it.first })
        d.tapCenter(rows.first().second)
        d.awaitTrue("R26: Ann's email in the field offline") { d.fieldText() == AnnEmail }
        assertEquals("R26: still offline", "1", d.shell("settings get global airplane_mode_on").trim())
        assertSeedIntact("R26: at the end")
    }

    private fun openNote(id: String) {
        d.tap(d.await("the note card $id", 20_000) { d.card(id)?.takeIf { d.onScreen(it) } })
        d.await("the editor of $id", 30_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        d.settle(1_500)
    }

    private fun openManageAccess() {
        d.tap(d.await("⋮ of the editor") { d.byTag(UiTestTags.EditorOverflow).firstOrNull() })
        d.tap(d.await("«Manage access»") { d.texts(s(R.string.editor_manage_access)).firstOrNull { d.onScreen(it) } })
        d.await("the members sheet", 15_000) { d.byTag(MembersSheetTags.Root).firstOrNull() }
        d.settle(1_000)
    }

    private fun airplane(on: Boolean) {
        d.shell("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")
        airplaneSet = on
        d.awaitTrue("airplane mode ${if (on) "on" else "off"}", 10_000) {
            d.shell("settings get global airplane_mode_on").trim() == if (on) "1" else "0"
        }
    }

    private fun assertSeedIntact(what: String) = runBlocking {
        val notes = listOf(Trip, Shop, Recipes, Ideas).associateWith { noteDao.getById(it)?.title }
        val tripMembers = sharedMemberDao.getForNote(Trip).map { it.uid }
        val recipeMembers = sharedMemberDao.getForNote(Recipes).map { it.uid }
        suggestFact("seed", "$what: notes=$notes trip=$tripMembers recipes=$recipeMembers")
        assertTrue("$what: a seeded note is gone: $notes", notes.values.all { it != null })
        assertTrue("$what: Bob left «План поездки»: $tripMembers", Bob in tripMembers && Me in tripMembers)
        assertTrue("$what: «Рецепты» lost members: $recipeMembers", recipeMembers.containsAll(listOf(Ivan, Me, Ann)))
    }

    private fun sharedNote(id: String, title: String, owner: String, role: ShareRole, at: Long) = NoteEntity(
        id = id,
        title = title,
        content = "Body of $title",
        isPinned = false,
        createdAt = at,
        updatedAt = at,
        deletedAt = null,
        syncedAt = at,
        ownerId = owner,
        shareState = NoteEntity.SHARE_STATE_SHARED,
        myRole = role.name,
    )

    private fun member(noteId: String, uid: String, name: String, email: String, role: ShareRole, joinedAt: Long) =
        SharedMemberEntity(noteId = noteId, uid = uid, displayName = name, email = email, photoUrl = null, role = role.name, joinedAt = joinedAt)

    private companion object {
        const val Me = "qa-me"
        const val Bob = "bob-lee"
        const val Ivan = "ivan-petrov"
        const val Ann = "ann-park"
        const val MyName = "QA Me"
        const val MyEmail = "me@example.com"
        const val BobEmail = "bob.lee@example.com"
        const val AnnEmail = "ann@example.com"
        const val Trip = "qa-trip"
        const val Shop = "qa-shop"
        const val Recipes = "qa-recipes"
        const val Ideas = "qa-ideas"
    }
}
