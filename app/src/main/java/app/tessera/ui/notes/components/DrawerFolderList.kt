package app.tessera.ui.notes.components

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.zIndex
import app.tessera.R
import app.tessera.core.ui.tessera.EntityIconView
import app.tessera.core.ui.tessera.TesseraDrawerItem
import app.tessera.core.ui.tessera.TesseraDrawerItemTags
import app.tessera.core.ui.tessera.chipColors
import app.tessera.core.ui.tessera.parseEntityIcon
import app.tessera.core.ui.theme.AccentColor
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraElevation
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.theme.tesseraShadow
import app.tessera.domain.model.Folder
import app.tessera.domain.model.FolderId
import app.tessera.domain.model.FolderPlacement
import app.tessera.domain.model.FolderTreeNode
import app.tessera.domain.model.withPlacement
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val LiftScale = 0.03f
private val LiftElevation = TesseraElevation.Level3
private val FolderPillShape = RoundedCornerShape(24.dp)
private val AutoScrollEdge = 72.dp
private val AutoScrollMaxSpeed = 720.dp

private enum class DragPhase { Idle, Dragging, Settling }

private class HeldPlacement(val placement: FolderPlacement, val tick: Int)

@Stable
private class FolderDragController(private val scope: CoroutineScope) {
  var tree: List<FolderTreeNode> = emptyList()
  var gap: Int = 0
  var tick: Int = 0
  var onReorder: (FolderPlacement) -> Unit = {}

  val heights = mutableStateMapOf<FolderId, Int>()
  var phase by mutableStateOf(DragPhase.Idle)
  var draggedId by mutableStateOf<FolderId?>(null)
  var held by mutableStateOf<HeldPlacement?>(null)
  var startTop by mutableFloatStateOf(0f)
  var delta by mutableFloatStateOf(0f)
  val settle = Animatable(0f)
  val lift = Animatable(0f)

  private fun pitch(id: FolderId): Float = ((heights[id] ?: 0) + gap).toFloat()

  private fun pitches(): Map<FolderId, Float> = folderRowIds(tree).associateWith { pitch(it) }

  fun topOf(of: List<FolderTreeNode>, id: FolderId): Float = folderRowTop(of, id, pitches())

  fun blockPitch(id: FolderId): Float = folderBlockIds(tree, id).map { pitch(it) }.sum()

  private fun totalPitch(): Float = folderRowIds(tree).map { pitch(it) }.sum()

  fun desiredTop(): Float {
    val id = draggedId ?: return 0f
    return (startTop + delta).coerceIn(0f, maxTop(id))
  }

  fun maxTop(id: FolderId): Float = max(0f, totalPitch() - blockPitch(id))

  fun blockTop(): Float =
    when (phase) {
      DragPhase.Dragging -> desiredTop()
      DragPhase.Settling -> settle.value
      DragPhase.Idle -> 0f
    }

  fun slot(): FolderPlacement? {
    val id = draggedId ?: return null
    return nearestFolderSlot(tree, id, pitches(), desiredTop() + blockPitch(id) / 2f)
  }

  fun heldPlacement(): FolderPlacement? = held?.takeIf { tick <= it.tick }?.placement

  fun preview(): List<FolderTreeNode> {
    val placement = when (phase) {
      DragPhase.Dragging -> slot()
      DragPhase.Settling -> heldPlacement()
      DragPhase.Idle -> null
    }
    return placement?.let { tree.withPlacement(it) } ?: tree
  }

  fun begin(id: FolderId): Boolean {
    if (phase != DragPhase.Idle) return false
    if (currentFolderPlacement(tree, id) == null) return false
    startTop = topOf(tree, id)
    delta = 0f
    held = null
    draggedId = id
    phase = DragPhase.Dragging
    scope.launch { lift.animateTo(1f, TesseraMotion.snappySpring()) }
    return true
  }

  fun drag(dy: Float) {
    if (phase == DragPhase.Dragging) delta += dy
  }

  fun end() {
    if (phase != DragPhase.Dragging) return
    val id = draggedId ?: return
    val slot = slot()
    val top = desiredTop()
    if (slot != null && slot != currentFolderPlacement(tree, id)) {
      held = HeldPlacement(slot, tick)
      onReorder(slot)
    }
    settleFrom(top)
  }

