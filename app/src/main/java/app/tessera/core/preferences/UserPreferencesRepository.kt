package app.tessera.core.preferences

import android.app.LocaleManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.tessera.ui.notes.NotesViewMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPrefsDataStore by preferencesDataStore(name = "user_prefs")

private val KEY_THEME = stringPreferencesKey("theme_mode")
private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
private val KEY_PALETTE = stringPreferencesKey("theme_palette")
private val KEY_STYLE = stringPreferencesKey("theme_style")
private val KEY_AMOLED = booleanPreferencesKey("theme_amoled")
private val KEY_CLASSIC_MATERIAL = booleanPreferencesKey("classic_material")
private const val BOOT_PREFS_NAME = "tessera_boot"
private const val BOOT_KEY_CLASSIC_MATERIAL = "classic_material"
private const val BOOT_KEY_COVER_GRADIENT = "cover_gradient"
private val KEY_COVER_GRADIENT = booleanPreferencesKey("cover_gradient")
private const val DEFAULT_COVER_GRADIENT = true
private const val BOOT_KEY_COVER_ATTRIBUTION_HIDDEN = "cover_attribution_hidden"
private val KEY_COVER_ATTRIBUTION_HIDDEN = booleanPreferencesKey("cover_attribution_hidden")
private const val DEFAULT_COVER_ATTRIBUTION_HIDDEN = false
private val KEY_GRAIN_ENABLED = booleanPreferencesKey("grain_enabled")
private val KEY_GRAIN_INTENSITY = floatPreferencesKey("grain_intensity")
private val KEY_GRAIN_SIZE = intPreferencesKey("grain_size")
private val KEY_GRADIENT_ENABLED = booleanPreferencesKey("background_gradient_enabled")
private val KEY_BACKGROUND_MOTION_ENABLED = booleanPreferencesKey("background_motion_enabled")
private val KEY_SERIF_OFF = stringSetPreferencesKey("serif_off")
private val KEY_VIEW_MODE = stringPreferencesKey("notes_view_mode")
private val KEY_JOURNAL_VIEW_MODE = stringPreferencesKey("journal_view_mode")
private val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_searches")

private const val RECENT_SEARCHES_LIMIT = 8
private const val RECENT_SEARCHES_DELIMITER = "\n"

/** Grain is on by default at a subtle mid strength, matching the Arc-style baseline. */
private const val DEFAULT_GRAIN_ENABLED = true
private const val DEFAULT_GRAIN_INTENSITY = 0.5f

