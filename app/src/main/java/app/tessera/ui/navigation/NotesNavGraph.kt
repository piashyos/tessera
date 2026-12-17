package app.tessera.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.tessera.core.ui.tessera.LocalTagAppearances
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.ui.editor.NoteEditorScreen
import app.tessera.ui.editor.NoteEditorViewModel
import app.tessera.ui.notes.NotesListScreen
import app.tessera.ui.notes.NotesListState
import app.tessera.ui.notes.NotesListViewModel
import app.tessera.ui.settings.AppearanceScreen
import app.tessera.ui.settings.SettingsScreen
import app.tessera.ui.settings.SettingsViewModel
import app.tessera.ui.settings.licenses.LicensesScreen
import app.tessera.ui.settings.licenses.rememberLicenses
import app.tessera.ui.update.AppUpdateViewModel
import app.tessera.ui.update.OnEnter
import app.tessera.ui.update.OnForeground
import app.tessera.ui.update.ProvideAppUpdate
import kotlinx.coroutines.launch

private const val NotesListRoute = "notesList"
internal const val EditorRoute = "editor"
private const val SettingsRoute = "settings"
private const val JournalRoute = "journal"
private const val AppearanceRoute = "settings/appearance"
private const val LicensesRoute = "settings/licenses"
internal const val NoteIdArg = "noteId"
internal const val FromDraftArg = "fromDraft"

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NotesNavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val tagStyles by hiltViewModel<TagAppearanceViewModel>().styles.collectAsState()
    val updateViewModel = hiltViewModel<AppUpdateViewModel>()
    OnForeground(updateViewModel::refresh)
    val style = transitionStyleFor(LocalClassicMaterial.current)
    val slidePx = with(LocalDensity.current) { 30.dp.roundToPx() }
    SharedTransitionLayout(modifier = modifier) {
        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
            LocalTagAppearances provides tagStyles,
        ) {
            ProvideAppUpdate(updateViewModel) {
            NavHost(
                navController = navController,
                startDestination = NotesListRoute,
                enterTransition = {
                    if (style == TransitionStyle.SharedAxisX) SharedAxisTransitions.enter(slidePx) else TesseraTransitions.enter()
                },
                exitTransition = {
                    if (style == TransitionStyle.SharedAxisX) SharedAxisTransitions.exit(slidePx) else TesseraTransitions.exit()
                },
                popEnterTransition = {
                    if (style == TransitionStyle.SharedAxisX) SharedAxisTransitions.popEnter(slidePx) else TesseraTransitions.popEnter()
                },
                popExitTransition = {
                    if (style == TransitionStyle.SharedAxisX) SharedAxisTransitions.popExit(slidePx) else TesseraTransitions.popExit()
                },
            ) {
                notesListDestination(
                    navController = navController,
                    onOpenEditor = { noteId, fromDraft ->
                        navController.navigate("$EditorRoute/$noteId?$FromDraftArg=$fromDraft")
                    },
                    onOpenSettings = {
                        navController.navigate(SettingsRoute)
                    },
                    onOpenJournal = {
                        navController.navigate(JournalRoute)
                    },
                )
                journalDestination(navController)
                settingsDestination(navController, onEnter = updateViewModel::refresh)
                appearanceDestination(navController)
                licensesDestination(navController)
                editorDestination(navController)
            }
            }
        }
    }
}

private fun NavGraphBuilder.notesListDestination(
    navController: NavHostController,
    onOpenEditor: (String, Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenJournal: () -> Unit,
) {
    composable(route = NotesListRoute) { entry ->
        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
          ScreenMotionWrapper(navController = navController, entry = entry, animatedVisibilityScope = this) {
            val viewModel: NotesListViewModel = hiltViewModel()
            val state by viewModel.state.collectAsState()
            val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val context = androidx.compose.ui.platform.LocalContext.current

            androidx.compose.runtime.LaunchedEffect(viewModel, snackbarHostState) {
                viewModel.events.collect { event ->
                    when (event) {
                        is app.tessera.ui.notes.NotesListEvent.ShowSnackbar ->
                            snackbarHostState.showSnackbar(context.getString(event.messageRes))
                    }
                }
            }

            NotesListHost(
                plainActions = ListHostActions.plain(viewModel, scope, onOpenEditor),
                createDraft = viewModel::createNoteDraft,
                onOpenEditor = onOpenEditor,
                listHandlesBack = state.searchExpanded || (state as? NotesListState.Content)?.selectionMode == true,
                contentShown = state is NotesListState.Content,
                viewModeName = (state as? NotesListState.Content)?.viewMode?.name,
            ) { host, listState, gridState ->
                NotesListPane(viewModel, state, snackbarHostState, host, onOpenSettings, onOpenJournal, listState, gridState)
            }
          }
        }
    }
}

