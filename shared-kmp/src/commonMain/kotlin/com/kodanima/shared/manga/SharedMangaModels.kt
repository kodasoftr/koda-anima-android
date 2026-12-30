package com.kodanima.shared.manga

/**
 * Pure-Kotlin Manga Studio models shared identically by Android (`:app`), Windows, and Linux (`:desktop-app`).
 * Zero `android.*` / `java.awt.*` dependencies.
 */
enum class SharedMangaPagePreset(
    val id: String,
    val labelPt: String,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int
) {
    B4_MANGA("B4_MANGA", "B4 Mangá Profissional", 2150, 3035, 300),
    A4_COMIC("A4_COMIC", "A4 HQ Ocidental", 2480, 3508, 300),
    A5_DOUJIN("A5_DOUJIN", "A5 Doujinshi", 1748, 2480, 300),
    WEBTOON("WEBTOON", "Webtoon / Manhwa", 800, 2400, 150),
    SQUARE("SQUARE", "Tirinha Quadrada", 1400, 1400, 200);

    companion object {
        fun fromId(id: String?): SharedMangaPagePreset =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: A4_COMIC
    }
}

enum class SharedMangaLayerKind(val id: String, val labelPt: String) {
    SKETCH("SKETCH", "Rascunho (Azul)"),
    INK("INK", "Arte-Final (Tinta)"),
    TONE("TONE", "Retícula (Tone)"),
    COLOR("COLOR", "Cor / Sombra"),
    BALLOON("BALLOON", "Balões")
}

enum class SharedMangaTonePattern(val id: String, val labelPt: String) {
    NONE("NONE", "Nenhum"),
    DOTS("DOTS", "Pontos Clássicos"),
    HORIZONTAL_LINES("HORIZONTAL_LINES", "Linhas Horizontais"),
    DIAGONAL_LINES("DIAGONAL_LINES", "Linhas Diagonais"),
    CROSSHATCH("CROSSHATCH", "Hachura Cruzada"),
    SPEED_LINES("SPEED_LINES", "Linhas de Velocidade");

    companion object {
        fun fromId(id: String?): SharedMangaTonePattern =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: DOTS
    }
}

enum class SharedMangaBalloonStyle(val id: String, val labelPt: String) {
    OVAL("OVAL", "Oval"),
    CLOUD("CLOUD", "Pensamento / Nuvem"),
    BURST("BURST", "Grito / Explosão"),
    RECT("RECT", "Narração"),
    DASHED("DASHED", "Sussurro");

    companion object {
        fun fromId(id: String?): SharedMangaBalloonStyle =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: OVAL
    }
}

enum class SharedMangaKomaTemplate(val id: String, val labelPt: String) {
    SINGLE_SPLASH("SINGLE_SPLASH", "1 Quadro (Splash)"),
    TWO_HORIZONTAL("TWO_HORIZONTAL", "2 Horizontais"),
    THREE_CLASSIC("THREE_CLASSIC", "3 Clássico"),
    FOUR_YONKOMA("FOUR_YONKOMA", "4 Yonkoma"),
    FIVE_ACTION("FIVE_ACTION", "5 Ação"),
    SIX_GRID("SIX_GRID", "6 Grade (2×3)")
}

data class SharedKomaRect(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val tonePattern: String = SharedMangaTonePattern.NONE.id,
    val toneDensity: Float = 0.25f
)
