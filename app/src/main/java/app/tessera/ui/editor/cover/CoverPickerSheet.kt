package app.tessera.ui.editor.cover

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.ui.components.TesseraInputField
import app.tessera.core.ui.tessera.TesseraBottomSheet
import app.tessera.core.ui.tessera.TesseraChip
import app.tessera.core.ui.tessera.TesseraChipRow
import app.tessera.core.ui.theme.TesseraMotion
import app.tessera.core.ui.theme.TesseraShape
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.domain.model.CoverPhoto
import app.tessera.ui.editor.components.openWebLink
import coil.compose.AsyncImage
import coil.request.ImageRequest

private const val SheetHeightFraction = 0.9f
private const val TileAspectRatio = 3f / 2f
private const val PlaceholderTiles = 6
private val ClearIconSize = 24.dp
private val SheetChromeHeight = 116.dp

@Composable
fun CoverPickerSheet(
    state: CoverPickerState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPresetClick: (CoverPreset) -> Unit,
    onRetry: () -> Unit,
    onPhotoClick: (CoverPhoto) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    hideRequested: Boolean = false,
    imageModel: (CoverPhoto) -> Any = { it.thumbUrl },
) {
    val contentHeight = (LocalConfiguration.current.screenHeightDp * SheetHeightFraction).dp - SheetChromeHeight
    TesseraBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        header = { Text(stringResource(R.string.cover_picker_title)) },
        hideRequested = hideRequested,
    ) {
        Column(Modifier.fillMaxWidth().height(contentHeight)) {
            SearchField(state.query, onQueryChange, onSearch)
            val chips = CoverPreset.entries.map { preset ->
                TesseraChip(
                    key = preset.name,
                    label = stringResource(preset.label),
                    selected = state.selectedPreset == preset,
                )
            }
            TesseraChipRow(
                chips = chips,
                onChipClick = { key -> onPresetClick(CoverPreset.valueOf(key)) },
            )
            AnimatedContent(
                targetState = state.content,
                contentKey = { if (it is CoverPickerContent.Photos) it.photos.map { photo -> photo.id } else it::class },
                transitionSpec = {
                    fadeIn(TesseraMotion.smoothSpring()) togetherWith fadeOut(TesseraMotion.smoothSpring())
                },
                modifier = Modifier.fillMaxSize(),
                label = "cover-picker-content",
            ) { content ->
                when (content) {
                    CoverPickerContent.Loading -> PhotoGrid { loadingTiles() }
                    is CoverPickerContent.Photos -> PhotoGrid { photoTiles(content.photos, imageModel, onPhotoClick) }
                    CoverPickerContent.Empty -> StatusMessage(stringResource(R.string.cover_picker_empty))
                    CoverPickerContent.NotConfigured -> StatusMessage(stringResource(R.string.cover_picker_not_configured))
                    CoverPickerContent.RateLimited -> StatusMessage(stringResource(R.string.cover_picker_rate_limited))
                    CoverPickerContent.Failed -> StatusMessage(
                        text = stringResource(R.string.cover_picker_error),
                        actionLabel = stringResource(R.string.cover_picker_retry),
                        onAction = onRetry,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, onSearch: () -> Unit) {
    TesseraInputField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = stringResource(R.string.cover_picker_search_hint),
        shape = TesseraShape.pill,
        imeAction = ImeAction.Search,
        onImeAction = onSearch,
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            Box(Modifier.size(ClearIconSize)) {
                AnimatedVisibility(
                    visible = query.isNotEmpty(),
                    enter = fadeIn(TesseraMotion.smoothSpring()),
                    exit = fadeOut(TesseraMotion.smoothSpring()),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cover_picker_clear),
                        modifier = Modifier
                            .size(ClearIconSize)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onQueryChange("") },
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = TesseraSpacing.lg, vertical = TesseraSpacing.xs),
    )
}

@Composable
private fun PhotoGrid(content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = TesseraSpacing.lg,
            top = TesseraSpacing.sm,
            end = TesseraSpacing.lg,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        horizontalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(TesseraSpacing.sm),
        content = content,
    )
}

private fun LazyGridScope.loadingTiles() {
    items(PlaceholderTiles) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(TileAspectRatio)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
    }
}

private fun LazyGridScope.photoTiles(
    photos: List<CoverPhoto>,
    imageModel: (CoverPhoto) -> Any,
    onPhotoClick: (CoverPhoto) -> Unit,
) {
    items(photos, key = { it.id }) { photo ->
        PhotoTile(photo, imageModel(photo), { onPhotoClick(photo) }, Modifier.animateItem())
    }
    item(span = { GridItemSpan(maxLineSpan) }, key = "unsplash-footer") { UnsplashFooter() }
}

@Composable
private fun PhotoTile(photo: CoverPhoto, model: Any, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val description = stringResource(R.string.cover_photo_description, photo.authorName)
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(TileAspectRatio)
                .clip(MaterialTheme.shapes.medium)
                .background(coverFillColor(photo.color))
                .semantics { contentDescription = description }
                .clickable(role = Role.Button, onClick = onClick),
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(model).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            text = photo.authorName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .then(
                    if (photo.authorUrl.isEmpty()) {
                        Modifier
                    } else {
                        Modifier.clickable(role = Role.Button) { openWebLink(context, withUnsplashUtm(photo.authorUrl)) }
                    },
                )
                .padding(vertical = TesseraSpacing.xs),
        )
    }
}

@Composable
private fun UnsplashFooter() {
    val context = LocalContext.current
    Text(
        text = stringResource(R.string.cover_picker_footer),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { openWebLink(context, UnsplashHomeUrl) }
            .padding(vertical = TesseraSpacing.lg),
    )
}

@Composable
private fun StatusMessage(text: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = TesseraSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}
