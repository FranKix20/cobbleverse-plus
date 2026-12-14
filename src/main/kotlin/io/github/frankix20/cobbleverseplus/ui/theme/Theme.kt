package io.github.frankix20.cobbleverseplus.ui.theme

import io.github.frankix20.cobbleverseplus.config.ConfigManager

enum class ThemeStyle { ARCADE, ELEGANT }

/** Todos los colores en ARGB. Ningún módulo usa colores sueltos: todo sale de aquí o de TypePalette. */
data class Theme(
    val style: ThemeStyle,
    val panelBg: Int,
    val panelBgAlt: Int,
    val header: Int,
    val headerEnd: Int,
    val border: Int,
    val borderWidth: Int,
    val radius: Int,
    val highlight: Int,
    val text: Int,
    val textDim: Int,
    val accent: Int,
    val accent2: Int,
    val gold: Int,
    val titleScale: Float,
    val animMs: Long,
    val bouncy: Boolean,
)

object Themes {
    private val ARCADE = Theme(
        style = ThemeStyle.ARCADE,
        panelBg = 0xEE1B1036.toInt(),
        panelBgAlt = 0xF02A1850.toInt(),
        header = 0xFFFF4F8B.toInt(),
        headerEnd = 0xFF7A3CFF.toInt(),
        border = 0xFFFFD23F.toInt(),
        borderWidth = 2,
        radius = 3,
        highlight = 0x80FFFFFF.toInt(),
        text = 0xFFFFFFFF.toInt(),
        textDim = 0xFFC9B8F0.toInt(),
        accent = 0xFFFF4F8B.toInt(),
        accent2 = 0xFF3FD8FF.toInt(),
        gold = 0xFFFFD23F.toInt(),
        titleScale = 1.5f,
        animMs = 280L,
        bouncy = true,
    )

    private val ELEGANT = Theme(
        style = ThemeStyle.ELEGANT,
        panelBg = 0xD00E1116.toInt(),
        panelBgAlt = 0xD8161B22.toInt(),
        header = 0xFF1C2230.toInt(),
        headerEnd = 0xFF121620.toInt(),
        border = 0xFF3A4150.toInt(),
        borderWidth = 1,
        radius = 2,
        highlight = 0x30FFFFFF,
        text = 0xFFE6E8EB.toInt(),
        textDim = 0xFF8B949E.toInt(),
        accent = 0xFF7AA2F7.toInt(),
        accent2 = 0xFFBB9AF7.toInt(),
        gold = 0xFFE0C068.toInt(),
        titleScale = 1.25f,
        animMs = 200L,
        bouncy = false,
    )

    private var cachedRevision = -1
    private var cached: Theme = ARCADE

    fun current(): Theme {
        val rev = ConfigManager.revision
        if (rev != cachedRevision) {
            val cfg = ConfigManager.config
            var t = if (cfg.theme == ThemeStyle.ELEGANT) ELEGANT else ARCADE
            if (cfg.highContrast) {
                t = t.copy(
                    panelBg = 0xF5000000.toInt(),
                    panelBgAlt = 0xF5141414.toInt(),
                    border = 0xFFFFFFFF.toInt(),
                    text = 0xFFFFFFFF.toInt(),
                    textDim = 0xFFDDDDDD.toInt(),
                )
            }
            if (!cfg.animations) t = t.copy(animMs = 0L, bouncy = false)
            cached = t
            cachedRevision = rev
        }
        return cached
    }
}

/** Color principal de cada uno de los 18 tipos, en las dos variantes de tema. */
object TypePalette {
    private val ARCADE: Map<String, Int> = mapOf(
        "normal" to 0xFFC6C6A7, "fire" to 0xFFFF7A2E, "water" to 0xFF3D8BFF,
        "grass" to 0xFF5FD35A, "electric" to 0xFFFFD60A, "ice" to 0xFF7FE6F0,
        "fighting" to 0xFFE0403A, "poison" to 0xFFB45AE0, "ground" to 0xFFE8B45A,
        "flying" to 0xFF9DB4FF, "psychic" to 0xFFFF5C9E, "bug" to 0xFFB2D12A,
        "rock" to 0xFFC9A94A, "ghost" to 0xFF8466D6, "dragon" to 0xFF7A4DFF,
        "dark" to 0xFF6E5A4E, "steel" to 0xFFB8C4D6, "fairy" to 0xFFFF9CE0,
    ).mapValues { it.value.toInt() }

    private val ELEGANT: Map<String, Int> = mapOf(
        "normal" to 0xFF9A9A86, "fire" to 0xFFD9774A, "water" to 0xFF5B8FD9,
        "grass" to 0xFF6FAE6A, "electric" to 0xFFD9BE4A, "ice" to 0xFF86C9CF,
        "fighting" to 0xFFB9504A, "poison" to 0xFF9466B3, "ground" to 0xFFC2A066,
        "flying" to 0xFF8E9FD1, "psychic" to 0xFFD46A93, "bug" to 0xFF9AAE4A,
        "rock" to 0xFFAA9455, "ghost" to 0xFF7766A8, "dragon" to 0xFF6A5AC8,
        "dark" to 0xFF6A5D55, "steel" to 0xFF9DA7B5, "fairy" to 0xFFD493BF,
    ).mapValues { it.value.toInt() }

    fun color(type: String?): Int {
        val theme = Themes.current()
        val key = type?.lowercase() ?: return theme.border
        val map = if (theme.style == ThemeStyle.ARCADE) ARCADE else ELEGANT
        return map[key] ?: theme.border
    }
}
