package app.tessera.ui.editor.highlight

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.tessera.core.preferences.ThemePalette
import app.tessera.core.ui.theme.TesseraTheme
import app.tessera.ui.editor.components.NoteBody
import org.junit.Rule
import org.junit.Test

class HighlightReadOnlyShotTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aReadOnlyNoteShowsItsMarkersInLightAndDarkAndClassic() {
        var dark by mutableStateOf(false)
        var classic by mutableStateOf(false)
        compose.setContent {
            TesseraTheme(darkTheme = dark, dynamicColor = false, palette = ThemePalette.WARM, classic = classic) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    NoteBody(
                        markdown = BODY,
                        onMarkdownChange = {},
                        onActionsReady = {},
                        onFormatStateChanged = {},
                        editable = false,
                        modifier = Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp),
                    )
                }
            }
        }
        val i = InstrumentationRegistry.getInstrumentation()
        for (c in listOf(false, true)) for (d in listOf(false, true)) {
            compose.runOnUiThread { dark = d; classic = c }
            compose.waitForIdle()
            Thread.sleep(1_000)
            val b = i.uiAutomation.takeScreenshot() ?: error("no screenshot")
            val name = "design-readonly-${if (c) "classic" else "tessera"}-${if (d) "dark" else "light"}"
            ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("mkdir -p $SHOTS")).use { it.readBytes() }
            val (stdout, stdin) = i.uiAutomation.executeShellCommandRw("dd of=$SHOTS/$name.png")
            ParcelFileDescriptor.AutoCloseOutputStream(stdin).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ParcelFileDescriptor.AutoCloseInputStream(stdout).use { it.readBytes() }
        }
    }

    private companion object {
        const val SHOTS = "/data/local/tmp/text-highlight-qa"
        const val BODY = "# Shared note <mark class=\"purple\">read only</mark>\n" +
            "Five: <mark class=\"purple\">purple</mark> <mark class=\"pink\">pink</mark> <mark class=\"orange\">orange</mark> <mark class=\"mint\">mint</mark> <mark class=\"blue\">blue</mark>\n" +
            "- [x] Done <mark class=\"mint\">marked</mark>\n" +
            "> Quote <mark class=\"blue\">marked</mark>\n" +
            "Link <mark class=\"pink\">[under](https://example.com) and `code`</mark>"
    }
}