@Composable
private fun NotesListPane(
    viewModel: NotesListViewModel,
    state: NotesListState,
    snackbarHostState: androidx.compose.material3.SnackbarHostState,
    host: ListHostActions,
    onOpenSettings: () -> Unit,
    onOpenJournal: () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
) {
    val selectionIds = (state as? NotesListState.Content)?.selection.orEmpty()
    val currentFolder = state.selectedFolderId
    NotesListScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onQueryChange = viewModel::onQueryChange,
        onTagToggle = viewModel::onTagToggle,
        onToggleViewMode = viewModel::onToggleViewMode,
        onCreateNote = host.createNote,
        onNoteClick = { noteId -> host.openNote(noteId, false) },
        onTogglePin = { id -> host.flushNote(id) { viewModel.togglePin(id) } },
        onDeleteNote = { note -> host.guardNote(note.id) { viewModel.deleteNote(note.id) } },
        onPermanentlyDelete = { note -> host.guardNote(note.id) { viewModel.permanentlyDeleteNote(note.id) } },
        onRestoreNote = { id -> host.guardNote(id) { viewModel.restoreNote(id) } },
        onUndoDelete = viewModel::restoreNote,
        onOpenSettings = { host.guardLeave(onOpenSettings) },
        onOpenJournal = { host.guardLeave(onOpenJournal) },
        onSelectFolder = { id -> if (id == currentFolder) viewModel.selectFolder(id) else host.guardLeave { viewModel.selectFolder(id) } },
        onCreateFolder = viewModel::createFolder,
        onUpdateFolder = viewModel::updateFolder,
        onSetTagAppearance = viewModel::setTagAppearance,
        onDeleteFolder = { id -> host.guardLeave { viewModel.deleteFolder(id) } },
        onMoveNoteToFolder = { id, folder -> host.guardNote(id) { viewModel.moveNoteToFolder(id, folder) } },
        onEnterSelectionMode = viewModel::enterSelectionMode,
        onExitSelectionMode = viewModel::exitSelectionMode,
        onToggleSelection = viewModel::onSelectionToggle,
        onToggleSelectAll = viewModel::toggleSelectAll,
        onDeleteSelected = {
            val ids = selectionIds.toList()
            if (host.openedNoteId != null && host.openedNoteId in selectionIds) {
                host.guardNotes(selectionIds) { viewModel.deleteSelected() }
                ids
            } else {
                viewModel.deleteSelected()
            }
        },
        onPermanentlyDeleteSelected = { host.guardNotes(selectionIds) { viewModel.permanentlyDeleteSelected() } },
        onMoveSelectedToFolder = { folder -> host.guardNotes(selectionIds) { viewModel.moveSelectedToFolder(folder) } },
        onRestoreNotes = { ids -> host.guardNotes(ids) { viewModel.restoreNotes(ids) } },
        onExpandSearch = viewModel::expandSearch,
        onCollapseSearch = viewModel::collapseSearch,
        onSetSearchFolder = viewModel::setSearchFolder,
        onSetDatePeriod = viewModel::setDatePeriod,
        onSetTagFilter = viewModel::setSingleTagFilter,
        onAddRecentSearch = viewModel::addRecentSearch,
        onRemoveRecentSearch = viewModel::removeRecentSearch,
        onClearRecentSearches = viewModel::clearRecentSearches,
        onCreateSubfolder = viewModel::createSubfolder,
        onReorderFolder = viewModel::reorderFolder,
        onDuplicateNote = viewModel::duplicateNote,
        onArchiveNote = { id, archived -> host.guardNote(id) { viewModel.archiveNote(id, archived) } },
        onAddTagToNote = { id, tag -> host.flushNote(id) { viewModel.addTagToNote(id, tag) } },
        onShowArchive = { host.guardLeave(viewModel::showArchivedNotes) },
        onShowTrash = { host.guardLeave(viewModel::showTrashNotes) },
        onShowShared = { host.guardLeave(viewModel::showSharedNotes) },
        onShowPinned = { host.guardLeave(viewModel::showPinnedNotes) },
        onShowAllNotes = { host.guardLeave(viewModel::showAllNotes) },
        onMakeShared = viewModel::shareNote,
        openedNoteId = host.openedNoteId,
        listState = listState,
        gridState = gridState,
        drawerState = host.drawerState ?: androidx.compose.material3.rememberDrawerState(androidx.compose.material3.DrawerValue.Closed),
    )
}

