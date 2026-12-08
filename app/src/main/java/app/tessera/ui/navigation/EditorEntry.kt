package app.tessera.ui.navigation

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.hilt.navigation.compose.hiltViewModel
import app.tessera.ui.editor.NoteEditorScreen
import app.tessera.ui.editor.NoteEditorViewModel
import app.tessera.ui.editor.cover.CoverPickerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val LeaveWaitMs = 1500L

internal class EditorEntryHandle(
    val noteId: String,
    val close: suspend () -> Unit,
    val flush: suspend () -> Unit = {},
)

internal suspend fun NoteEditorViewModel.flushAndLeaveBounded(timeoutMs: Long = LeaveWaitMs) {
    withTimeoutOrNull(timeoutMs) { flushAndLeave().join() }
}

internal suspend fun NoteEditorViewModel.flushBounded(timeoutMs: Long = LeaveWaitMs) {
    withTimeoutOrNull(timeoutMs) { flush().join() }
}

@Composable
internal fun EditorEntry(
    noteId: String,
    isDraftEntry: Boolean,
    onClose: () -> Unit,
    isActive: () -> Boolean,
    modifier: Modifier = Modifier,
    onHandle: (EditorEntryHandle?) -> Unit = {},
    backEnabled: Boolean = true,
) {
    val viewModel: NoteEditorViewModel = hiltViewModel()
    val coverPicker: CoverPickerViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val view = LocalView.current
    val currentOnClose by rememberUpdatedState(onClose)
    val currentIsActive by rememberUpdatedState(isActive)
    val currentOnHandle by rememberUpdatedState(onHandle)
    val handOver = remember { arrayOfNulls<() -> Unit>(1) }
    val hideKeyboard: () -> Unit = {
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
    }

    val backAction: () -> Unit = remember(viewModel, view) {
        {
            hideKeyboard()
            viewModel.flushAndLeave()
            currentOnClose()
        }
    }
    val deleteAction: () -> Unit = remember(viewModel, view) {
        {
            hideKeyboard()
            viewModel.delete()
            currentOnClose()
        }
    }
    val leaveAction: () -> Unit = remember(viewModel, view) {
        {
            hideKeyboard()
            viewModel.leave()
        }
    }

    DisposableEffect(viewModel, noteId) {
        currentOnHandle(
            EditorEntryHandle(
                noteId = noteId,
                close = {
                    hideKeyboard()
                    handOver[0]?.invoke()
                    viewModel.flushAndLeaveBounded()
                },
                flush = {
                    handOver[0]?.invoke()
                    viewModel.flushBounded()
                },
            ),
        )
        onDispose { currentOnHandle(null) }
    }

    LaunchedEffect(state.left) {
        if (state.left && currentIsActive()) currentOnClose()
    }
    LaunchedEffect(state.leaving) {
        if (!state.leaving) return@LaunchedEffect
        delay(LeaveWaitMs)
        if (currentIsActive()) currentOnClose()
    }

    BackHandler(enabled = backEnabled) { backAction() }

    NoteEditorScreen(
        modifier = modifier,
        state = state,
        isDraftEntry = isDraftEntry,
        onContentChange = viewModel::onContentChange,
        onFlush = viewModel::flush,
        onAddTag = viewModel::onAddTag,
        onRemoveTag = viewModel::onRemoveTag,
        onTogglePin = viewModel::onTogglePin,
        onBack = backAction,
        onDelete = deleteAction,
        onMakeShared = viewModel::makeShared,
        onManageAccess = viewModel::openMembersSheet,
        onUnshare = viewModel::unshare,
        onLeave = leaveAction,
        onDeleteForAll = deleteAction,
        onInvite = viewModel::invite,
        onChangeRole = viewModel::changeRole,
        onRemoveMember = viewModel::removeMember,
        onInviteInputChanged = viewModel::onInviteInputChanged,
        onDismissMembers = viewModel::dismissMembersSheet,
        onClearShareError = viewModel::clearShareError,
        coverPicker = coverPicker,
        onSetCover = viewModel::onSetCover,
        onRemoveCover = viewModel::onRemoveCover,
        imageSource = viewModel.imageSource,
        linkCardSource = viewModel.linkCardSource,
        onInsertImageUri = viewModel::insertImage,
        insertedImageIds = viewModel.imageInserts,
        consentRequests = viewModel.consentRequests,
        onHandOverReady = { handOver[0] = it },
        backEnabled = backEnabled,
    )
}
