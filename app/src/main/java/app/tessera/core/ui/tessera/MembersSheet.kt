package app.tessera.core.ui.tessera

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.tessera.core.ui.tessera.icons.TesseraIcons
import app.tessera.R
import app.tessera.core.ui.components.TesseraInputField
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.accentRoles
import app.tessera.core.ui.theme.colorForUser
import app.tessera.domain.model.ShareContact
import app.tessera.domain.model.ShareMember
import app.tessera.domain.model.ShareRole
import app.tessera.domain.model.UserId
import app.tessera.domain.model.canManageAccess
import app.tessera.domain.model.shareSuggestions
import app.tessera.ui.editor.InviteUiState
import coil.compose.AsyncImage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

object MembersSheetTags {
    const val Root = "members_sheet"
    const val InviteField = "members_invite_field"
    const val InviteButton = "members_invite_button"
    const val InviteFeedback = "members_invite_feedback"
    const val SuggestionCard = "members_suggestion_card"
    const val SuggestionShield = "members_suggestion_shield"
    const val InviteBadge = "members_invite_badge"
    fun memberBadge(uid: String) = "members_member_badge_$uid"
    fun suggestionRow(uid: String) = "members_suggestion_row_$uid"
}

private const val SUGGESTION_SHIELD_MS = 300L
private val SuggestionRowMinHeight = 56.dp
private val SuggestionCardTopMargin = 48.dp

/** Roles that can be assigned to a member from the sheet (owner is implicit and not assignable). */
private val AssignableRoles = listOf(ShareRole.MANAGER, ShareRole.EDITOR, ShareRole.VIEWER)

class MembersSheetPressGate {
    internal var fieldCoords: LayoutCoordinates? = null
    internal var onOutsidePress: (() -> Unit)? = null

    internal fun hitsField(own: LayoutCoordinates?, at: Offset): Boolean {
        val field = fieldCoords
        if (own == null || field == null || !own.isAttached || !field.isAttached) return false
        return own.localBoundingBoxOf(field).contains(at)
    }
}

@Composable
private fun Modifier.observeSheetPresses(gate: MembersSheetPressGate): Modifier {
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { own = it }.pointerInput(gate) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Press) continue
                if (!gate.hitsField(own, event.changes.first().position)) gate.onOutsidePress?.invoke()
            }
        }
    }
}

/**
 * Member-management bottom sheet for a shared note (Phase 4, spec §6.3).
 *
 * Owners/managers see per-member role menus, a remove action, and an invite-by-email field;
 * viewers/editors see a read-only roster. Stateless — invite progress and outcome come in via
 * [inviteState] and all mutations are reported through the callbacks.
 */
@Composable
fun MembersSheet(
    members: List<ShareMember>,
    myRole: ShareRole,
    currentUserId: UserId?,
    inviteState: InviteUiState,
    onChangeRole: (UserId, ShareRole) -> Unit,
    onRemoveMember: (UserId) -> Unit,
    onInvite: (String, ShareRole) -> Unit,
    onInviteInputChanged: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    inviteCandidates: List<ShareContact> = emptyList(),
) {
    val pressGate = remember { MembersSheetPressGate() }
    TesseraBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        header = { Text(stringResource(R.string.members_title)) },
        contentModifier = Modifier.observeSheetPresses(pressGate),
        onHideStarted = { pressGate.onOutsidePress?.invoke() },
    ) {
        MembersSheetContent(
            members = members,
            myRole = myRole,
            currentUserId = currentUserId,
            inviteState = inviteState,
            onChangeRole = onChangeRole,
            onRemoveMember = onRemoveMember,
            onInvite = onInvite,
            onInviteInputChanged = onInviteInputChanged,
            inviteCandidates = inviteCandidates,
            pressGate = pressGate,
        )
    }
}

/**
 * Inner content of [MembersSheet], extracted so screenshot tests can render it without the
 * platform [androidx.compose.material3.ModalBottomSheet] (which doesn't lay out under Robolectric).
 */