private fun NavGraphBuilder.journalDestination(navController: NavHostController) {
    composable(route = JournalRoute) {
        app.tessera.ui.journal.JournalRoute(onBack = { navController.popBackStack() })
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private fun NavGraphBuilder.settingsDestination(navController: NavHostController, onEnter: () -> Unit) {
    composable(route = SettingsRoute) {
        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
            OnEnter(onEnter)
            val viewModel: SettingsViewModel = hiltViewModel()
            val state by viewModel.state.collectAsState()

            SettingsScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onSignIn = viewModel::onSignIn,
                onSignOut = viewModel::onSignOut,
                onConfirmMove = viewModel::onConfirmMove,
                onDeleteLocal = viewModel::onDeleteLocal,
                onDismissDialog = viewModel::onDismissDialog,
                onOpenAppearance = { navController.navigate(AppearanceRoute) },
                onOpenLicenses = { navController.navigate(LicensesRoute) },
                onSelectLanguage = viewModel::setLanguage,
                onSetCoverAttributionHidden = viewModel::setCoverAttributionHidden,
                onRetrySync = viewModel::onRetrySync,
                onExport = viewModel::onExport,
                onEmptyTrash = viewModel::onEmptyTrash,
                onMessageShown = viewModel::onMessageShown,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private fun NavGraphBuilder.appearanceDestination(navController: NavHostController) {
    composable(route = AppearanceRoute) { entry ->
        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
            // Same instance as the Settings screen's, so the rows don't flash through the defaults.
            val viewModel: SettingsViewModel =
                hiltViewModel(remember(entry) { navController.getBackStackEntry(SettingsRoute) })
            val state by viewModel.state.collectAsState()

            AppearanceScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onSelectThemeMode = viewModel::setThemeMode,
                onSetClassicMaterial = viewModel::setClassicMaterial,
                onSetDynamicColor = viewModel::setDynamicColor,
                onSelectPalette = viewModel::setThemePalette,
                onSelectStyle = viewModel::setThemeStyle,
                onSetAmoled = viewModel::setAmoled,
                onSetGradientEnabled = viewModel::setGradientEnabled,
                onSetBackgroundMotionEnabled = viewModel::setBackgroundMotionEnabled,
                onSetSerif = viewModel::setSerif,
                onSetCoverGradient = viewModel::setCoverGradient,
                onSetGrainEnabled = viewModel::setGrainEnabled,
                onSetGrainIntensity = viewModel::setGrainIntensity,
                onSetGrainSize = viewModel::setGrainSize,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private fun NavGraphBuilder.licensesDestination(navController: NavHostController) {
    composable(route = LicensesRoute) {
        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
            LicensesScreen(
                licenses = rememberLicenses(),
                onBack = { navController.popBackStack() },
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private fun NavGraphBuilder.editorDestination(navController: NavHostController) {
    composable(
        route = "$EditorRoute/{$NoteIdArg}?$FromDraftArg={$FromDraftArg}",
        arguments = listOf(
            navArgument(NoteIdArg) { type = NavType.StringType },
            navArgument(FromDraftArg) {
                type = NavType.BoolType
                defaultValue = false
            },
        ),
    ) { backStackEntry ->
        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
            EditorEntry(
                noteId = backStackEntry.arguments?.getString(NoteIdArg).orEmpty(),
                isDraftEntry = backStackEntry.arguments?.getBoolean(FromDraftArg) ?: false,
                onClose = { navController.popBackStack() },
                isActive = { navController.currentBackStackEntry?.id == backStackEntry.id },
            )
        }
    }
}
