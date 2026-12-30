package com.kodanima.shared.canvas

/**
 * Pure-Kotlin cross-platform workspace extras shared identically across Android (`:app`), Windows, and Linux (`:desktop-app`):
 * - Complete Keyboard Shortcut registry
 * - Searchable Command Palette (`Ctrl+K`) catalog
 * - Multi-language UI catalog (`pt-BR`, `en`, `es`, `ja`)
 * - 3-Wheel Custom Theme color resolver
 */
data class SharedShortcutDef(
    val keys: String,
    val labelPt: String,
    val categoryPt: String
)

data class SharedCommandItem(
    val id: String,
    val labelPt: String,
    val categoryPt: String,
    val shortcut: String = ""
)

enum class SharedAppLanguage(val code: String, val label: String) {
    PT_BR("pt-BR", "Português (BR)"),
    EN("en", "English"),
    ES("es", "Español"),
    JA("ja", "日本語")
}

data class SharedThreeWheelTheme(
    val bgHue: Float = 260f,
    val bgSat: Float = 0.65f,
    val bgVal: Float = 0.08f,
    val panelHue: Float = 260f,
    val panelSat: Float = 0.55f,
    val panelVal: Float = 0.15f,
    val accentHue: Float = 258f,
    val accentSat: Float = 0.44f,
    val accentVal: Float = 0.86f
) {
    fun bgHex(): Long = SharedCanvasGeometry.hsvToArgb(bgHue, bgSat, bgVal, 1f).toLong() and 0xFFFFFFFFL
    fun panelHex(): Long = SharedCanvasGeometry.hsvToArgb(panelHue, panelSat, panelVal, 1f).toLong() and 0xFFFFFFFFL
    fun accentHex(): Long = SharedCanvasGeometry.hsvToArgb(accentHue, accentSat, accentVal, 1f).toLong() and 0xFFFFFFFFL
}

object SharedWorkspaceExtras {

    val DEFAULT_SHORTCUTS: List<SharedShortcutDef> = listOf(
        SharedShortcutDef("Ctrl+K", "Abrir Paleta de Comandos", "Geral"),
        SharedShortcutDef("Ctrl+S", "Salvar Projeto", "Geral"),
        SharedShortcutDef("Ctrl+Z / Ctrl+Y", "Desfazer / Refazer", "Geral"),
        SharedShortcutDef("Tab", "Alternar Modo Zen (Tela Limpa)", "Visualização"),
        SharedShortcutDef("Q", "Abrir Paleta Rápida de Cores", "Cores"),
        SharedShortcutDef("B", "Abrir Brush Studio", "Ferramentas"),
        SharedShortcutDef("P", "Caneta", "Ferramentas"),
        SharedShortcutDef("C", "Caneta Bézier", "Ferramentas"),
        SharedShortcutDef("E", "Borracha", "Ferramentas"),
        SharedShortcutDef("G", "Balde de Tinta", "Ferramentas"),
        SharedShortcutDef("W", "Varinha Mágica", "Ferramentas"),
        SharedShortcutDef("V", "Seleção / Mover Traço", "Ferramentas"),
        SharedShortcutDef("L", "Laço de Recorte", "Ferramentas"),
        SharedShortcutDef("I", "Conta-Gotas", "Ferramentas"),
        SharedShortcutDef("T", "Texto", "Ferramentas"),
        SharedShortcutDef("K", "Rig 2D (Bones FK)", "Animação"),
        SharedShortcutDef("U / R / O", "Linha / Retângulo / Círculo", "Formas"),
        SharedShortcutDef("[ / ]", "Diminuir / Aumentar Pincel", "Ferramentas"),
        SharedShortcutDef("Space + Arraste", "Mover Canvas (Pan)", "Navegação"),
        SharedShortcutDef("Scroll", "Zoom no Cursor", "Navegação"),
        SharedShortcutDef("Shift + Arraste", "Forma Proporcional / Pan 3D", "Navegação"),
        SharedShortcutDef("0", "Resetar Zoom / Pan / Rotação", "Navegação"),
        SharedShortcutDef("F5", "Aumentar Hold do Quadro", "Linha do Tempo"),
        SharedShortcutDef("F6 / F7", "Duplicar / Novo Quadro", "Linha do Tempo"),
        SharedShortcutDef("F12", "Exportar Vídeo / GIF / PNG", "Exportação")
    )