  fun cancel() {
    if (phase != DragPhase.Dragging) return
    held = null
    settleFrom(desiredTop())
  }

  fun dropIfGone() {
    val id = draggedId ?: return
    if (currentFolderPlacement(tree, id) != null) return
    if (phase == DragPhase.Dragging) held = null
    scope.launch { lift.snapTo(0f) }
    reset()
  }

  fun reset() {
    phase = DragPhase.Idle
    draggedId = null
    held = null
    delta = 0f
  }

  private fun settleFrom(top: Float) {
    scope.launch {
      settle.snapTo(top)
      if (phase == DragPhase.Dragging) phase = DragPhase.Settling
    }
  }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ColumnScope.DrawerFolderList(
  folderTree: List<FolderTreeNode>,
  selectedFolderId: FolderId?,
  reorderTick: Int,
  onFolderSelect: (FolderId) -> Unit,
  onEditFolder: (FolderId) -> Unit,
  onCreateSubfolder: (FolderId) -> Unit,
  onDeleteFolder: (FolderId) -> Unit,
  onReorderFolder: (FolderPlacement) -> Unit,
  drawerOpen: Boolean = true,
  scrollState: ScrollState? = null,
  interactionSourceFor: @Composable (FolderId) -> MutableInteractionSource = { remember { MutableInteractionSource() } },
  moreInteractionSourceFor: @Composable (FolderId) -> MutableInteractionSource = { remember { MutableInteractionSource() } },
) {
  val scope = rememberCoroutineScope()
  val controller = remember { FolderDragController(scope) }
  val classic = LocalClassicMaterial.current
  val density = LocalDensity.current
  controller.tree = folderTree
  controller.tick = reorderTick
  controller.onReorder = onReorderFolder
  controller.gap = if (classic) 0 else with(density) { TesseraSpacing.xs.roundToPx() }

  LaunchedEffect(folderTree) { controller.dropIfGone() }
  LaunchedEffect(drawerOpen) { if (!drawerOpen) controller.cancel() }

  var listTop by remember { mutableFloatStateOf(0f) }
  val edgePx = with(density) { AutoScrollEdge.toPx() }
  val maxSpeedPx = with(density) { AutoScrollMaxSpeed.toPx() }
  val dragging = controller.phase == DragPhase.Dragging

  val touchSlop = LocalViewConfiguration.current.touchSlop

  LaunchedEffect(dragging, scrollState) {
    if (!dragging || scrollState == null) return@LaunchedEffect
    fun edges(id: FolderId): Pair<Float, Float> {
      val viewport = scrollState.viewportSize.toFloat()
      val top = listTop + controller.blockTop() - scrollState.value
      val block = controller.blockPitch(id) - controller.gap
      val span = if (block <= viewport - 2 * edgePx) block else (controller.heights[id] ?: 0).toFloat()
      return top to top + span
    }
    val liftedAt = controller.draggedId?.let(::edges) ?: return@LaunchedEffect
    fun depth(): Float {
      val id = controller.draggedId ?: return 0f
      val viewport = scrollState.viewportSize.toFloat()
      if (viewport <= 0f) return 0f
      val (top, bottom) = edges(id)
      val placed = controller.desiredTop()
      val atEnd = placed >= controller.maxTop(id) || !scrollState.canScrollForward
      val atStart = placed <= 0f || !scrollState.canScrollBackward
      val bottomLine = max(viewport - edgePx, liftedAt.second + touchSlop)
      val topLine = min(edgePx, liftedAt.first - touchSlop)
      val down = if (atEnd) 0f else ((bottom - bottomLine) / edgePx).coerceIn(0f, 1f)
      val up = if (atStart) 0f else ((topLine - top) / edgePx).coerceIn(0f, 1f)
      return if (down >= up) down else -up
    }
    snapshotFlow { depth() != 0f }.collectLatest { active ->
      if (!active) return@collectLatest
      var last = withFrameNanos { it }
      while (controller.phase == DragPhase.Dragging) {
        val now = withFrameNanos { it }
        val seconds = (now - last) / 1_000_000_000f
        last = now
        val depth = depth()
        val id = controller.draggedId ?: break
        if (depth != 0f) {
          val placed = controller.desiredTop()
          val step = (depth * maxSpeedPx * seconds).coerceIn(-placed, controller.maxTop(id) - placed)
          controller.drag(scrollState.scrollBy(step))
        }
      }
    }
  }

  val phase = controller.phase
  val draggedId = controller.draggedId
  val preview = controller.preview()
  val heldActive = controller.heldPlacement() != null
  val blockIds = if (draggedId != null) folderBlockIds(controller.tree, draggedId) else emptyList()
  val targetTop = if (draggedId != null) controller.topOf(preview, draggedId) else 0f

  LaunchedEffect(phase, targetTop, heldActive) {
    if (phase == DragPhase.Settling) {
      coroutineScope {
        launch { controller.settle.animateTo(targetTop, TesseraMotion.snappySpring()) }
        controller.lift.animateTo(0f, TesseraMotion.snappySpring())
      }
      if (!heldActive) controller.reset()
    }
  }

  if (folderTree.isEmpty()) return

  val gapDp = if (classic) 0.dp else TesseraSpacing.xs
  val moveUpLabel = stringResource(R.string.folders_move_up)
  val moveDownLabel = stringResource(R.string.folders_move_down)
  val haptic = LocalHapticFeedback.current
  val flat = buildList<Pair<Folder, Folder?>> {
    preview.forEach { node ->
      add(node.folder to null)
      node.children.forEach { add(it to node.folder) }
    }
  }
  val boundsTransform = remember { BoundsTransform { _, _ -> TesseraMotion.smoothSpring() } }

  LookaheadScope {
    val lookaheadScope = this
    Column(
      modifier = Modifier.fillMaxWidth().onGloballyPositioned { listTop = it.positionInParent().y },
      verticalArrangement = Arrangement.spacedBy(gapDp),
    ) {
      flat.forEach { (folder, parent) ->
        key(folder.id) {
          val id = folder.id
          val member = id in blockIds && phase != DragPhase.Idle
          val interactionSource = interactionSourceFor(folder.id)
          val cancelPress = rememberPressCanceller(interactionSource)
          val moreSource = moreInteractionSourceFor(folder.id)
          val cancelMorePress = rememberPressCanceller(moreSource)
          val lift = controller.lift.value
          // A subfolder without a colour of its own takes its parent's.
          val effectiveColor = if (parent == null) folder.color else folder.color ?: parent.color
          val up = adjacentFolderSlot(controller.tree, id, up = true)
          val down = adjacentFolderSlot(controller.tree, id, up = false)
          val rowModifier = Modifier
            .then(if (member) Modifier.zIndex(1f) else Modifier)
            .semantics {
              customActions = listOfNotNull(
                up?.let { slot -> CustomAccessibilityAction(moveUpLabel) { onReorderFolder(slot); true } },
                down?.let { slot -> CustomAccessibilityAction(moveDownLabel) { onReorderFolder(slot); true } },
              )
            }
            .then(
              if (member) Modifier else Modifier.animateBounds(lookaheadScope, boundsTransform = boundsTransform),
            )
            .onSizeChanged { controller.heights[id] = it.height }
            .folderLongPressDrag(
              key = id,
              onStart = {
                val started = controller.begin(id)
                if (started) {
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  cancelPress()
                  cancelMorePress()
                }
                started
              },
              onDrag = controller::drag,
              onEnd = controller::end,
              onCancel = controller::cancel,
            )
          val pillModifier = if (member) {
            val blockOffset = blockIds.takeWhile { it != id }.sumOf { controller.heights[it] ?: 0 } +
              controller.gap * blockIds.takeWhile { it != id }.size
            val extent = blockIds.sumOf { controller.heights[it] ?: 0 } + controller.gap * (blockIds.size - 1)
            val rowHeight = (controller.heights[id] ?: 1).coerceAtLeast(1)
            val pivotY = (extent / 2f - blockOffset) / rowHeight
            liftLayer(
              lift = { lift },
              translationY = { controller.blockTop() - targetTop },
              pivotY = pivotY,
              shape = if (classic) CircleShape else FolderPillShape,
            )
          } else {
            Modifier
          }
          val liftColor = MaterialTheme.colorScheme.surfaceContainerHigh.let { it.copy(alpha = it.alpha * lift) }
          DrawerFolderRow(
            folder = folder,
            effectiveColor = effectiveColor,
            selected = selectedFolderId == id,
            indentLevel = if (parent == null) 0 else 1,
            onClick = { onFolderSelect(id) },
            onEdit = { onEditFolder(id) },
            onAddSubfolder = if (parent == null) ({ onCreateSubfolder(id) }) else null,
            onDelete = { onDeleteFolder(id) },
            modifier = rowModifier,
            pillModifier = pillModifier,
            containerColor = if (member) liftColor else null,
            interactionSource = interactionSource,
            moreInteractionSource = moreSource,
          )
        }
      }
    }
  }
}

@Composable
private fun rememberPressCanceller(source: MutableInteractionSource): () -> Unit {
  val lastPress = remember(source) { mutableStateOf<PressInteraction.Press?>(null) }
  LaunchedEffect(source) {
    source.interactions.collect { interaction ->
      when (interaction) {
        is PressInteraction.Press -> lastPress.value = interaction
        is PressInteraction.Release, is PressInteraction.Cancel -> lastPress.value = null
        else -> Unit
      }
    }
  }
  return { lastPress.value?.let { source.tryEmit(PressInteraction.Cancel(it)) } ?: Unit }
}

@Composable
private fun liftLayer(
  lift: () -> Float,
  translationY: () -> Float,
  pivotY: Float,
  shape: androidx.compose.ui.graphics.Shape,
): Modifier =
  Modifier
    .graphicsLayer {
      val l = lift()
      this.translationY = translationY()
      scaleX = 1f + LiftScale * l
      scaleY = 1f + LiftScale * l
      transformOrigin = TransformOrigin(0.5f, pivotY)
    }
    .tesseraShadow({ LiftElevation.dp * lift() }, shape)

@Composable
private fun Modifier.folderLongPressDrag(
  key: Any,
  onStart: () -> Boolean,
  onDrag: (Float) -> Unit,
  onEnd: () -> Unit,
  onCancel: () -> Unit,
): Modifier {
  val start by rememberUpdatedState(onStart)
  val drag by rememberUpdatedState(onDrag)
  val end by rememberUpdatedState(onEnd)
  val cancel by rememberUpdatedState(onCancel)
  return pointerInput(key) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
      val started = start()
      var finished = false
      try {
        while (!finished) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id }
          val dy = change?.positionChangeIgnoreConsumed()?.y ?: 0f
          val cancelled = change == null || (change.changedToUpIgnoreConsumed() && change.isConsumed)
          val up = !cancelled && change != null && change.changedToUpIgnoreConsumed()
          val allUp = event.changes.none { it.pressed }
          event.changes.fastForEach { it.consume() }
          when {
            !started -> if (cancelled || up || allUp) finished = true
            cancelled -> {
              finished = true
              cancel()
            }
            up -> {
              finished = true
              end()
            }
            else -> drag(dy)
          }
        }
      } finally {
        if (!finished && started) cancel()
      }
    }
  }
}

