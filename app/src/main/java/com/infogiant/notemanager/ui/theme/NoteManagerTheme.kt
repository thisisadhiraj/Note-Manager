package com.infogiant.notemanager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class BrandThemeColor(val label: String, val lightSeed: Color, val darkSeed: Color, val softLight: Color) {
    TURQUOISE("Turquoise", Color(0xFF0D9488), Color(0xFF2DD4BF), Color(0xFFCCFBF1)),
    OCEAN("Ocean Teal", Color(0xFF0284C7), Color(0xFF38BDF8), Color(0xFFE0F2FE)),
    SAPPHIRE("Sapphire Blue", Color(0xFF1D4ED8), Color(0xFF60A5FA), Color(0xFFDBEAFE)),
    MIDNIGHT("Midnight Navy", Color(0xFF1E3A8A), Color(0xFF818CF8), Color(0xFFE0E7FF)),
    ROYAL("Royal Indigo", Color(0xFF4338CA), Color(0xFFA5B4FC), Color(0xFFE0E7FF)),
    BURGUNDY("Wine Burgundy", Color(0xFF9F1239), Color(0xFFFB7185), Color(0xFFFFE4E6)),
    MAROON("Deep Maroon", Color(0xFF7F1D1D), Color(0xFFF87171), Color(0xFFFEE2E2))
}

fun notePastelBackground(token: String, darkTheme: Boolean): Color {
    return if (darkTheme) {
        when (token) {
            "sky" -> Color(0xFF1B2B3F)
            "rose" -> Color(0xFF3A2128)
            "butter" -> Color(0xFF36311B)
            "mint" -> Color(0xFF1A3428)
            "lavender" -> Color(0xFF27233E)
            "peach" -> Color(0xFF3B281B)
            "sand" -> Color(0xFF2E2A23)
            "aqua" -> Color(0xFF183338)
            else -> Color(0xFF161B22)
        }
    } else {
        when (token) {
            "sky" -> Color(0xFFDCEAFB)
            "rose" -> Color(0xFFF9DCE0)
            "butter" -> Color(0xFFFAF1B6)
            "mint" -> Color(0xFFD6F5E3)
            "lavender" -> Color(0xFFE6E0FA)
            "peach" -> Color(0xFFFDE4CF)
            "sand" -> Color(0xFFEFE7DA)
            "aqua" -> Color(0xFFD4F3F6)
            else -> Color(0xFFFFFFFF)
        }
    }
}

@Composable
fun NoteManagerTheme(
    selectedTheme: BrandThemeColor = BrandThemeColor.SAPPHIRE,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = selectedTheme.darkSeed,
            primaryContainer = selectedTheme.lightSeed.copy(alpha = 0.25f),
            background = Color(0xFF0D1117),
            surface = Color(0xFF161B22),
            surfaceVariant = Color(0xFF21262D)
        )
    } else {
        lightColorScheme(
            primary = selectedTheme.lightSeed,
            primaryContainer = selectedTheme.softLight,
            background = Color(0xFFF6F7FA),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFEEF1F6)
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
