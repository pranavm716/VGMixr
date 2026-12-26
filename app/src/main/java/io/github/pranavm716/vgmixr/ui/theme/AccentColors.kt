package io.github.pranavm716.vgmixr.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import io.github.pranavm716.vgmixr.R
import io.github.pranavm716.vgmixr.domain.settings.Accent

/**
 * Each accent's color. Most share one band of brightness: at least 4.3:1 on every background, and
 * dark enough for the white icons drawn on the accent (3.4:1). Red, the app's own, and hot pink are
 * darker (2.6:1 and 3.7:1 on teal); gold is kept bright, so white is fainter on it (2.4:1).
 */
val Accent.color: Color
    get() = when (this) {
        Accent.RED -> DefaultAccent
        Accent.ORANGE -> Color(0xFFF4511E)
        Accent.GOLD -> Color(0xFFF08C00)
        Accent.GREEN -> Color(0xFF2E9E44)
        Accent.TEAL -> Color(0xFF0097A0)
        Accent.BLUE -> Color(0xFF1A85FF)
        Accent.PURPLE -> Color(0xFF9465FF)
        Accent.PINK -> Color(0xFFE91E63)
    }

/** The accent's name, read out for its circle in Settings. */
@get:StringRes
val Accent.label: Int
    get() = when (this) {
        Accent.RED -> R.string.accent_red
        Accent.ORANGE -> R.string.accent_orange
        Accent.GOLD -> R.string.accent_gold
        Accent.GREEN -> R.string.accent_green
        Accent.TEAL -> R.string.accent_teal
        Accent.BLUE -> R.string.accent_blue
        Accent.PURPLE -> R.string.accent_purple
        Accent.PINK -> R.string.accent_pink
    }