@Composable
fun ColumnScope.MembersSheetContent(
    members: List<ShareMember>,
    myRole: ShareRole,
    currentUserId: UserId?,
    inviteState: InviteUiState,
    onChangeRole: (UserId, ShareRole) -> Unit,
    onRemoveMember: (UserId) -> Unit,
    onInvite: (String, ShareRole) -> Unit,
    onInviteInputChanged: () -> Unit,
    inviteCandidates: List<ShareContact> = emptyList(),
    pressGate: MembersSheetPressGate = remember { MembersSheetPressGate() },
) {
    val canManage = myRole.canManageAccess
    val excluded = remember(members, currentUserId) {
        members.mapTo(HashSet<UserId>()) { it.uid }.apply { currentUserId?.let(::add) }
    }
    // Owner first, then by join time — a stable, readable roster order.
    val ordered = remember(members) {
        members.sortedWith(compareBy({ it.role != ShareRole.OWNER }, { it.joinedAt }))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(MembersSheetTags.Root)
            .observeSheetPresses(pressGate),
    ) {
        ordered.forEach { member ->
            MemberRow(
                member = member,
                canManage = canManage && member.role != ShareRole.OWNER && member.uid != currentUserId,
                onChangeRole = { onChangeRole(member.uid, it) },
                onRemove = { onRemoveMember(member.uid) },
                badgeModifier = Modifier.testTag(MembersSheetTags.memberBadge(member.uid.value)),
            )
        }

        if (canManage) {
            InviteSection(
                inviteState = inviteState,
                candidates = inviteCandidates,
                excluded = excluded,
                onInvite = onInvite,
                onInputChanged = onInviteInputChanged,
                pressGate = pressGate,
            )
        }
    }
}