@Composable
private fun DrawerFolderRow(
  folder: Folder,
  effectiveColor: String?,
  selected: Boolean,
  indentLevel: Int,
  onClick: () -> Unit,
  onEdit: () -> Unit,
  onAddSubfolder: (() -> Unit)?,
  onDelete: () -> Unit,
  modifier: Modifier,
  pillModifier: Modifier,
  containerColor: Color?,
  interactionSource: MutableInteractionSource,
  moreInteractionSource: MutableInteractionSource,
) {
  val background = if (selected) MaterialTheme.colorScheme.secondaryContainer else containerColor ?: Color.Transparent
  val contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                     else MaterialTheme.colorScheme.onSurface
  // The folder's colour tints its icon only; the name keeps the row's text colour.
  val iconColor by animateColorAsState(
    targetValue = AccentColor.fromKey(effectiveColor)?.chipColors()?.content ?: contentColor,
    animationSpec = TesseraMotion.smoothSpring(),
    label = "folderIconColor",
  )
  val icon = parseEntityIcon(folder.icon)
  var menuOpen by remember { mutableStateOf(false) }
  if (LocalClassicMaterial.current) {
    val classicIconColor by animateColorAsState(
      targetValue = AccentColor.fromKey(effectiveColor)?.chipColors()?.accent ?: LocalContentColor.current,
      animationSpec = TesseraMotion.smoothSpring(),
      label = "folderIconColor",
    )
    TesseraDrawerItem(
      label = folder.name,
      selected = selected,
      onClick = onClick,
      modifier = modifier,
      indentLevel = indentLevel,
      leadingIcon = {
        if (icon != null) {
          EntityIconView(icon, tint = classicIconColor, size = 24.dp)
        } else {
          Icon(Icons.Rounded.Folder, contentDescription = null, tint = classicIconColor)
        }
      },
      trailing = {
        Box {
          IconButton(onClick = { menuOpen = true }, interactionSource = moreInteractionSource) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.folders_more))
          }
          FolderActionsMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            onEdit = onEdit,
            onAddSubfolder = onAddSubfolder,
            onDelete = onDelete,
            deleteColor = Color.Unspecified,
          )
        }
      },
      containerColor = containerColor,
      pillModifier = pillModifier,
      interactionSource = interactionSource,
    )
    return
  }
  Row(
    modifier = modifier
      .testTag(TesseraDrawerItemTags.row(folder.name))
      .fillMaxWidth()
      .padding(start = (indentLevel * 20).dp)
      .then(pillModifier)
      .clip(FolderPillShape)
      .background(background)
      .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick)
      .padding(start = TesseraSpacing.md, end = TesseraSpacing.xs),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.md),
  ) {
    if (icon != null) {
      EntityIconView(icon, tint = iconColor, size = 18.dp)
    } else {
      Icon(
        Icons.Rounded.Folder,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
        tint = iconColor,
      )
    }
    Text(
      text = folder.name,
      style = MaterialTheme.typography.bodyMedium,
      color = contentColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier
        .weight(1f)
        .padding(vertical = 10.dp),
    )
    // One "⋮" instead of the separate add / delete buttons: edit, new subfolder (roots only), delete.
    Box {
      DrawerFolderAction(
        icon = Icons.Rounded.MoreVert,
        contentDescription = stringResource(R.string.folders_more),
        tint = contentColor,
        onClick = { menuOpen = true },
        interactionSource = moreInteractionSource,
      )
      FolderActionsMenu(
        expanded = menuOpen,
        onDismiss = { menuOpen = false },
        onEdit = onEdit,
        onAddSubfolder = onAddSubfolder,
        onDelete = onDelete,
        deleteColor = MaterialTheme.colorScheme.error,
      )
    }
  }
}

@Composable
private fun FolderActionsMenu(
  expanded: Boolean,
  onDismiss: () -> Unit,
  onEdit: () -> Unit,
  onAddSubfolder: (() -> Unit)?,
  onDelete: () -> Unit,
  deleteColor: Color,
) {
  DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
    DropdownMenuItem(
      text = { Text(stringResource(R.string.folders_edit)) },
      onClick = { onDismiss(); onEdit() },
    )
    if (onAddSubfolder != null) {
      DropdownMenuItem(
        text = { Text(stringResource(R.string.folders_create_subfolder)) },
        onClick = { onDismiss(); onAddSubfolder() },
      )
    }
    DropdownMenuItem(
      text = { Text(stringResource(R.string.folders_delete), color = deleteColor) },
      onClick = { onDismiss(); onDelete() },
    )
  }
}

@Composable
private fun DrawerFolderAction(
  icon: ImageVector,
  contentDescription: String,
  tint: Color = LocalContentColor.current,
  interactionSource: MutableInteractionSource,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier
      .size(44.dp)
      .clip(CircleShape)
      .clickable(interactionSource = interactionSource, indication = LocalIndication.current, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      modifier = Modifier.size(18.dp),
      tint = tint,
    )
  }
}