/** Grain size = noise pixels per grain; 1 is the original fine grain. */
private const val DEFAULT_GRAIN_SIZE = 1
private const val MIN_GRAIN_SIZE = 1
private const val MAX_GRAIN_SIZE = 4
private const val DEFAULT_GRADIENT_ENABLED = true
private const val DEFAULT_BACKGROUND_MOTION_ENABLED = true

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : UserPreferences {
    private val store: DataStore<Preferences> = context.userPrefsDataStore

    @Volatile
    private var lastThemeMode: ThemeMode = ThemeMode.AUTO
    override val cachedThemeMode: ThemeMode get() = lastThemeMode

    @Volatile
    private var lastDynamicColor: Boolean = true
    override val cachedDynamicColor: Boolean get() = lastDynamicColor

    @Volatile
    private var lastPalette: ThemePalette = ThemePalette.Default
    override val cachedThemePalette: ThemePalette get() = lastPalette

    override val themeMode: Flow<ThemeMode> = store.data.map { p ->
        parseThemeMode(p[KEY_THEME])
    }.onEach { lastThemeMode = it }

    override val dynamicColor: Flow<Boolean> = store.data.map { p ->
        // No stored flag yet (fresh install or upgrade from the old combined ThemeMode): default
        // on, except when the legacy mode was an explicit *_STATIC choice (dynamic deliberately off).
        p[KEY_DYNAMIC_COLOR] ?: legacyDynamicDefault(p[KEY_THEME])
    }.onEach { lastDynamicColor = it }

    override val themePalette: Flow<ThemePalette> = store.data.map { p ->
        ThemePalette.fromName(p[KEY_PALETTE])
    }.onEach { lastPalette = it }

    @Volatile
    private var lastStyle: ThemeStyle = ThemeStyle.Default
    override val cachedThemeStyle: ThemeStyle get() = lastStyle

    @Volatile
    private var lastAmoled: Boolean = false
    override val cachedAmoled: Boolean get() = lastAmoled

    override val themeStyle: Flow<ThemeStyle> = store.data.map { p ->
        ThemeStyle.fromName(p[KEY_STYLE])
    }.onEach { lastStyle = it }

    override val amoled: Flow<Boolean> = store.data.map { p ->
        p[KEY_AMOLED] ?: false
    }.onEach { lastAmoled = it }

    private val bootPrefs = context.getSharedPreferences(BOOT_PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var lastClassicMaterial: Boolean = bootPrefs.getBoolean(BOOT_KEY_CLASSIC_MATERIAL, false)
    override val cachedClassicMaterial: Boolean get() = lastClassicMaterial

    override val classicMaterial: Flow<Boolean> = store.data.map { p ->
        p[KEY_CLASSIC_MATERIAL] ?: false
    }.onEach {
        lastClassicMaterial = it
        if (bootPrefs.getBoolean(BOOT_KEY_CLASSIC_MATERIAL, false) != it) {
            bootPrefs.edit().putBoolean(BOOT_KEY_CLASSIC_MATERIAL, it).apply()
        }
    }

    @Volatile
    private var lastCoverGradient: Boolean = bootPrefs.getBoolean(BOOT_KEY_COVER_GRADIENT, DEFAULT_COVER_GRADIENT)
    override val cachedCoverGradient: Boolean get() = lastCoverGradient

    override val coverGradient: Flow<Boolean> = store.data.map { p ->
        p[KEY_COVER_GRADIENT] ?: DEFAULT_COVER_GRADIENT
    }.onEach {
        lastCoverGradient = it
        if (bootPrefs.getBoolean(BOOT_KEY_COVER_GRADIENT, DEFAULT_COVER_GRADIENT) != it) {
            bootPrefs.edit().putBoolean(BOOT_KEY_COVER_GRADIENT, it).apply()
        }
    }

    @Volatile
    private var lastCoverAttributionHidden: Boolean =
        bootPrefs.getBoolean(BOOT_KEY_COVER_ATTRIBUTION_HIDDEN, DEFAULT_COVER_ATTRIBUTION_HIDDEN)
    override val cachedCoverAttributionHidden: Boolean get() = lastCoverAttributionHidden

    override val coverAttributionHidden: Flow<Boolean> = store.data.map { p ->
        p[KEY_COVER_ATTRIBUTION_HIDDEN] ?: DEFAULT_COVER_ATTRIBUTION_HIDDEN
    }.onEach {
        lastCoverAttributionHidden = it
        if (bootPrefs.getBoolean(BOOT_KEY_COVER_ATTRIBUTION_HIDDEN, DEFAULT_COVER_ATTRIBUTION_HIDDEN) != it) {
            bootPrefs.edit().putBoolean(BOOT_KEY_COVER_ATTRIBUTION_HIDDEN, it).apply()
        }
    }

    @Volatile
    private var lastGrainEnabled: Boolean = DEFAULT_GRAIN_ENABLED
    override val cachedGrainEnabled: Boolean get() = lastGrainEnabled

    @Volatile
    private var lastGrainIntensity: Float = DEFAULT_GRAIN_INTENSITY
    override val cachedGrainIntensity: Float get() = lastGrainIntensity

    override val grainEnabled: Flow<Boolean> = store.data.map { p ->
        p[KEY_GRAIN_ENABLED] ?: DEFAULT_GRAIN_ENABLED
    }.onEach { lastGrainEnabled = it }

    override val grainIntensity: Flow<Float> = store.data.map { p ->
        (p[KEY_GRAIN_INTENSITY] ?: DEFAULT_GRAIN_INTENSITY).coerceIn(0f, 1f)
    }.onEach { lastGrainIntensity = it }

    @Volatile
    private var lastGrainSize: Int = DEFAULT_GRAIN_SIZE
    override val cachedGrainSize: Int get() = lastGrainSize

    @Volatile
    private var lastGradientEnabled: Boolean = DEFAULT_GRADIENT_ENABLED
    override val cachedGradientEnabled: Boolean get() = lastGradientEnabled

    @Volatile
    private var lastBackgroundMotionEnabled: Boolean = DEFAULT_BACKGROUND_MOTION_ENABLED
    override val cachedBackgroundMotionEnabled: Boolean get() = lastBackgroundMotionEnabled

    override val grainSize: Flow<Int> = store.data.map { p ->
        (p[KEY_GRAIN_SIZE] ?: DEFAULT_GRAIN_SIZE).coerceIn(MIN_GRAIN_SIZE, MAX_GRAIN_SIZE)
    }.onEach { lastGrainSize = it }

    override val gradientEnabled: Flow<Boolean> = store.data.map { p ->
        p[KEY_GRADIENT_ENABLED] ?: DEFAULT_GRADIENT_ENABLED
    }.onEach { lastGradientEnabled = it }

    override val backgroundMotionEnabled: Flow<Boolean> = store.data.map { p ->
        p[KEY_BACKGROUND_MOTION_ENABLED] ?: DEFAULT_BACKGROUND_MOTION_ENABLED
    }.onEach { lastBackgroundMotionEnabled = it }

    @Volatile
    private var lastSerifOff: Set<SerifPlace> = emptySet()
    override val cachedSerifOff: Set<SerifPlace> get() = lastSerifOff

    override val serifOff: Flow<Set<SerifPlace>> = store.data.map { p ->
        p[KEY_SERIF_OFF].orEmpty().mapNotNullTo(mutableSetOf()) { name -> SerifPlace.entries.firstOrNull { it.name == name } }
    }.onEach { lastSerifOff = it }

    private val languageChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        context.registerComponentCallbacks(
            object : ComponentCallbacks {
                override fun onConfigurationChanged(newConfig: Configuration) {
                    languageChanged.tryEmit(Unit)
                }

                @Deprecated("Deprecated in Java")
                override fun onLowMemory() = Unit
            },
        )
    }

    /** Empty string = follow system default. */
    override val languageTag: Flow<String> =
        languageChanged.onStart { emit(Unit) }.map { appLanguage() }.distinctUntilChanged()

    private fun appLanguage(): String {
        val locales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales?.let(LocaleListCompat::wrap)
                ?: LocaleListCompat.getEmptyLocaleList()
        } else {
            AppCompatDelegate.getApplicationLocales()
        }
        return locales[0]?.language.orEmpty()
    }

    override val notesViewMode: Flow<NotesViewMode> = store.data.map { p ->
        p[KEY_VIEW_MODE]?.let { runCatching { NotesViewMode.valueOf(it) }.getOrNull() } ?: NotesViewMode.List
    }

    @Volatile
    private var lastJournalViewMode: JournalViewMode? = null
    override val cachedJournalViewMode: JournalViewMode? get() = lastJournalViewMode

    override val journalViewMode: Flow<JournalViewMode> = store.data.map { p ->
        p[KEY_JOURNAL_VIEW_MODE]?.let { runCatching { JournalViewMode.valueOf(it) }.getOrNull() } ?: JournalViewMode.Feed
    }.onEach { lastJournalViewMode = it }

    override val recentSearches: Flow<List<String>> = store.data.map { p ->
        p[KEY_RECENT_SEARCHES]
            ?.split(RECENT_SEARCHES_DELIMITER)
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[KEY_THEME] = mode.name }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        store.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setThemePalette(palette: ThemePalette) {
        store.edit { it[KEY_PALETTE] = palette.name }
    }

    override suspend fun setThemeStyle(style: ThemeStyle) {
        store.edit { it[KEY_STYLE] = style.name }
    }

    override suspend fun setAmoled(enabled: Boolean) {
        store.edit { it[KEY_AMOLED] = enabled }
    }

    override suspend fun setClassicMaterial(enabled: Boolean) {
        bootPrefs.edit().putBoolean(BOOT_KEY_CLASSIC_MATERIAL, enabled).apply()
        lastClassicMaterial = enabled
        store.edit { it[KEY_CLASSIC_MATERIAL] = enabled }
    }

    override suspend fun setCoverGradient(enabled: Boolean) {
        bootPrefs.edit().putBoolean(BOOT_KEY_COVER_GRADIENT, enabled).apply()
        lastCoverGradient = enabled
        store.edit { it[KEY_COVER_GRADIENT] = enabled }
    }

    override suspend fun setCoverAttributionHidden(hidden: Boolean) {
        bootPrefs.edit().putBoolean(BOOT_KEY_COVER_ATTRIBUTION_HIDDEN, hidden).apply()
        lastCoverAttributionHidden = hidden
        store.edit { it[KEY_COVER_ATTRIBUTION_HIDDEN] = hidden }
    }

    override suspend fun setGrainEnabled(enabled: Boolean) {
        store.edit { it[KEY_GRAIN_ENABLED] = enabled }
    }

    override suspend fun setGrainIntensity(intensity: Float) {
        store.edit { it[KEY_GRAIN_INTENSITY] = intensity.coerceIn(0f, 1f) }
    }

    override suspend fun setGrainSize(size: Int) {
        store.edit { it[KEY_GRAIN_SIZE] = size.coerceIn(MIN_GRAIN_SIZE, MAX_GRAIN_SIZE) }
    }

    override suspend fun setGradientEnabled(enabled: Boolean) {
        store.edit { it[KEY_GRADIENT_ENABLED] = enabled }
    }

    override suspend fun setBackgroundMotionEnabled(enabled: Boolean) {
        store.edit { it[KEY_BACKGROUND_MOTION_ENABLED] = enabled }
    }

    override suspend fun setSerif(place: SerifPlace, enabled: Boolean) {
        store.edit { p ->
            val off = p[KEY_SERIF_OFF].orEmpty()
            p[KEY_SERIF_OFF] = if (enabled) off - place.name else off + place.name
        }
    }

    override suspend fun setLanguageTag(tag: String) {
        withContext(Dispatchers.Main.immediate) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(tag)
            } else {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
            }
        }
        languageChanged.tryEmit(Unit)
    }

    override suspend fun setNotesViewMode(mode: NotesViewMode) {
        store.edit { it[KEY_VIEW_MODE] = mode.name }
    }

    override suspend fun setJournalViewMode(mode: JournalViewMode) {
        store.edit { it[KEY_JOURNAL_VIEW_MODE] = mode.name }
    }

    override suspend fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        store.edit { prefs ->
            val current = prefs[KEY_RECENT_SEARCHES]
                ?.split(RECENT_SEARCHES_DELIMITER)
                ?.filter { it.isNotBlank() }
                .orEmpty()
            val updated = (listOf(trimmed) + current.filterNot { it.equals(trimmed, ignoreCase = true) })
                .take(RECENT_SEARCHES_LIMIT)
            prefs[KEY_RECENT_SEARCHES] = updated.joinToString(RECENT_SEARCHES_DELIMITER)
        }
    }

    override suspend fun removeRecentSearch(query: String) {
        store.edit { prefs ->
            val updated = prefs[KEY_RECENT_SEARCHES]
                ?.split(RECENT_SEARCHES_DELIMITER)
                ?.filter { it.isNotBlank() && !it.equals(query, ignoreCase = true) }
                .orEmpty()
            prefs[KEY_RECENT_SEARCHES] = updated.joinToString(RECENT_SEARCHES_DELIMITER)
        }
    }

    override suspend fun clearRecentSearches() {
        store.edit { it.remove(KEY_RECENT_SEARCHES) }
    }

    /**
     * Read the persisted theme, mapping the legacy combined values (which encoded dynamic color in
     * the name) onto the light/dark-only [ThemeMode]. Dynamic color now lives in [KEY_DYNAMIC_COLOR].
     */
    private fun parseThemeMode(raw: String?): ThemeMode = when (raw) {
        "AUTO" -> ThemeMode.AUTO
        "LIGHT", "LIGHT_DYNAMIC", "LIGHT_STATIC" -> ThemeMode.LIGHT
        "DARK", "DARK_DYNAMIC", "DARK_STATIC" -> ThemeMode.DARK
        else -> ThemeMode.AUTO
    }

    private fun legacyDynamicDefault(rawTheme: String?): Boolean = when (rawTheme) {
        "LIGHT_STATIC", "DARK_STATIC" -> false
        else -> true
    }
}
