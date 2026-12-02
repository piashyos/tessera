package app.tessera.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import app.tessera.core.ui.theme.LocalClassicMaterial
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.tessera.R
import app.tessera.domain.model.NoteId
import app.tessera.ui.notes.NotesListViewModel

private const val EmptyDetailRoute = "detailEmpty"

internal fun editorRouteFor(noteId: String, fromDraft: Boolean): String =
    "$EditorRoute/$noteId?$FromDraftArg=$fromDraft"

internal fun noteIdOfEditorRoute(route: String): String =
    route.substringAfter("$EditorRoute/").substringBefore("?")

internal typealias EditorEntryContent =
    @Composable (String, Boolean, () -> Unit, () -> Boolean, (EditorEntryHandle?) -> Unit, Boolean) -> Unit

internal class ListHostActions(
    val openNote: (NoteId, Boolean) -> Unit,
    val createNote: () -> Unit,
    val guardNote: (NoteId, () -> Unit) -> Unit,
    val guardNotes: (Collection<NoteId>, () -> Unit) -> Unit,
    val guardLeave: (() -> Unit) -> Unit,
    val flushNote: (NoteId, () -> Unit) -> Unit = { _, action -> action() },
    val openedNoteId: NoteId? = null,
    val drawerState: DrawerState? = null,
) {
    companion object {
        fun plain(viewModel: NotesListViewModel, scope: CoroutineScope, onOpenEditor: (String, Boolean) -> Unit) =
            ListHostActions(
                openNote = { id, draft -> onOpenEditor(id.value, draft) },
                createNote = { scope.launch { onOpenEditor(viewModel.createNoteDraft().value, true) } },
                guardNote = { _, action -> action() },
                guardNotes = { _, action -> action() },
                guardLeave = { action -> action() },
            )
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun ClassicListDetail(
    createDraft: suspend () -> NoteId,
    onOpenEditor: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    directive: PaneScaffoldDirective? = null,
    listHandlesBack: Boolean = false,
    editorEntry: EditorEntryContent =
        { id, fromDraft, onClose, isActive, onHandle, backEnabled ->
            EditorEntry(
                noteId = id,
                isDraftEntry = fromDraft,
                onClose = onClose,
                isActive = isActive,
                onHandle = onHandle,
                backEnabled = backEnabled,
            )
        },
    listPane: @Composable (ListHostActions) -> Unit,
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<String>(
        scaffoldDirective = directive ?: calculatePaneScaffoldDirective(currentWindowAdaptiveInfo()),
    )
    val scope = rememberCoroutineScope()
    val navLock = remember { Mutex() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val twoPane = navigator.scaffoldDirective.maxHorizontalPartitions > 1
    val handle = remember { arrayOfNulls<EditorEntryHandle>(1) }
    val owner = remember { arrayOfNulls<String>(1) }
    val openKey = navigator.currentDestination?.contentKey
    val openNoteId = openKey?.let { NoteId(noteIdOfEditorRoute(it)) }

    suspend fun closeLocked() {
        if (navigator.currentDestination?.contentKey != null) {
            handle[0]?.close?.invoke()
            navigator.navigateBack()
        }
    }
    suspend fun openedId(): NoteId? =
        navigator.currentDestination?.contentKey?.let { NoteId(noteIdOfEditorRoute(it)) }

    val openDetail: suspend (String) -> Unit = { key ->
        navLock.withLock {
            if (navigator.currentDestination?.contentKey != key) {
                closeLocked()
                navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, key)
            }
        }
    }
    val idle = { navigator.currentDestination?.contentKey == null && !navLock.isLocked }

    val actions = ListHostActions(
        openNote = { id, draft ->
            if (twoPane) scope.launch { openDetail(editorRouteFor(id.value, draft)) } else onOpenEditor(id.value, draft)
        },
        createNote = {
            scope.launch {
                val id = createDraft()
                if (twoPane) openDetail(editorRouteFor(id.value, true)) else onOpenEditor(id.value, true)
            }
        },
        guardNote = { id, action ->
            if (idle()) {
                action()
            } else {
                scope.launch {
                    navLock.withLock {
                        if (id == openedId()) closeLocked()
                        action()
                    }
                }
            }
        },
        guardNotes = { ids, action ->
            if (idle()) {
                action()
            } else {
                scope.launch {
                    navLock.withLock {
                        val open = openedId()
                        if (open != null && open in ids) closeLocked()
                        action()
                    }
                }
            }
        },
        guardLeave = { action ->
            if (idle()) {
                action()
            } else {
                scope.launch {
                    navLock.withLock {
                        closeLocked()
                        action()
                    }
                }
            }
        },
        flushNote = { id, action ->
            if (idle()) {
                action()
            } else {
                scope.launch {
                    navLock.withLock {
                        if (id == openedId()) handle[0]?.flush?.invoke()
                        action()
                    }
                }
            }
        },
        openedNoteId = openNoteId,
        drawerState = drawerState,
    )

    ListDetailPaneScaffold(
        modifier = modifier,
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        listPane = { AnimatedPane { listPane(actions) } },
        detailPane = {
            AnimatedPane {
                Box(Modifier.fillMaxSize()) {
                    DetailPane(
                        contentKey = openKey,
                        onHandle = { entryId, h ->
                            if (h != null) {
                                handle[0] = h
                                owner[0] = entryId
                            } else if (owner[0] == entryId) {
                                handle[0] = null
                                owner[0] = null
                            }
                        },
                        onClose = { scope.launch { navigator.navigateBack() } },
                        isOpen = { navigator.currentDestination?.contentKey == it },
                        backEnabled = !(twoPane && (listHandlesBack || drawerState.currentValue != DrawerValue.Closed)),
                        editorEntry = editorEntry,
                    )
                    if (twoPane) {
                        DrawerScrim(drawerState) { scope.launch { drawerState.close() } }
                    }
                }
            }
        },
    )
}

@Composable
private fun DetailPane(
    contentKey: String?,
    onHandle: (String, EditorEntryHandle?) -> Unit,
    onClose: () -> Unit,
    isOpen: (String) -> Boolean,
    backEnabled: Boolean,
    editorEntry: EditorEntryContent,
) {
    val nested = rememberNavController()
    LaunchedEffect(contentKey) {
        val top = nested.currentBackStackEntry
        val shown = top?.arguments?.getString(NoteIdArg)?.let {
            editorRouteFor(it, top.arguments?.getBoolean(FromDraftArg) ?: false)
        }
        if (shown != contentKey) {
            nested.navigate(contentKey ?: EmptyDetailRoute) {
                popUpTo(nested.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }
    NavHost(
        navController = nested,
        startDestination = EmptyDetailRoute,
        modifier = Modifier.fillMaxSize(),
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(EmptyDetailRoute) { NoNoteSelected() }
        composable(
            route = "$EditorRoute/{$NoteIdArg}?$FromDraftArg={$FromDraftArg}",
            arguments = listOf(
                navArgument(NoteIdArg) { type = NavType.StringType },
                navArgument(FromDraftArg) {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { entry ->
            val id = entry.arguments?.getString(NoteIdArg).orEmpty()
            val fromDraft = entry.arguments?.getBoolean(FromDraftArg) ?: false
            editorEntry(id, fromDraft, onClose, { isOpen(editorRouteFor(id, fromDraft)) }, { h -> onHandle(entry.id, h) }, backEnabled)
        }
    }
}

@Composable
private fun NoNoteSelected() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.editor_no_note_selected),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DrawerScrim(drawerState: DrawerState, onClose: () -> Unit) {
    val open = drawerState.targetValue == DrawerValue.Open
    val alpha by animateFloatAsState(if (open) 1f else 0f, label = "detailScrim")
    if (alpha > 0f || open) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha }
                .background(DrawerDefaults.scrimColor)
                .pointerInput(Unit) { detectTapGestures { onClose() } },
        )
    }
}

@Composable
internal fun NotesListHost(
    plainActions: ListHostActions,
    createDraft: suspend () -> NoteId,
    onOpenEditor: (String, Boolean) -> Unit,
    listHandlesBack: Boolean,
    contentShown: Boolean,
    viewModeName: String?,
    modifier: Modifier = Modifier,
    directive: PaneScaffoldDirective? = null,
    editorEntry: EditorEntryContent? = null,
    pane: @Composable (ListHostActions, LazyListState, LazyGridState) -> Unit,
) {
    val listState = key(contentShown) { rememberSaveable(saver = LazyListState.Saver) { LazyListState() } }
    val gridState = key(contentShown, viewModeName) { rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() } }
    if (LocalClassicMaterial.current) {
        if (editorEntry != null) {
            ClassicListDetail(
                createDraft = createDraft,
                onOpenEditor = onOpenEditor,
                modifier = modifier,
                directive = directive,
                listHandlesBack = listHandlesBack,
                editorEntry = editorEntry,
            ) { actions -> pane(actions, listState, gridState) }
        } else {
            ClassicListDetail(
                createDraft = createDraft,
                onOpenEditor = onOpenEditor,
                modifier = modifier,
                directive = directive,
                listHandlesBack = listHandlesBack,
            ) { actions -> pane(actions, listState, gridState) }
        }
    } else {
        pane(plainActions, listState, gridState)
    }
}
