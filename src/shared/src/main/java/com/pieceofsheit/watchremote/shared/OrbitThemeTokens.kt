package com.pieceofsheit.watchremote.shared

import android.content.Context
import android.provider.Settings

/**
 * Shared design tokens across Orbit Watch, Phone, Android TV, and Windows.
 * True black primary surface (#000000) with 4 vibrant, WCAG-AA compliant accents.
 */
enum class OrbitAccent(
    val label: String,
    val primaryArgb: Long,
    val softSurfaceArgb: Long,
    val inkOnPrimaryArgb: Long,
) {
    BLUE("Blue", 0xFF5B97FFL, 0xFF132240L, 0xFF040B1AL),
    PINK("Pink", 0xFFFF5CA8L, 0xFF341225L, 0xFF14030CL),
    PURPLE("Purple", 0xFFA67BFFL, 0xFF24173DL, 0xFF0E071DL),
    TEAL("Teal", 0xFF2CE6C8L, 0xFF0F2E2AL, 0xFF041512L),
    ;

    fun next(): OrbitAccent {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

object OrbitPaletteTokens {
    const val BG_PRIMARY = 0xFF000000L
    const val BG_ELEVATED = 0xFF0A0B0EL
    const val SURFACE = 0xFF121318L
    const val SURFACE_MUTED = 0xFF1A1C24L
    const val HAIRLINE = 0x24FFFFFFL

    const val TEXT_PRIMARY = 0xFFF5F6FAL
    const val TEXT_SECONDARY = 0xFFA1A7B5L
    const val TEXT_MUTED = 0xFF8890A0L

    const val SUCCESS = 0xFF30D158L
    const val WARNING = 0xFFFFD60AL
    const val DANGER = 0xFFFF453AL
}

object OrbitMotion {
    fun isReduced(context: Context): Boolean = runCatching {
        Settings.Global.getFloat(
            context.applicationContext.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) <= 0f
    }.getOrDefault(false)
}

object OrbitThemeStore {
    private const val PREFS_NAME = "orbit_theme_prefs"
    private const val KEY_ACCENT = "accent_name"

    fun load(context: Context): OrbitAccent {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACCENT, OrbitAccent.BLUE.name)
        return OrbitAccent.entries.firstOrNull { it.name == raw } ?: OrbitAccent.BLUE
    }

    fun save(context: Context, accent: OrbitAccent) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACCENT, accent.name)
            .apply()
    }
}
