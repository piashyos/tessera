package app.tessera.core.preferences

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserPreferencesRepositoryTest {

    private lateinit var repo: UserPreferencesRepository

    @Before
    fun setUp() = runBlocking {
        repo = UserPreferencesRepository(ApplicationProvider.getApplicationContext())
        // DataStore is a process-singleton keyed by file name, so reset between tests
        // via the public API to keep cases independent.
        repo.setThemeMode(ThemeMode.AUTO)
        repo.setDynamicColor(true)
        repo.setLanguageTag("")
        repo.setGradientEnabled(true)
        repo.setBackgroundMotionEnabled(true)
        repo.setGrainSize(1)
        repo.setClassicMaterial(false)
        repo.setCoverGradient(true)
        repo.setCoverAttributionHidden(false)
        repo.setJournalViewMode(JournalViewMode.Feed)
        SerifPlace.entries.forEach { repo.setSerif(it, true) }
    }

    @Test
    fun `the language is the one the system holds for the app, whoever set it`() = runBlocking {
        val localeManager = ApplicationProvider.getApplicationContext<Context>().getSystemService(LocaleManager::class.java)
        assertEquals("", repo.languageTag.first())

        repo.setLanguageTag("ru")
        assertEquals("ru", localeManager.applicationLocales.toLanguageTags())
        assertEquals("ru", repo.languageTag.first())

        localeManager.applicationLocales = LocaleList.forLanguageTags("en-GB")
        assertEquals("en", repo.languageTag.first())

        repo.setLanguageTag("")
        assertEquals("", localeManager.applicationLocales.toLanguageTags())
        assertEquals("", repo.languageTag.first())
    }

    @Test
    @Config(sdk = [30])
    fun `below Android 13 the language is the one AppCompat holds for the app`() = runBlocking {
        assertEquals("", repo.languageTag.first())

        repo.setLanguageTag("ru")
        assertEquals("ru", AppCompatDelegate.getApplicationLocales().toLanguageTags())
        assertEquals("ru", repo.languageTag.first())

        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en-GB"))
        assertEquals("en", repo.languageTag.first())

        repo.setLanguageTag("")
        assertEquals("", AppCompatDelegate.getApplicationLocales().toLanguageTags())
        assertEquals("", repo.languageTag.first())
    }

    @Test
    fun `serif is on everywhere until a place is switched off and comes back when switched on`() = runBlocking {
        assertEquals(emptySet<SerifPlace>(), repo.serifOff.first())

        repo.setSerif(SerifPlace.EDITOR, false)
        repo.setSerif(SerifPlace.DRAWER, false)
        assertEquals(setOf(SerifPlace.EDITOR, SerifPlace.DRAWER), repo.serifOff.first())

        repo.setSerif(SerifPlace.EDITOR, true)
        assertEquals(setOf(SerifPlace.DRAWER), repo.serifOff.first())
        assertEquals(setOf(SerifPlace.DRAWER), repo.cachedSerifOff)
    }

    @Test
    fun `the cover gradient is on by default, persists when switched off and is known synchronously to a new repository`() = runBlocking {
        assertEquals(true, repo.coverGradient.first())
        assertEquals(true, repo.cachedCoverGradient)

        repo.setCoverGradient(false)
        assertEquals(false, repo.coverGradient.first())
        assertEquals(false, repo.cachedCoverGradient)

        val reopened = UserPreferencesRepository(ApplicationProvider.getApplicationContext())
        assertEquals(false, reopened.cachedCoverGradient)

        repo.setCoverGradient(true)
        assertEquals(true, UserPreferencesRepository(ApplicationProvider.getApplicationContext()).cachedCoverGradient)
    }

    @Test
    fun `the cover attribution is shown by default, the hidden flag persists and is known synchronously to a new repository`() = runBlocking {
        assertEquals(false, repo.coverAttributionHidden.first())
        assertEquals(false, repo.cachedCoverAttributionHidden)

        repo.setCoverAttributionHidden(true)
        assertEquals(true, repo.coverAttributionHidden.first())
        assertEquals(true, repo.cachedCoverAttributionHidden)
        assertEquals(true, UserPreferencesRepository(ApplicationProvider.getApplicationContext()).cachedCoverAttributionHidden)

        repo.setCoverAttributionHidden(false)
        assertEquals(false, UserPreferencesRepository(ApplicationProvider.getApplicationContext()).cachedCoverAttributionHidden)
    }

    @Test
    fun `the journal opens as a feed by default`() = runBlocking {
        val store = UserPreferencesRepository::class.java.getDeclaredField("store")
            .apply { isAccessible = true }
            .get(repo) as DataStore<Preferences>
        store.edit { it.remove(androidx.datastore.preferences.core.stringPreferencesKey("journal_view_mode")) }

        assertEquals(JournalViewMode.Feed, repo.journalViewMode.first())
        assertNull(UserPreferencesRepository(ApplicationProvider.getApplicationContext()).cachedJournalViewMode)
        assertEquals(JournalViewMode.Feed, repo.cachedJournalViewMode)
    }

    @Test
    fun `the journal view mode persists across repositories and the cache follows it`() = runBlocking {
        repo.setJournalViewMode(JournalViewMode.Calendar)

        assertEquals(JournalViewMode.Calendar, repo.journalViewMode.first())
        assertEquals(JournalViewMode.Calendar, repo.cachedJournalViewMode)

        val reopened = UserPreferencesRepository(ApplicationProvider.getApplicationContext())
        assertEquals(JournalViewMode.Calendar, reopened.journalViewMode.first())
        assertEquals(JournalViewMode.Calendar, reopened.cachedJournalViewMode)

        repo.setJournalViewMode(JournalViewMode.Feed)
        assertEquals(JournalViewMode.Feed, repo.journalViewMode.first())
    }

    @Test
    fun `an unknown stored journal view mode falls back to the feed`() = runBlocking {
        val store = UserPreferencesRepository::class.java.getDeclaredField("store")
            .apply { isAccessible = true }
            .get(repo) as DataStore<Preferences>
        store.edit { it[androidx.datastore.preferences.core.stringPreferencesKey("journal_view_mode")] = "Gallery" }

        assertEquals(JournalViewMode.Feed, repo.journalViewMode.first())
    }

    @Test
    fun `the journal view mode is independent of the notes view mode`() = runBlocking {
        repo.setNotesViewMode(app.tessera.ui.notes.NotesViewMode.List)
        repo.setJournalViewMode(JournalViewMode.Calendar)

        assertEquals(app.tessera.ui.notes.NotesViewMode.List, repo.notesViewMode.first())
    }

    @Test
    fun `default theme is AUTO`() = runBlocking {
        assertEquals(ThemeMode.AUTO, repo.themeMode.first())
    }

    @Test
    fun `set then read theme persists`() = runBlocking {
        repo.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, repo.themeMode.first())
    }

    @Test
    fun `dynamic color persists independently of theme`() = runBlocking {
        repo.setThemeMode(ThemeMode.AUTO)
        repo.setDynamicColor(false)
        assertEquals(ThemeMode.AUTO, repo.themeMode.first())
        assertEquals(false, repo.dynamicColor.first())
    }

    @Test
    fun `gradient is on and grain size is 1 by default`() = runBlocking {
        // setUp wrote these values, so the flows alone cannot guard the defaults: a fresh instance's cache can
        // (it starts from the same DEFAULT_* as the flows' fallback).
        val fresh = UserPreferencesRepository(ApplicationProvider.getApplicationContext())
        assertEquals(true, fresh.cachedGradientEnabled)
        assertEquals(true, fresh.cachedBackgroundMotionEnabled)
        assertEquals(1, fresh.cachedGrainSize)
        assertEquals(true, repo.gradientEnabled.first())
        assertEquals(true, repo.backgroundMotionEnabled.first())
        assertEquals(1, repo.grainSize.first())
    }

    @Test
    fun `classic material is off by default`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.getSharedPreferences("tessera_boot", android.content.Context.MODE_PRIVATE)
            .edit().remove("classic_material").commit()
        val fresh = UserPreferencesRepository(context)
        assertEquals(false, fresh.cachedClassicMaterial)
        @Suppress("UNCHECKED_CAST")
        val store = UserPreferencesRepository::class.java.getDeclaredField("store")
            .apply { isAccessible = true }
            .get(repo) as DataStore<Preferences>
        store.edit { it.remove(booleanPreferencesKey("classic_material")) }
        assertEquals(false, repo.classicMaterial.first())
    }

    @Test
    fun `classic material persists and the cache follows it`() = runBlocking {
        repo.setClassicMaterial(true)
        assertEquals(true, repo.classicMaterial.first())
        assertEquals(true, repo.cachedClassicMaterial)
        repo.setClassicMaterial(false)
        assertEquals(false, repo.classicMaterial.first())
        assertEquals(false, repo.cachedClassicMaterial)
    }

    @Test
    fun `the cache of the same instance follows the setter before any collection`() = runBlocking {
        val fresh = UserPreferencesRepository(ApplicationProvider.getApplicationContext())
        fresh.setClassicMaterial(true)
        assertEquals(true, fresh.cachedClassicMaterial)
        fresh.setClassicMaterial(false)
        assertEquals(false, fresh.cachedClassicMaterial)
    }

    @Test
    fun `a new repository reports classic material synchronously from the boot mirror`() = runBlocking {
        repo.setClassicMaterial(true)
        val fresh = UserPreferencesRepository(ApplicationProvider.getApplicationContext())
        assertEquals(true, fresh.cachedClassicMaterial)
    }

    @Test
    fun `a stale boot mirror is repaired after the first emission`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val mirror = context.getSharedPreferences("tessera_boot", android.content.Context.MODE_PRIVATE)
        repo.setClassicMaterial(true)
        mirror.edit().putBoolean("classic_material", false).commit()
        val fresh = UserPreferencesRepository(context)
        assertEquals(false, fresh.cachedClassicMaterial)
        assertEquals(true, fresh.classicMaterial.first())
        assertEquals(true, fresh.cachedClassicMaterial)
        assertEquals(true, mirror.getBoolean("classic_material", false))
    }

    @Test
    fun `gradient flag persists`() = runBlocking {
        repo.setGradientEnabled(false)
        assertEquals(false, repo.gradientEnabled.first())
        repo.setGradientEnabled(true)
        assertEquals(true, repo.gradientEnabled.first())
    }

    @Test
    fun `background motion flag persists and the cache follows it`() = runBlocking {
        repo.setBackgroundMotionEnabled(false)
        assertEquals(false, repo.backgroundMotionEnabled.first())
        assertEquals(false, repo.cachedBackgroundMotionEnabled)
        repo.setBackgroundMotionEnabled(true)
        assertEquals(true, repo.backgroundMotionEnabled.first())
        assertEquals(true, repo.cachedBackgroundMotionEnabled)
    }

    @Test
    fun `grain size persists`() = runBlocking {
        repo.setGrainSize(3)
        assertEquals(3, repo.grainSize.first())
    }

    @Test
    fun `grain size is clamped to 1 to 4`() = runBlocking {
        repo.setGrainSize(0)
        assertEquals(1, repo.grainSize.first())
        repo.setGrainSize(9)
        assertEquals(4, repo.grainSize.first())
    }

    @Test
    fun `cached gradient and grain size follow the flows`() = runBlocking {
        repo.setGradientEnabled(false)
        repo.setGrainSize(4)
        repo.gradientEnabled.first()
        repo.grainSize.first()
        assertEquals(false, repo.cachedGradientEnabled)
        assertEquals(4, repo.cachedGrainSize)
    }
}