@Composable
private fun MemberRow(
    member: ShareMember,
    canManage: Boolean,
    onChangeRole: (ShareRole) -> Unit,
    onRemove: () -> Unit,
    badgeModifier: Modifier = Modifier,
) {
    val trailing: @Composable () -> Unit = {
        if (member.role == ShareRole.OWNER) {
            RoleBadge(text = stringResource(R.string.members_owner_badge))
        } else if (canManage) {
            MemberRoleMenu(role = member.role, onChangeRole = onChangeRole, onRemove = onRemove, badgeModifier = badgeModifier)
        } else {
            RoleBadge(text = stringResource(roleLabel(member.role)))
        }
    }
    if (LocalClassicMaterial.current) {
        ListItem(
            headlineContent = {
                Text(member.displayName.ifBlank { member.email }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            supportingContent = { Text(member.email, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingContent = { MemberAvatar(member = member, size = 40.dp) },
            trailingContent = trailing,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TesseraSpacing.xxl, vertical = TesseraSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.lg),
    ) {
        MemberAvatar(member = member, size = 36.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = member.displayName.ifBlank { member.email },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = member.email,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@Composable
private fun MemberRoleMenu(
    role: ShareRole,
    onChangeRole: (ShareRole) -> Unit,
    onRemove: () -> Unit,
    badgeModifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        RoleBadge(
            text = stringResource(roleLabel(role)),
            modifier = badgeModifier,
            onClick = { expanded = true },
        )
        TesseraMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            groups = listOf(
                AssignableRoles.map { option ->
                    TesseraMenuItem(
                        text = stringResource(roleLabel(option)),
                        onClick = { if (option != role) onChangeRole(option) },
                    )
                },
                listOf(
                    TesseraMenuItem(
                        text = stringResource(R.string.members_remove),
                        onClick = onRemove,
                        destructive = true,
                    ),
                ),
            ),
        )
    }
}

@Composable
private fun InviteSection(
    inviteState: InviteUiState,
    candidates: List<ShareContact>,
    excluded: Set<UserId>,
    onInvite: (String, ShareRole) -> Unit,
    onInputChanged: () -> Unit,
    pressGate: MembersSheetPressGate,
) {
    var input by remember { mutableStateOf(TextFieldValue("")) }
    var role by remember { mutableStateOf(ShareRole.EDITOR) }
    var roleMenu by remember { mutableStateOf(false) }
    var cardClosed by remember { mutableStateOf(false) }
    var choiceMade by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<InviteAnchor?>(null) }
    var cardBounds by remember { mutableStateOf<IntRect?>(null) }
    var shieldBounds by remember { mutableStateOf<IntRect?>(null) }
    var shownRows by remember { mutableStateOf(emptyList<ShareContact>()) }
    val scope = rememberCoroutineScope()
    val shieldJob = remember { arrayOfNulls<Job>(1) }

    val suggestions = remember(candidates, input.text, excluded) {
        shareSuggestions(candidates, input.text, excluded)
    }
    val cardVisible = !cardClosed && suggestions.isNotEmpty()
    val rows = remember(shownRows, suggestions) { retainLeavingRows(shownRows, suggestions) }
    SideEffect { if (shownRows != rows) shownRows = rows }

    val currentCardVisible by rememberUpdatedState(cardVisible)
    DisposableEffect(pressGate) {
        pressGate.onOutsidePress = { if (currentCardVisible) cardClosed = true }
        onDispose {
            pressGate.onOutsidePress = null
            pressGate.fieldCoords = null
        }
    }

    BackHandler(enabled = cardVisible) { cardClosed = true }
    LaunchedEffect(cardVisible) { if (cardVisible) choiceMade = false }

    fun updateInput(new: TextFieldValue) {
        val textChanged = new.text != input.text
        input = new
        if (textChanged) {
            cardClosed = false
            onInputChanged()
        }
    }

    fun pick(contact: ShareContact) {
        if (choiceMade) return
        choiceMade = true
        shieldBounds = cardBounds
        shieldJob[0]?.cancel()
        shieldJob[0] = scope.launch {
            delay(SUGGESTION_SHIELD_MS)
            shieldBounds = null
        }
        updateInput(TextFieldValue(contact.email, TextRange(contact.email.length)))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TesseraSpacing.xxl, vertical = TesseraSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.members_invite_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned {
                    anchor = InviteAnchor(
                        topInWindow = it.positionInWindow().y.roundToInt(),
                        onScreen = it.positionOnScreen().round(),
                        widthPx = it.size.width,
                    )
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
            ) {
                TesseraInputField(
                    value = input,
                    onValueChange = ::updateInput,
                    placeholder = stringResource(R.string.members_invite_hint),
                    singleLine = true,
                    keyboardType = KeyboardType.Email,
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { pressGate.fieldCoords = it }
                        .testTag(MembersSheetTags.InviteField),
                )
                Box {
                    RoleBadge(
                        text = stringResource(roleLabel(role)),
                        modifier = Modifier.testTag(MembersSheetTags.InviteBadge),
                        onClick = { roleMenu = true },
                    )
                    TesseraMenu(
                        expanded = roleMenu,
                        onDismissRequest = { roleMenu = false },
                        groups = listOf(
                            AssignableRoles.map { option ->
                                TesseraMenuItem(
                                    text = stringResource(roleLabel(option)),
                                    onClick = { role = option },
                                )
                            },
                        ),
                    )
                }
            }
            SuggestionCard(
                expanded = cardVisible,
                anchor = anchor,
                onBounds = { cardBounds = it },
            ) {
                SuggestionRows(
                    rows = rows,
                    liveUids = suggestions.mapTo(HashSet()) { it.uid },
                    frozen = !cardVisible,
                    onGone = { uid -> shownRows = shownRows.filterNot { it.uid == uid } },
                    onPick = ::pick,
                )
            }
            val shield = shieldBounds
            val shieldAnchor = anchor
            if (shield != null && shieldAnchor != null) {
                TapShield(bounds = shield, anchorOnScreen = shieldAnchor.onScreen)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            inviteFeedback(inviteState)?.let { (text, isError) ->
                Text(
                    text = stringResource(text),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(MembersSheetTags.InviteFeedback),
                )
            }
            TextButton(
                onClick = { onInvite(input.text, role) },
                enabled = input.text.isNotBlank() && inviteState != InviteUiState.Loading,
                modifier = Modifier.testTag(MembersSheetTags.InviteButton),
            ) {
                Text(stringResource(R.string.members_invite_action))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class HoldWhenClosedPositionProvider(
    private val delegate: DropdownMenuPopupPositionProvider,
) : DropdownMenuPopupPositionProvider by delegate {
    var holding = false
    private var lastPosition: IntOffset? = null
    private var lastHeight = 0

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val held = lastPosition
        if (holding && held != null) {
            return IntOffset(held.x, held.y + lastHeight - popupContentSize.height)
        }
        return delegate.calculatePosition(anchorBounds, windowSize, layoutDirection, popupContentSize)
            .also {
                lastPosition = it
                lastHeight = popupContentSize.height
            }
    }
}

private data class InviteAnchor(val topInWindow: Int, val onScreen: IntOffset, val widthPx: Int)

private fun retainLeavingRows(previous: List<ShareContact>, current: List<ShareContact>): List<ShareContact> {
    val result = current.toMutableList()
    var insertAt = 0
    previous.forEach { old ->
        val index = result.indexOfFirst { it.uid == old.uid }
        if (index >= 0) {
            insertAt = index + 1
        } else {
            result.add(insertAt, old)
            insertAt++
        }
    }
    return result
}

@Composable
private fun suggestionCardMaxHeight(anchor: InviteAnchor?): Dp {
    val density = LocalDensity.current
    val statusBarBottom = WindowInsets.statusBars.getTop(density)
    if (anchor == null) return Dp.Infinity
    return with(density) {
        val topLimit = maxOf(statusBarBottom, SuggestionCardTopMargin.roundToPx())
        (anchor.topInWindow - topLimit).coerceAtLeast(0).toDp()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SuggestionCard(
    expanded: Boolean,
    anchor: InviteAnchor?,
    onBounds: (IntRect) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val liveMaxHeight = suggestionCardMaxHeight(anchor)
    val heldMaxHeight = remember { arrayOf(liveMaxHeight) }
    if (expanded) heldMaxHeight[0] = liveMaxHeight
    val maxHeight = heldMaxHeight[0]
    val widthModifier = if (anchor != null) {
        Modifier.width(with(density) { anchor.widthPx.toDp() })
    } else {
        Modifier
    }
    val aboveField = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Above)
    val positionProvider = remember(aboveField) { HoldWhenClosedPositionProvider(aboveField) }
    SideEffect { positionProvider.holding = !expanded }
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = {},
        popupPositionProvider = positionProvider,
        properties = PopupProperties(focusable = false, dismissOnClickOutside = false),
    ) {
        DropdownMenuGroup(
            shapes = MenuDefaults.groupShape(0, 1),
            modifier = widthModifier
                .heightIn(max = maxHeight)
                .testTag(MembersSheetTags.SuggestionCard)
                .onGloballyPositioned {
                    onBounds(IntRect(it.positionOnScreen().round(), it.size))
                },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .animateContentSize(TesseraMotion.smoothSpring<IntSize>())
                    .verticalScroll(rememberScrollState()),
                content = content,
            )
        }
    }
}

@Composable
private fun SuggestionRows(
    rows: List<ShareContact>,
    liveUids: Set<UserId>,
    frozen: Boolean,
    onGone: (UserId) -> Unit,
    onPick: (ShareContact) -> Unit,
) {
    val initialUids = remember { rows.mapTo(HashSet()) { it.uid }.apply { retainAll(liveUids) } }
    rows.forEach { contact ->
        key(contact.uid) {
            val live = contact.uid in liveUids
            val state = remember { MutableTransitionState(contact.uid in initialUids) }
            if (!frozen) state.targetState = live
            LaunchedEffect(live) {
                if (!live) {
                    snapshotFlow { state.isIdle && !state.currentState }.first { it }
                    onGone(contact.uid)
                }
            }
            AnimatedVisibility(
                visibleState = state,
                enter = expandVertically(TesseraMotion.smoothSpring()) + fadeIn(TesseraMotion.smoothSpring()),
                exit = shrinkVertically(TesseraMotion.smoothSpring()) + fadeOut(TesseraMotion.smoothSpring()),
            ) {
                SuggestionRow(
                    contact = contact,
                    enabled = !frozen && contact.uid in liveUids,
                    onClick = { onPick(contact) },
                )
            }
        }
    }
    SideEffect { initialUids.clear() }
}

@Composable
private fun SuggestionRow(contact: ShareContact, enabled: Boolean, onClick: () -> Unit) {
    val rowModifier = Modifier
        .testTag(MembersSheetTags.suggestionRow(contact.uid.value))
        .fillMaxWidth()
        .heightIn(min = SuggestionRowMinHeight)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    if (LocalClassicMaterial.current) {
        ListItem(
            headlineContent = { Text(contact.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = contact.secondLine?.let { second ->
                { Text(second, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
            leadingContent = {
                Box(Modifier.clearAndSetSemantics {}) {
                    Avatar(uid = contact.uid, label = contact.label, photoUrl = contact.photoUrl, size = 40.dp)
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = rowModifier,
        )
        return
    }
    Row(
        modifier = rowModifier.padding(horizontal = TesseraSpacing.lg, vertical = TesseraSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.lg),
    ) {
        Box(Modifier.clearAndSetSemantics {}) {
            Avatar(uid = contact.uid, label = contact.label, photoUrl = contact.photoUrl, size = 36.dp)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            contact.secondLine?.let { second ->
                Text(
                    text = second,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TapShield(bounds: IntRect, anchorOnScreen: IntOffset) {
    val density = LocalDensity.current
    val provider = remember(bounds, anchorOnScreen) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ) = IntOffset(
                anchorBounds.left + bounds.left - anchorOnScreen.x,
                anchorBounds.top + bounds.top - anchorOnScreen.y,
            )
        }
    }
    Popup(
        popupPositionProvider = provider,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            clippingEnabled = false,
        ),
    ) {
        Box(
            Modifier
                .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
                .testTag(MembersSheetTags.SuggestionShield)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                },
        )
    }
}

@Composable
private fun RoleBadge(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    if (LocalClassicMaterial.current) {
        if (onClick != null) {
            TextButton(onClick = onClick, modifier = modifier) {
                Text(text)
                Icon(TesseraIcons.CaretDown, contentDescription = null)
            }
        } else {
            Text(text, modifier = modifier)
        }
        return
    }
    Box(
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MemberAvatar(member: ShareMember, size: Dp) {
    Avatar(
        uid = member.uid,
        label = member.displayName.ifBlank { member.email },
        photoUrl = member.photoUrl,
        size = size,
    )
}

@Composable
private fun Avatar(uid: UserId, label: String, photoUrl: String?, size: Dp) {
    val classicRoles = if (LocalClassicMaterial.current) accentRoles(colorForUser(uid)) else null
    val bg = classicRoles?.accent ?: colorForUser(uid)
    Box(
        modifier = Modifier.size(size).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (photoUrl != null) {
            AsyncImage(
                model = photoUrl,
                contentDescription = null,
                modifier = Modifier.size(size).clip(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier.size(size).clip(CircleShape).background(bg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label.trim().firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.labelLarge,
                    color = classicRoles?.onAccent ?: if (bg.luminance() > 0.5f) Color.Black else Color.White,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun roleLabel(role: ShareRole): Int = when (role) {
    ShareRole.OWNER -> R.string.members_role_owner
    ShareRole.MANAGER -> R.string.members_role_manager
    ShareRole.EDITOR -> R.string.members_role_editor
    ShareRole.VIEWER -> R.string.members_role_viewer
}

/** Maps an invite outcome to a (message, isError) pair, or null when there is nothing to show. */
private fun inviteFeedback(state: InviteUiState): Pair<Int, Boolean>? = when (state) {
    InviteUiState.Idle, InviteUiState.Loading -> null
    InviteUiState.Added -> R.string.members_invite_added to false
    InviteUiState.UserNotFound -> R.string.members_invite_not_found to true
    InviteUiState.AlreadyMember -> R.string.members_invite_already to true
    InviteUiState.Error -> R.string.members_invite_error to true
}
