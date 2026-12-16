package app.tessera.core.ui.tessera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.ui.editor.InviteUiState
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

internal object SuggestionFixture {
    const val SheetTag = "members_fixture_sheet"
    const val BobPhoto = "android.resource://app.tessera/mipmap/ic_launcher_foreground"

    val me = ShareMember(UserId("me-owner"), "Я", "me@example.com", null, ShareRole.OWNER, 1L)
    val carol = ShareMember(UserId("carol-diaz"), "Carol Diaz", "carol@example.com", null, ShareRole.EDITOR, 2L)
    val dan = ShareMember(UserId("dan-wu"), "Dan Wu", "dan@example.com", null, ShareRole.VIEWER, 3L)

    val bob = ShareContact(UserId("bob-lee"), "Bob Lee", "bob.lee@example.com", BobPhoto, 70L)
    val ivan = ShareContact(UserId("ivan-petrov"), "Иван Петров", "ivan.petrov@example.com", null, 60L)
    val ann = ShareContact(UserId("ann-park"), "Ann Park", "ann@example.com", null, 50L)
    val bella = ShareContact(UserId("bella-ray"), "Bella Ray", "bella@example.com", null, 40L)
    val boris = ShareContact(UserId("boris-orlov"), "Boris Orlov", "boris@example.com", null, 30L)
    val bruno = ShareContact(UserId("bruno-diaz"), "Bruno Diaz", "bruno@example.com", null, 20L)
    val bianca = ShareContact(UserId("bianca-fox"), "Bianca Fox", "bianca@example.com", null, 10L)
    val candidates = listOf(bob, ivan, ann, bella, boris, bruno, bianca)
    val onB = listOf(bob, bella, boris, bruno, bianca)

    var classic by mutableStateOf(false)
    var oneMember by mutableStateOf(false)
    var dark by mutableStateOf(false)
    var palette by mutableStateOf(ThemePalette.WARM)
    var sheetOpen by mutableStateOf(false)
    var generation by mutableIntStateOf(0)

    @Volatile var sheetColor: Int = 0

    val invites = CopyOnWriteArrayList<String>()
    val roleChanges = CopyOnWriteArrayList<String>()
    val removals = CopyOnWriteArrayList<String>()
    val inputChanges = AtomicInteger()
    val sheetDismissals = AtomicInteger()

    val members: List<ShareMember> get() = if (oneMember) listOf(me) else listOf(me, carol, dan)

    fun open(classic: Boolean, oneMember: Boolean, dark: Boolean = false, palette: ThemePalette = ThemePalette.WARM) {
        invites.clear()
        roleChanges.clear()
        removals.clear()
        inputChanges.set(0)
        sheetDismissals.set(0)
        this.classic = classic
        this.oneMember = oneMember
        this.dark = dark
        this.palette = palette
        generation++
        sheetOpen = true
    }

    fun close() {
        sheetOpen = false
    }

    fun emailOf(uid: String): String = candidates.first { it.uid.value == uid }.email

    fun counters(): String =
        "invites=$invites roleChanges=$roleChanges removals=$removals inputChanges=${inputChanges.get()} " +
            "sheetDismissals=${sheetDismissals.get()} sheetOpen=$sheetOpen"
}

@Composable
internal fun SuggestionFixtureScreen() {
    val f = SuggestionFixture
    TesseraTheme(darkTheme = f.dark, dynamicColor = false, palette = f.palette, classic = f.classic) {
        val sheetColor = (if (f.classic) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainer).toArgb()
        SideEffect { f.sheetColor = sheetColor }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (f.sheetOpen) {
                key(f.generation) {
                    MembersSheet(
                        members = f.members,
                        myRole = ShareRole.OWNER,
                        currentUserId = f.me.uid,
                        inviteState = InviteUiState.Idle,
                        onChangeRole = { uid, role -> f.roleChanges += "${uid.value}:$role" },
                        onRemoveMember = { f.removals += it.value },
                        onInvite = { email, _ -> f.invites += email },
                        onInviteInputChanged = { f.inputChanges.incrementAndGet() },
                        onDismiss = {
                            f.sheetDismissals.incrementAndGet()
                            f.sheetOpen = false
                        },
                        modifier = Modifier.testTag(SuggestionFixture.SheetTag),
                        inviteCandidates = f.candidates,
                    )
                }
            }
        }
    }
}
