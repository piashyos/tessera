package app.tessera.ui.editor.cover

import androidx.annotation.StringRes
import app.tessera.R

enum class CoverPreset(val query: String, @StringRes val label: Int) {
    Nature("nature", R.string.cover_preset_nature),
    Mountains("mountains", R.string.cover_preset_mountains),
    Ocean("ocean", R.string.cover_preset_ocean),
    Abstract("abstract", R.string.cover_preset_abstract),
    Texture("texture", R.string.cover_preset_texture),
    Minimal("minimal", R.string.cover_preset_minimal),
    City("city", R.string.cover_preset_city),
    Space("space", R.string.cover_preset_space),
}
