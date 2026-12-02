package app.tessera.ui.editor.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.tessera.R
import app.tessera.core.text.normalizeLinkUrl
import app.tessera.core.ui.components.TesseraInputField
import app.tessera.core.ui.components.TesseraPopup
import app.tessera.core.ui.theme.LocalClassicMaterial
import app.tessera.core.ui.theme.TesseraSpacing
import app.tessera.core.ui.components.classicPopupBlock
import app.tessera.core.ui.theme.TesseraTheme
import dev.chrisbanes.haze.HazeState

/** The address field of [LinkPopup] (the node that takes the text). */
internal const val LinkPopupUrlTag = "LinkPopupUrl"

/**
 * The link dialog of the editor (link spec §4.4). [initialUrl] is the address of the link the caret is in (empty field and no "Remove" when
 * `null`). "Save" hands over the canonical address (`normalizeLinkUrl`); what is no web link stays in the dialog with [R.string.link_invalid].
 * [showInvalid] opens the dialog with that message (a screenshot, a test).
 */
@Composable
fun LinkPopup(
    visible: Boolean,
    initialUrl: String?,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    showInvalid: Boolean = false,
) {
    var text by remember(visible, initialUrl) { mutableStateOf(initialUrl.orEmpty()) }
    var invalid by remember(visible, initialUrl) { mutableStateOf(showInvalid) }
    val submit: () -> Unit = {
        val url = normalizeLinkUrl(text)
        if (url == null) invalid = true else onSave(url)
    }

    TesseraPopup(
        visible = visible,
        onDismiss = onDismiss,
        hazeState = hazeState,
        modifier = modifier,
        footer = {
            if (LocalClassicMaterial.current) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.link_cancel))
                }
            } else {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.link_cancel))
                }
            }
            Button(
                onClick = submit,
                enabled = text.isNotBlank(),
                modifier = if (LocalClassicMaterial.current) Modifier else Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.link_save))
            }
        },
    ) {
        Row(modifier = Modifier.classicPopupBlock(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.editor_link),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = if (LocalClassicMaterial.current) null else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (initialUrl != null) {
                TextButton(onClick = onRemove) { Text(stringResource(R.string.link_remove)) }
            }
        }
        Column(modifier = Modifier.classicPopupBlock(), verticalArrangement = Arrangement.spacedBy(TesseraSpacing.xs)) {
            TesseraInputField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                placeholder = stringResource(R.string.link_url_hint),
                modifier = Modifier.fillMaxWidth(),
                fieldModifier = Modifier.testTag(LinkPopupUrlTag),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                onImeAction = submit,
            )
            if (invalid) {
                Text(
                    text = stringResource(R.string.link_invalid),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = TesseraSpacing.lg),
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFBF4)
@Composable
private fun LinkPopupLightPreview() {
    TesseraTheme(darkTheme = false, dynamicColor = false) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            LinkPopup(visible = true, initialUrl = "https://example.com", onSave = {}, onRemove = {}, onDismiss = {}, hazeState = remember { HazeState() })
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF101116, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LinkPopupDarkPreview() {
    TesseraTheme(darkTheme = true, dynamicColor = false) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            LinkPopup(visible = true, initialUrl = null, onSave = {}, onRemove = {}, onDismiss = {}, hazeState = remember { HazeState() }, showInvalid = true)
        }
    }
}
