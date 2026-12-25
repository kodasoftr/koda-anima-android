package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import com.example.model.CutOutTweenType
import com.example.model.WorkspaceUiTheme

/**
 * Builds authentic, mode-specific classic desktop menu bars across studio modes (except Clip Neo):
 * - **Tony Mode**: `File | Edit | View | Play | Insert | Scene | Drawing | Animation | Windows | Help`
 * - **Clip Mode**: `File | Edit | Story(P) | Animation | Layer | Select | View | Filter | Window | Help`
 * - **Flax Neo**: `File | Edit | View | Insert | Modify | Control | Window | Help`
 *
 * Includes real contextual `enabled` states (selection/undo/redo/layer count), section headers,
 * action icons, shortcut hints, and full original-studio command coverage.
 */
fun buildDesktopMenusForTheme(
    workspaceTheme: WorkspaceUiTheme,
    studioParams: DesktopStudioParams,
    onionSkinEnabled: Boolean,
    lightTableEnabled: Boolean,
    mirrorHorizontal: Boolean,
    gridEnabled: Boolean,
    flaxTimelineOnTop: Boolean,
    tonyShowXsheet: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    fps: Int,
    tweenType: CutOutTweenType,
    onUpdateStudio: (DesktopStudioParams) -> Unit,
    onNewFrame: () -> Unit,
    onDuplicateFrame: () -> Unit,
    onDeleteFrame: () -> Unit,
    onClearFrame: () -> Unit,
    onSave: () -> Unit,
    onExport: () -> Unit,
    onOpenProjectSettings: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCutSelection: () -> Unit,
    onCopySelection: () -> Unit,
    onPasteSelection: () -> Unit,
    onFlipSelectionH: () -> Unit,
    onFlipSelectionV: () -> Unit,
    onAddLayer: () -> Unit,
    onDuplicateLayer: () -> Unit,
    onClearLayer: () -> Unit,
    onDeleteLayer: () -> Unit,
    onOpenLayersDialog: () -> Unit,
    onClearSelection: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleFlipH: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleOnion: () -> Unit,
    onToggleLightTable: () -> Unit,
    onTogglePlay: () -> Unit,
    onSetFps: (Int) -> Unit,
    onAddPeg: () -> Unit,
    onToggleXsheet: () -> Unit,
    onToggleFlaxTimelineTop: () -> Unit,
    onCycleTween: () -> Unit,
    onOpenSymbols: () -> Unit,
    onOpenProStudio: () -> Unit,
    onOpenColorTheme: () -> Unit,
    onOpenLayoutSwitcher: () -> Unit,
    onBackHome: () -> Unit,
    onResetDockLayout: () -> Unit = {},
    hasActiveSelection: Boolean = true,
    hasMultipleLayers: Boolean = true,
    onInsertBlankKeyframe: () -> Unit = onNewFrame,
    onExtendFrameSpan: () -> Unit = onDuplicateFrame,
    onAddEffectNode: (String) -> Unit = {},
    onToggleTone: () -> Unit = {},
    onCycleBorderEffect: () -> Unit = {},
    onToggleReferenceLayer: () -> Unit = {},
    onToggleDenseTouch: () -> Unit = {},
    isTouchDensity: Boolean = false,
    onImportBrushes: () -> Unit = {},
    onOpenFilterDialog: () -> Unit = {},
    onApplyStrokeFilter: (String) -> Unit = {},
    onApplyQuickPostEffect: (String) -> Unit = {},
    onToggleCamera2D: () -> Unit = {},
    onAddCameraKeyframe: () -> Unit = {},
    onResetCamera: () -> Unit = {},
    onCreateLayerFolder: () -> Unit = {},
    camera2DEnabled: Boolean = false
): List<DesktopMenuSpec> {
    val fileMenu = DesktopMenuSpec(
        title = "File",
        items = listOf(
            DesktopMenuItemSpec("Novo Quadro / Cel", "Ctrl+N", icon = Icons.Default.NoteAdd, onClick = onNewFrame),
            DesktopMenuItemSpec("Salvar Projeto", "Ctrl+S", icon = Icons.Default.Save, onClick = onSave),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Configurações da Tela…", icon = Icons.Default.Settings, onClick = onOpenProjectSettings),
            DesktopMenuItemSpec("Importar Pincéis (.kpp / .sut / .abr)…", icon = Icons.Default.Add, onClick = onImportBrushes),
            DesktopMenuItemSpec("Exportar Vídeo / GIF / PNG…", "Ctrl+E", icon = Icons.Default.IosShare, onClick = onExport),
            DesktopMenuItemSpec("Pro Studio (SVG/APNG/ZIP)…", icon = Icons.Default.Tune, onClick = onOpenProStudio),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Voltar à Tela Inicial", onClick = onBackHome)
        )
    )

    val editMenu = DesktopMenuSpec(
        title = "Edit",
        items = listOf(
            DesktopMenuItemSpec("Desfazer", "Ctrl+Z", enabled = canUndo, icon = Icons.AutoMirrored.Filled.Undo, onClick = onUndo),
            DesktopMenuItemSpec("Refazer", "Ctrl+Y", enabled = canRedo, icon = Icons.AutoMirrored.Filled.Redo, onClick = onRedo),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Área de Transferência", isSectionHeader = true),
            DesktopMenuItemSpec("Recortar Seleção", "Ctrl+X", enabled = hasActiveSelection, icon = Icons.Default.ContentCut, onClick = onCutSelection),
            DesktopMenuItemSpec("Copiar Seleção", "Ctrl+C", enabled = hasActiveSelection, icon = Icons.Default.ContentCopy, onClick = onCopySelection),
            DesktopMenuItemSpec("Colar Seleção", "Ctrl+V", icon = Icons.Default.ContentPaste, onClick = onPasteSelection),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Transformar & Limpar", isSectionHeader = true),
            DesktopMenuItemSpec("Espelhar Seleção Horizontal", enabled = hasActiveSelection, icon = Icons.Default.Flip, onClick = onFlipSelectionH),
            DesktopMenuItemSpec("Espelhar Seleção Vertical", enabled = hasActiveSelection, onClick = onFlipSelectionV),
            DesktopMenuItemSpec("Limpar Camada Ativa", "Del", icon = Icons.Default.Delete, onClick = onClearLayer),
            DesktopMenuItemSpec("Limpar Quadro Atual", onClick = onClearFrame),
            DesktopMenuItemSpec("Duplicar Quadro / Cel", "F6", onClick = onDuplicateFrame),
            DesktopMenuItemSpec("Duplicar Camada Ativa", onClick = onDuplicateLayer),
            DesktopMenuItemSpec("Resetar Transformação / Zoom", "Ctrl+0", icon = Icons.Default.CenterFocusStrong, onClick = onResetZoom),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Propriedades da Tela…", icon = Icons.Default.Settings, onClick = onOpenProjectSettings),
            DesktopMenuItemSpec("Preferências / Temas (3 Rodas)…", icon = Icons.Default.Palette, onClick = onOpenColorTheme),
            DesktopMenuItemSpec("Densidade Toque (Alvos Maiores)", checked = isTouchDensity, onClick = onToggleDenseTouch),
            DesktopMenuItemSpec("Trocar Modo de Interface…", icon = Icons.Default.DashboardCustomize, onClick = onOpenLayoutSwitcher)
        )
    )

    val viewMenu = DesktopMenuSpec(
        title = "View",
        items = listOf(
            DesktopMenuItemSpec("Resetar Zoom / Centralizar", "Ctrl+0", icon = Icons.Default.CenterFocusStrong, onClick = onResetZoom),
            DesktopMenuItemSpec("Espelhar Horizontalmente", "H", checked = mirrorHorizontal, icon = Icons.Default.Flip, onClick = onToggleFlipH),
            DesktopMenuItemSpec("Grade / Régua", "G", checked = gridEnabled, icon = Icons.Default.GridOn, onClick = onToggleGrid),
            DesktopMenuItemSpec("Onion Skin", "O", checked = onionSkinEnabled, icon = Icons.Default.Visibility, onClick = onToggleOnion),
            DesktopMenuItemSpec("Light Table", checked = lightTableEnabled, icon = Icons.Default.Lightbulb, onClick = onToggleLightTable)
        )
    )

    val helpMenu = DesktopMenuSpec(
        title = "Help",
        items = listOf(
            DesktopMenuItemSpec("Pro Studio & Busca Rápida", icon = Icons.Default.Tune, onClick = onOpenProStudio),
            DesktopMenuItemSpec("Trocar Tema / Preto OLED / Cinza Claro…", icon = Icons.Default.Palette, onClick = onOpenColorTheme),
            DesktopMenuItemSpec("Trocar Modo (${workspaceTheme.labelPt})…", icon = Icons.Default.DashboardCustomize, onClick = onOpenLayoutSwitcher)
        )
    )

    // Mode-authentic menu structures!
    return when (workspaceTheme) {
        WorkspaceUiTheme.TONY_MODE -> listOf(
            fileMenu,
            editMenu,
            viewMenu,
            DesktopMenuSpec(
                title = "Play",
                items = listOf(
                    DesktopMenuItemSpec("Play / Pause", "Space", icon = Icons.Default.PlayArrow, onClick = onTogglePlay),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("12 fps", checked = fps == 12) { onSetFps(12) },
                    DesktopMenuItemSpec("15 fps", checked = fps == 15) { onSetFps(15) },
                    DesktopMenuItemSpec("24 fps", checked = fps == 24) { onSetFps(24) }
                )
            ),
            DesktopMenuSpec(
                title = "Insert",
                items = listOf(
                    DesktopMenuItemSpec("Novo Peg (+ Peg)", "Ctrl+P", icon = Icons.Default.Hub, onClick = onAddPeg),
                    DesktopMenuItemSpec("Nova Camada Drawing", icon = Icons.Default.Add, onClick = onAddLayer),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Nós de Efeito", isSectionHeader = true),
                    DesktopMenuItemSpec("+ Cutter", onClick = { onAddEffectNode("CUTTER") }),
                    DesktopMenuItemSpec("+ Composite", onClick = { onAddEffectNode("COMPOSITE") }),
                    DesktopMenuItemSpec("+ Blur", onClick = { onAddEffectNode("BLUR") }),
                    DesktopMenuItemSpec("+ Glow", onClick = { onAddEffectNode("GLOW") }),
                    DesktopMenuItemSpec("+ Shadow", onClick = { onAddEffectNode("SHADOW") }),
                    DesktopMenuItemSpec("+ Colour-Scale", onClick = { onAddEffectNode("COLOUR_SCALE") })
                )
            ),
            DesktopMenuSpec(
                title = "Scene",
                items = listOf(
                    DesktopMenuItemSpec("Configurações da Cena…", icon = Icons.Default.Settings, onClick = onOpenProjectSettings),
                    DesktopMenuItemSpec("Alternar Xsheet / Timeline", checked = tonyShowXsheet, onClick = onToggleXsheet),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Novo Quadro", "F7", onClick = onNewFrame),
                    DesktopMenuItemSpec("Duplicar Quadro / Key", "F6", onClick = onDuplicateFrame),
                    DesktopMenuItemSpec("Remover Quadro", onClick = onDeleteFrame)
                )
            ),
            DesktopMenuSpec(
                title = "Drawing",
                items = listOf(
                    DesktopMenuItemSpec("Limpar Desenho Atual", onClick = onClearFrame),
                    DesktopMenuItemSpec("Duplicar Desenho", onClick = onDuplicateFrame),
                    DesktopMenuItemSpec("Onion Skin", "O", checked = onionSkinEnabled, icon = Icons.Default.Visibility, onClick = onToggleOnion),
                    DesktopMenuItemSpec("Light Table", checked = lightTableEnabled, icon = Icons.Default.Lightbulb, onClick = onToggleLightTable),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Gerenciar Camadas / Art Layers…", icon = Icons.Default.Layers, onClick = onOpenLayersDialog)
                )
            ),
            DesktopMenuSpec(
                title = "Animation",
                items = listOf(
                    DesktopMenuItemSpec("Alternar Tween (${tweenType.labelPt})", onClick = onCycleTween),
                    DesktopMenuItemSpec("Inserir Novo Peg", "Ctrl+P", onClick = onAddPeg),
                    DesktopMenuItemSpec("Estender Exposição (+1)", "F5", onClick = onExtendFrameSpan),
                    DesktopMenuItemSpec("Limpar Camada Ativa", onClick = onClearLayer)
                )
            ),
            DesktopMenuSpec(
                title = "Windows",
                items = listOf(
                    DesktopMenuItemSpec("Alternar Xsheet / Timeline", checked = tonyShowXsheet, onClick = onToggleXsheet),
                    DesktopMenuItemSpec("Timeline", checked = studioParams.showTimeline) {
                        onUpdateStudio(studioParams.copy(showTimeline = !studioParams.showTimeline))
                    },
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Restaurar Painéis Padrão") {
                        onUpdateStudio(studioParams.copy(showTimeline = true))
                        onResetDockLayout()
                    }
                )
            ),
            helpMenu
        )

        WorkspaceUiTheme.FLAX_NEO -> listOf(
            fileMenu,
            editMenu,
            viewMenu,
            DesktopMenuSpec(
                title = "Insert",
                items = listOf(
                    DesktopMenuItemSpec("Keyframe", "F6", icon = Icons.Default.Add, onClick = onDuplicateFrame),
                    DesktopMenuItemSpec("Blank Keyframe", "F7", onClick = onInsertBlankKeyframe),
                    DesktopMenuItemSpec("Estender Frame (Span)", "F5", onClick = onExtendFrameSpan),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Símbolo / Biblioteca…", "Ctrl+L", icon = Icons.Default.Movie, onClick = onOpenSymbols),
                    DesktopMenuItemSpec("Nova Camada", icon = Icons.Default.Layers, onClick = onAddLayer)
                )
            ),
            DesktopMenuSpec(
                title = "Modify",
                items = listOf(
                    DesktopMenuItemSpec("Documento / Palco…", icon = Icons.Default.Settings, onClick = onOpenProjectSettings),
                    DesktopMenuItemSpec("Alternar Tween (${tweenType.labelPt})", onClick = onCycleTween),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Camada", isSectionHeader = true),
                    DesktopMenuItemSpec("Duplicar Camada", onClick = onDuplicateLayer),
                    DesktopMenuItemSpec("Limpar Camada", onClick = onClearLayer),
                    DesktopMenuItemSpec("Excluir Camada", enabled = hasMultipleLayers, onClick = onDeleteLayer),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Transformação", isSectionHeader = true),
                    DesktopMenuItemSpec("Espelhar Horizontal", enabled = hasActiveSelection, onClick = onFlipSelectionH),
                    DesktopMenuItemSpec("Espelhar Vertical", enabled = hasActiveSelection, onClick = onFlipSelectionV),
                    DesktopMenuItemSpec("Desmarcar Tudo", "Ctrl+D", enabled = hasActiveSelection, onClick = onClearSelection)
                )
            ),
            DesktopMenuSpec(
                title = "Control",
                items = listOf(
                    DesktopMenuItemSpec("Play / Pause", "Space", icon = Icons.Default.PlayArrow, onClick = onTogglePlay),
                    DesktopMenuItemSpec("Onion Skin", "O", checked = onionSkinEnabled, icon = Icons.Default.Visibility, onClick = onToggleOnion),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("12 fps", checked = fps == 12) { onSetFps(12) },
                    DesktopMenuItemSpec("24 fps", checked = fps == 24) { onSetFps(24) },
                    DesktopMenuItemSpec("30 fps", checked = fps == 30) { onSetFps(30) }
                )
            ),
            DesktopMenuSpec(
                title = "Window",
                items = listOf(
                    DesktopMenuItemSpec("Biblioteca de Símbolos", "Ctrl+L", onClick = onOpenSymbols),
                    DesktopMenuItemSpec("Timeline no Topo", checked = flaxTimelineOnTop, onClick = onToggleFlaxTimelineTop),
                    DesktopMenuItemSpec("Timeline Visível", checked = studioParams.showTimeline) {
                        onUpdateStudio(studioParams.copy(showTimeline = !studioParams.showTimeline))
                    },
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Restaurar Painéis Padrão") {
                        onUpdateStudio(studioParams.copy(showTimeline = true))
                        onResetDockLayout()
                    }
                )
            ),
            helpMenu
        )

        else -> listOf(
            // CLIP_MODE (and fallback) authentic menu layout
            fileMenu,
            editMenu,
            DesktopMenuSpec(
                title = "Story(P)",
                items = listOf(
                    DesktopMenuItemSpec("Novo Cel / Quadro", "F7", onClick = onNewFrame),
                    DesktopMenuItemSpec("Duplicar Cel / Keyframe", "F6", onClick = onDuplicateFrame),
                    DesktopMenuItemSpec("Remover Cel / Quadro", onClick = onDeleteFrame),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Configurações da Página…", icon = Icons.Default.Settings, onClick = onOpenProjectSettings)
                )
            ),
            DesktopMenuSpec(
                title = "Animation",
                items = listOf(
                    DesktopMenuItemSpec("Play / Pause", "Space", icon = Icons.Default.PlayArrow, onClick = onTogglePlay),
                    DesktopMenuItemSpec("Novo Animation Cel", "+ Cel", onClick = onNewFrame),
                    DesktopMenuItemSpec("Duplicar Cel / Keyframe", "F6", onClick = onDuplicateFrame),
                    DesktopMenuItemSpec("Excluir Cel", onClick = onDeleteFrame),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Câmera 2D", isSectionHeader = true),
                    DesktopMenuItemSpec("Ativar Câmera 2D", checked = camera2DEnabled, onClick = onToggleCamera2D),
                    DesktopMenuItemSpec("Adicionar Keyframe de Câmera", onClick = onAddCameraKeyframe),
                    DesktopMenuItemSpec("Resetar Câmera no Quadro", onClick = onResetCamera),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Enable Onion Skin", checked = onionSkinEnabled, icon = Icons.Default.Visibility, onClick = onToggleOnion),
                    DesktopMenuItemSpec("Light Table", checked = lightTableEnabled, icon = Icons.Default.Lightbulb, onClick = onToggleLightTable),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("12 fps", checked = fps == 12) { onSetFps(12) },
                    DesktopMenuItemSpec("15 fps", checked = fps == 15) { onSetFps(15) },
                    DesktopMenuItemSpec("24 fps", checked = fps == 24) { onSetFps(24) }
                )
            ),
            DesktopMenuSpec(
                title = "Layer",
                items = listOf(
                    DesktopMenuItemSpec("Nova Camada Raster", icon = Icons.Default.Add, onClick = onAddLayer),
                    DesktopMenuItemSpec("Nova Pasta de Camadas", icon = Icons.Default.Layers, onClick = onCreateLayerFolder),
                    DesktopMenuItemSpec("Duplicar Camada", icon = Icons.Default.ContentCopy, onClick = onDuplicateLayer),
                    DesktopMenuItemSpec("Limpar Camada", onClick = onClearLayer),
                    DesktopMenuItemSpec("Excluir Camada Ativa", enabled = hasMultipleLayers, icon = Icons.Default.Delete, onClick = onDeleteLayer),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Propriedades da Camada", isSectionHeader = true),
                    DesktopMenuItemSpec("Alternar Border Effect (Edge/Watercolor)", onClick = onCycleBorderEffect),
                    DesktopMenuItemSpec("Alternar Retícula / Tone", onClick = onToggleTone),
                    DesktopMenuItemSpec("Alternar Reference Layer", onClick = onToggleReferenceLayer),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Gerenciador Completo…", icon = Icons.Default.Layers, onClick = onOpenLayersDialog)
                )
            ),
            DesktopMenuSpec(
                title = "Select",
                items = listOf(
                    DesktopMenuItemSpec("Desmarcar Tudo", "Ctrl+D", enabled = hasActiveSelection, icon = Icons.Default.SelectAll, onClick = onClearSelection),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Copiar Seleção", "Ctrl+C", enabled = hasActiveSelection, icon = Icons.Default.ContentCopy, onClick = onCopySelection),
                    DesktopMenuItemSpec("Colar Seleção", "Ctrl+V", icon = Icons.Default.ContentPaste, onClick = onPasteSelection),
                    DesktopMenuItemSpec("Recortar Seleção", "Ctrl+X", enabled = hasActiveSelection, icon = Icons.Default.ContentCut, onClick = onCutSelection),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Espelhar Horizontal", enabled = hasActiveSelection, onClick = onFlipSelectionH),
                    DesktopMenuItemSpec("Espelhar Vertical", enabled = hasActiveSelection, onClick = onFlipSelectionV)
                )
            ),
            viewMenu,
            DesktopMenuSpec(
                title = "Filter",
                items = listOf(
                    DesktopMenuItemSpec("Ajustes de Filtros e Efeitos…", icon = Icons.Default.Tune, onClick = onOpenFilterDialog),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Efeitos de Imagem", isSectionHeader = true),
                    DesktopMenuItemSpec("Desfoque Radial (Blur)", onClick = { onApplyQuickPostEffect("BLUR") }),
                    DesktopMenuItemSpec("Brilho / Glow (Bloom)", onClick = { onApplyQuickPostEffect("BLOOM") }),
                    DesktopMenuItemSpec("Vinheta", onClick = { onApplyQuickPostEffect("VIGNETTE") }),
                    DesktopMenuItemSpec("Aberração Cromática", onClick = { onApplyQuickPostEffect("CHROMATIC") }),
                    DesktopMenuItemSpec("Granulação / Ruído", onClick = { onApplyQuickPostEffect("GRAIN") }),
                    DesktopMenuItemSpec("Sépia", onClick = { onApplyQuickPostEffect("SEPIA") }),
                    DesktopMenuItemSpec("Alto Contraste", onClick = { onApplyQuickPostEffect("CONTRAST") }),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Camada & Traço", isSectionHeader = true),
                    DesktopMenuItemSpec("Inverter Cores da Camada", onClick = { onApplyStrokeFilter("INVERT") }),
                    DesktopMenuItemSpec("Escala de Cinza", onClick = { onApplyStrokeFilter("GRAYSCALE") }),
                    DesktopMenuItemSpec("Limpar Ruído / Suavizar Traços", onClick = { onApplyStrokeFilter("REMOVE_DUST") }),
                    DesktopMenuItemSpec("Reforçar Opacidade do Traço", onClick = { onApplyStrokeFilter("BOOST_OPACITY") }),
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Estabilização", isSectionHeader = true),
                    DesktopMenuItemSpec("Stabilization +10", onClick = {
                        onUpdateStudio(studioParams.copy(stabilization = (studioParams.stabilization + 10).coerceAtMost(100)))
                    }),
                    DesktopMenuItemSpec("Stabilization -10", onClick = {
                        onUpdateStudio(studioParams.copy(stabilization = (studioParams.stabilization - 10).coerceAtLeast(0)))
                    }),
                    DesktopMenuItemSpec("Anti-Aliasing: Médio", checked = studioParams.antiAliasingLevel == 2) {
                        onUpdateStudio(studioParams.copy(antiAliasingLevel = 2))
                    },
                    DesktopMenuItemSpec("Anti-Aliasing: Forte", checked = studioParams.antiAliasingLevel == 3) {
                        onUpdateStudio(studioParams.copy(antiAliasingLevel = 3))
                    },
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Pro Studio…", icon = Icons.Default.Tune, onClick = onOpenProStudio)
                )
            ),
            DesktopMenuSpec(
                title = "Window",
                items = listOf(
                    DesktopMenuItemSpec("Command Bar", checked = studioParams.showCommandBar) {
                        onUpdateStudio(studioParams.copy(showCommandBar = !studioParams.showCommandBar))
                    },
                    DesktopMenuItemSpec("Sub Tool", checked = studioParams.showSubTool) {
                        onUpdateStudio(studioParams.copy(showSubTool = !studioParams.showSubTool))
                    },
                    DesktopMenuItemSpec("Tool Property", checked = studioParams.showToolProperty) {
                        onUpdateStudio(studioParams.copy(showToolProperty = !studioParams.showToolProperty))
                    },
                    DesktopMenuItemSpec("Color Wheel", checked = studioParams.showColorWheel) {
                        onUpdateStudio(studioParams.copy(showColorWheel = !studioParams.showColorWheel))
                    },
                    DesktopMenuItemSpec("Navigator", checked = studioParams.showNavigator) {
                        onUpdateStudio(studioParams.copy(showNavigator = !studioParams.showNavigator))
                    },
                    DesktopMenuItemSpec("Layer", checked = studioParams.showLayers) {
                        onUpdateStudio(studioParams.copy(showLayers = !studioParams.showLayers))
                    },
                    DesktopMenuItemSpec("Timeline", checked = studioParams.showTimeline) {
                        onUpdateStudio(studioParams.copy(showTimeline = !studioParams.showTimeline))
                    },
                    DesktopMenuItemSpec("", isDivider = true),
                    DesktopMenuItemSpec("Restaurar Painéis Padrão") {
                        onUpdateStudio(
                            studioParams.copy(
                                showCommandBar = true,
                                showSubTool = true,
                                showToolProperty = true,
                                showColorWheel = true,
                                showNavigator = true,
                                showLayers = true,
                                showTimeline = true
                            )
                        )
                        onResetDockLayout()
                    }
                )
            ),
            helpMenu
        )
    }
}
