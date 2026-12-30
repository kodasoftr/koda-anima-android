package com.kodanima.shared.canvas

/**
 * Single source of truth for Kodanima's 12 color themes across Android, Windows, and Linux.
 * Pure Kotlin (zero android.* / java.awt.* dependencies) — compiled directly into both
 * `:app` (Android) and `:desktop-app` (Windows & Linux via `:shared-kmp`).
 */
data class SharedThemePreset(
    val id: Int,
    val namePt: String,
    val bgArgb: Long,
    val panelArgb: Long,
    val accentArgb: Long,
    val textArgb: Long,
    val secondaryAccentArgb: Long,
    val isLight: Boolean,
    val taglinePt: String = ""
)

data class SharedResolvedThemeTokens(
    val bgArgb: Long,
    val panelArgb: Long,
    val panelAltArgb: Long,
    val borderArgb: Long,
    val accentArgb: Long,
    val accentFgArgb: Long,
    val secondaryArgb: Long,
    val textArgb: Long,
    val textDimArgb: Long,
    val dangerArgb: Long,
    val isLight: Boolean
)

object SharedThemeCatalog {
    val PRESETS: List<SharedThemePreset> = listOf(
        SharedThemePreset(0, "Roxo Black (Padrão)", 0xFF0A0614, 0xFF171127, 0xFF987EDC, 0xFFEDE7F8, 0xFF00E5FF, false, "Violeta profundo clássico"),
        SharedThemePreset(1, "Pink Vinho", 0xFF26121F, 0xFF341C2B, 0xFFE26CA8, 0xFFF8E8F1, 0xFFFFB74D, false, "Borgonha vibrante com rosé"),
        SharedThemePreset(2, "Branco Gelo Azulado", 0xFFECEFF6, 0xFFFFFFFF, 0xFF3E63B3, 0xFF1B2230, 0xFFE65100, true, "Claro diurno estilo papel"),
        SharedThemePreset(3, "Laranja Amadeirado", 0xFF231912, 0xFF33251B, 0xFFE8964F, 0xFFF9ECDC, 0xFFFFD54F, false, "Estúdio quente em cedro"),
        SharedThemePreset(4, "Ciano Cyber Neon", 0xFF0A1017, 0xFF121C28, 0xFF00E5FF, 0xFFE4F6FF, 0xFFFF4081, false, "Futurista alto contraste"),
        SharedThemePreset(5, "Esmeralda Brasil", 0xFF0C1A13, 0xFF14271E, 0xFF00E676, 0xFFE4F7EC, 0xFFFFD600, false, "Verde criativo e dourado"),
        SharedThemePreset(6, "Azul Meia-Noite", 0xFF0A1124, 0xFF131D3A, 0xFF5C9DFF, 0xFFE5EEFF, 0xFF64FFDA, false, "Cobalto focado para longas sessões"),
        SharedThemePreset(7, "Papel Aquarela", 0xFFF5EFE4, 0xFFFFFDF8, 0xFFB85D3B, 0xFF2A211B, 0xFF2E7D6F, true, "Pergaminho suave anti-fadiga"),
        SharedThemePreset(8, "Carmim Sakura", 0xFF200D14, 0xFF2E141E, 0xFFFF5E7E, 0xFFFDECEF, 0xFFFFB74D, false, "Flor de cerejeira e rubi"),
        SharedThemePreset(9, "Grafite Estúdio Pro", 0xFF15171C, 0xFF20232A, 0xFF4DA6FF, 0xFFE8EBF0, 0xFFA6E22E, false, "Neutro calibrado para cor real"),
        SharedThemePreset(10, "Preto OLED", 0xFF000000, 0xFF0D0D12, 0xFF4FA3FF, 0xFFF4F6FA, 0xFF00E5FF, false, "Preto absoluto para OLED e alto contraste"),
        SharedThemePreset(11, "Cinza Claro PC", 0xFFD6D8DC, 0xFFE6E8EC, 0xFF1473E6, 0xFF1A1D21, 0xFFE65100, true, "Cinza clássico de estúdio desktop")
    )

    fun byId(id: Int): SharedThemePreset = PRESETS.firstOrNull { it.id == id } ?: PRESETS[0]

    fun resolveTokens(
        themeId: Int,
        customBgArgb: Long? = null,
        customPanelArgb: Long? = null,
        customAccentArgb: Long? = null
    ): SharedResolvedThemeTokens {
        val preset = byId(themeId)
        val bg = customBgArgb ?: preset.bgArgb
        val panel = customPanelArgb ?: preset.panelArgb
        val accent = customAccentArgb ?: preset.accentArgb

        val bgLuma = relativeLuma(bg)
        val isLight = bgLuma > 0.55f
        val panelAlt = if (isLight) {
            compositeArgb(0x14000000L, panel)
        } else {
            compositeArgb(0x1AFFFFFFL, panel)
        }
        val border = if (isLight) 0x26000000L else 0x28FFFFFFL
        val accentFg = if (relativeLuma(accent) > 0.58f) 0xFF0A0A10L else 0xFFFFFFFFL
        val text = if (isLight) 0xFF191C24L else preset.textArgb
        val textDim = if (isLight) 0xFF565E70L else ((text and 0x00FFFFFFL) or 0x9E000000L)

        return SharedResolvedThemeTokens(
            bgArgb = bg,
            panelArgb = panel,
            panelAltArgb = panelAlt,
            borderArgb = border,
            accentArgb = accent,
            accentFgArgb = accentFg,
            secondaryArgb = preset.secondaryAccentArgb,
            textArgb = text,
            textDimArgb = textDim,
            dangerArgb = 0xFFFF4F6DL,
            isLight = isLight
        )
    }

    fun relativeLuma(argb: Long): Float {
        val r = ((argb shr 16) and 0xFFL) / 255f
        val g = ((argb shr 8) and 0xFFL) / 255f
        val b = (argb and 0xFFL) / 255f
        return r * 0.299f + g * 0.587f + b * 0.114f
    }

    fun compositeArgb(srcArgb: Long, dstArgb: Long): Long {
        val sa = ((srcArgb shr 24) and 0xFFL) / 255f
        val inv = 1f - sa
        val sr = ((srcArgb shr 16) and 0xFFL).toFloat()
        val sg = ((srcArgb shr 8) and 0xFFL).toFloat()
        val sb = (srcArgb and 0xFFL).toFloat()
        val dr = ((dstArgb shr 16) and 0xFFL).toFloat()
        val dg = ((dstArgb shr 8) and 0xFFL).toFloat()
        val db = (dstArgb and 0xFFL).toFloat()
        val r = (sr * sa + dr * inv).toInt().coerceIn(0, 255)
        val g = (sg * sa + dg * inv).toInt().coerceIn(0, 255)
        val b = (sb * sa + db * inv).toInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }
}
