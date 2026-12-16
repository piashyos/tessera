package app.tessera.ui.settings

import android.app.LocaleManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.LocaleList
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.filters.SdkSuppress
import app.tessera.R
import app.tessera.core.ui.UiTestTags
import app.tessera.ui.editor.engine.TesseraEditText
import app.tessera.ui.notes.AppearanceAppTest
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

@HiltAndroidTest
class LanguageSwitchAppTest : AppearanceAppTest() {

    private fun inLanguage(tag: String) =
        ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })

    private val russian by lazy { inLanguage("ru") }
    private val english by lazy { inLanguage("en") }

    private fun ru(res: Int): String = russian.getString(res)
    private fun en(res: Int): String = english.getString(res)

    @After
    fun backToSystemLanguage() = runBlocking {
        prefs.setLanguageTag("")
    }

    @Test
    fun everyLanguageFromSettingsSwitchesTheTextInPlaceWithoutABlackFrame() {
        d.launch()
        openSettings()
        switchTo(row = en(R.string.settings_section_language), option = en(R.string.settings_language_ru), now = ::ru)
        switchTo(row = ru(R.string.settings_section_language), option = ru(R.string.settings_language_en), now = ::en)
        switchTo(row = en(R.string.settings_section_language), option = en(R.string.settings_language_system), now = ::en)
    }

    private fun switchTo(row: String, option: String, now: (Int) -> String) {
        val activity = d.activity()
        d.tap(d.await("the row \"$row\"") { d.texts(row).firstOrNull { d.onScreen(it) } })
        val target = d.await("\"$option\" in the language sheet") { d.texts(option).firstOrNull { d.onScreen(it) } }
        d.settle(400)

        val frames = AtomicInteger()
        val blackFrames = AtomicInteger()
        val watcher = thread {
            val until = SystemClock.uptimeMillis() + 3_000
            while (SystemClock.uptimeMillis() < until) {
                val shot = d.screenshot()
                frames.incrementAndGet()
                if (shot.isBlackInTheMiddle()) blackFrames.incrementAndGet()
                shot.recycle()
            }
        }
        d.tap(target, settleMs = 0)
        watcher.join()

        val title = now(R.string.settings_title)
        val dataSection = now(R.string.settings_section_data)
        d.await("Settings titled \"$title\" after \"$option\"") { d.texts(title).firstOrNull { d.onScreen(it) } }
        d.await("the section \"$dataSection\" after \"$option\"") { d.texts(dataSection).firstOrNull() }
        assertEquals("black frames among ${frames.get()} screenshots of the switch to \"$option\"", 0, blackFrames.get())
        assertSame("the activity is the same one after \"$option\", not re-created", activity, d.activity())
        d.settle(1_500)
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun aLanguageSetFromTheSystemIsTheOneSettingsShowsAndItOutlivesARestart() {
        d.launch()
        openSettings()

        ctx.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags("ru")

        d.await("Settings in Russian") { d.texts(ru(R.string.settings_title)).firstOrNull { d.onScreen(it) } }
        d.await("the language row on \"${ru(R.string.settings_language_ru)}\"") {
            d.texts(ru(R.string.settings_language_ru)).firstOrNull { d.onScreen(it) }
        }

        d.close()
        d.launch()
        d.settle(2_000)
        assertEquals("ru", ctx.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags())
        openSettings(::ru)
        d.await("the language row on \"${ru(R.string.settings_language_ru)}\" after a restart") {
            d.texts(ru(R.string.settings_language_ru)).firstOrNull { d.onScreen(it) }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun editorHintFollowsALanguageSetFromTheSystem() {
        d.launch()
        d.tap(d.descs(s(R.string.create_note)).first { d.onScreen(it) })
        d.await("the editor", 60_000) { d.byTag(UiTestTags.EditorRoot).firstOrNull() }
        d.await("the native editor") { editor() }
        d.settle(800)
        assertEquals(en(R.string.editor_body_hint), hint())
        val activity = d.activity()

        ctx.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags("ru")

        d.awaitTrue("the editor's hint in Russian, now: ${hint()}") { hint() == ru(R.string.editor_body_hint) }
        assertSame("the activity is the same one, not re-created", activity, d.activity())
    }

    private fun hint(): String? = editor()?.let { e -> d.ui { e.hint?.toString() } }

    private fun editor(): TesseraEditText? {
        val activity = d.activity() ?: return null
        return d.ui {
            fun find(v: View): TesseraEditText? {
                if (v is TesseraEditText) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                return null
            }
            activity.window?.decorView?.let(::find)?.takeIf { it.isAttachedToWindow }
        }
    }

    private fun Bitmap.isBlackInTheMiddle(): Boolean {
        val step = 24
        for (y in height * 15 / 100 until height * 85 / 100 step step) {
            for (x in width / 10 until width * 9 / 10 step step) {
                val px = getPixel(x, y)
                if (android.graphics.Color.red(px) > 8 || android.graphics.Color.green(px) > 8 || android.graphics.Color.blue(px) > 8) return false
            }
        }
        return true
    }
}