    val DEFAULT_COMMANDS: List<SharedCommandItem> = listOf(
        SharedCommandItem("save", "Salvar Projeto", "Arquivo", "Ctrl+S"),
        SharedCommandItem("export_video", "Exportar Vídeo / GIF / PNG", "Arquivo", "F12"),
        SharedCommandItem("project_props", "Propriedades do Projeto (Resolução/FPS)", "Arquivo"),
        SharedCommandItem("open_manga", "Ir para Manga Studio Pro", "Módulos"),
        SharedCommandItem("open_3d", "Ir para Studio 3D", "Módulos"),
        SharedCommandItem("open_lan", "Rede LAN / Cooperação Multiplataforma", "Rede"),
        SharedCommandItem("open_settings", "Configurações & 12 Temas", "Geral"),
        SharedCommandItem("brush_studio", "Abrir Brush Studio", "Ferramentas", "B"),
        SharedCommandItem("color_picker", "Seletor de Cor (HSV)", "Cores"),
        SharedCommandItem("quick_palette", "Paleta Rápida", "Cores", "Q"),
        SharedCommandItem("paper_texture", "Textura de Papel / Grades", "Canvas"),
        SharedCommandItem("filters", "Filtros de Cor & Expressão", "Cor"),
        SharedCommandItem("expr_cycle", "Alternar Expressão (Cor / Cinza / Mono)", "Cor"),
        SharedCommandItem("rig_bones", "Rig 2D (Bones FK)", "Animação", "K"),
        SharedCommandItem("lipsync_camera", "Lip-Sync (WAV) & Câmera 2D Keyframes", "Animação"),
        SharedCommandItem("symbols", "Biblioteca de Símbolos / Cut-Out", "Animação"),
        SharedCommandItem("layers", "Mostrar / Ocultar Painel de Camadas", "Canvas"),
        SharedCommandItem("toggle_onion", "Alternar Onion Skin", "Animação"),
        SharedCommandItem("toggle_mirror", "Alternar Espelho Horizontal", "Canvas"),
        SharedCommandItem("toggle_rulers", "Alternar Guias / Terços", "Canvas"),
        SharedCommandItem("three_wheel", "Editor de Tema 3 Rodas", "Tema"),
        SharedCommandItem("shortcuts", "Ver Todos os Atalhos", "Ajuda"),
        SharedCommandItem("zen_mode", "Alternar Modo Zen", "Visualização", "Tab")
    )

    fun uiLabel(lang: SharedAppLanguage, key: String): String = when (lang) {
        SharedAppLanguage.PT_BR -> when (key) {
            "home_anim" -> "Animação 2D (.koda2d)"
            "home_manga" -> "Manga Studio (.khq)"
            "home_3d" -> "Studio 3D"
            "settings" -> "Configurações"
            "network" -> "Rede LAN / Online"
            "export" -> "Exportar"
            "save" -> "Salvar"
            "back" -> "Voltar"
            "language" -> "Idioma"
            "themes" -> "12 Temas de Cores"
            "three_wheel" -> "Editor de Tema 3 Rodas"
            else -> key
        }
        SharedAppLanguage.EN -> when (key) {
            "home_anim" -> "2D Animation (.koda2d)"
            "home_manga" -> "Manga Studio (.khq)"
            "home_3d" -> "3D Studio"
            "settings" -> "Settings"
            "network" -> "LAN / Online Network"
            "export" -> "Export"
            "save" -> "Save"
            "back" -> "Back"
            "language" -> "Language"
            "themes" -> "12 Color Themes"
            "three_wheel" -> "3-Wheel Theme Editor"
            else -> key
        }
        SharedAppLanguage.ES -> when (key) {
            "home_anim" -> "Animación 2D (.koda2d)"
            "home_manga" -> "Manga Studio (.khq)"
            "home_3d" -> "Estudio 3D"
            "settings" -> "Ajustes"
            "network" -> "Red LAN / Online"
            "export" -> "Exportar"
            "save" -> "Guardar"
            "back" -> "Volver"
            "language" -> "Idioma"
            "themes" -> "12 Temas de Color"
            "three_wheel" -> "Editor de Tema 3 Ruedas"
            else -> key
        }
        SharedAppLanguage.JA -> when (key) {
            "home_anim" -> "2Dアニメーション (.koda2d)"
            "home_manga" -> "マンガスタジオ (.khq)"
            "home_3d" -> "3Dスタジオ"
            "settings" -> "設定"
            "network" -> "LAN / オンライン"
            "export" -> "書き出し"
            "save" -> "保存"
            "back" -> "戻る"
            "language" -> "言語"
            "themes" -> "12カラーテーマ"
            "three_wheel" -> "3ホイールテーマ編集"
            else -> key
        }
    }
}
