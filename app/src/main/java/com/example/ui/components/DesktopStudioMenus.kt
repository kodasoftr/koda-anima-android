package com.example.ui.components

import com.example.model.CutOutTweenType
import com.example.model.WorkspaceUiTheme

/**
 * Builds the classic Windows menu bar integrated across all studio modes EXCEPT Clip Nex:
 *   File | Edit | Story(P) | Animation | Layer | Select | View | Filter | Window | Help
 *
 * Includes a complete Clip Mode-style Edit menu (Undo/Redo, Cut/Copy/Paste, Clear Layer/Frame,
 * Flip H/V, Duplicate Frame/Layer, Canvas Properties, Preferences/Themes, and Layout Mode)
 * plus mode-specific commands (Pegs/Xsheet in Tony Mode, F5/F6/F7/Tween/Symbols in Flax Neo).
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
    onResetDockLayout: () -> Unit = {}
): List<DesktopMenuSpec> {
    val fileMenu = DesktopMenuSpec(
        title = "File",
        items = listOf(
            DesktopMenuItemSpec("Novo Quadro / Cel", "Ctrl+N", onClick = onNewFrame),
            DesktopMenuItemSpec("Salvar Projeto", "Ctrl+S", onClick = onSave),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Configurações da Tela…", onClick = onOpenProjectSettings),
            DesktopMenuItemSpec("Exportar Vídeo / GIF / PNG…", "Ctrl+E", onClick = onExport),
            DesktopMenuItemSpec("Pro Studio (SVG/APNG/ZIP)…", onClick = onOpenProStudio),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Voltar à Tela Inicial", onClick = onBackHome)
        )
    )

    // Complete classic Edit menu available in Clip Mode, Tony Mode & Flax Neo
    val editMenu = DesktopMenuSpec(
        title = "Edit",
        items = listOf(
            DesktopMenuItemSpec("Desfazer", "Ctrl+Z", enabled = canUndo, onClick = onUndo),
            DesktopMenuItemSpec("Refazer", "Ctrl+Y", enabled = canRedo, onClick = onRedo),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Recortar Seleção", "Ctrl+X", onClick = onCutSelection),
            DesktopMenuItemSpec("Copiar Seleção", "Ctrl+C", onClick = onCopySelection),
            DesktopMenuItemSpec("Colar Seleção", "Ctrl+V", onClick = onPasteSelection),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Limpar Camada Ativa", "Del", onClick = onClearLayer),
            DesktopMenuItemSpec("Limpar Quadro Atual", onClick = onClearFrame),
            DesktopMenuItemSpec("Duplicar Quadro / Cel", onClick = onDuplicateFrame),
            DesktopMenuItemSpec("Duplicar Camada Ativa", onClick = onDuplicateLayer),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Espelhar Seleção Horizontal", onClick = onFlipSelectionH),
            DesktopMenuItemSpec("Espelhar Seleção Vertical", onClick = onFlipSelectionV),
            DesktopMenuItemSpec("Resetar Transformação / Zoom", "Ctrl+0", onClick = onResetZoom),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Propriedades da Tela…", onClick = onOpenProjectSettings),
            DesktopMenuItemSpec("Preferências / Tema de Cores…", onClick = onOpenColorTheme),
            DesktopMenuItemSpec("Trocar Modo de Interface…", onClick = onOpenLayoutSwitcher)
        )
    )

    val storyOrSceneMenu = DesktopMenuSpec(
        title = if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) "Scene" else "Story(P)",
        items = buildList {
            add(DesktopMenuItemSpec("Novo Cel / Quadro", "F7", onClick = onNewFrame))
            add(DesktopMenuItemSpec("Duplicar Cel / Keyframe", "F6", onClick = onDuplicateFrame))
            add(DesktopMenuItemSpec("Remover Cel / Quadro", onClick = onDeleteFrame))
            if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) {
                add(DesktopMenuItemSpec("", isDivider = true))
                add(DesktopMenuItemSpec("Alternar Xsheet / Timeline", checked = tonyShowXsheet, onClick = onToggleXsheet))
                add(DesktopMenuItemSpec("Inserir Novo Peg (+ Peg)", "Ctrl+P", onClick = onAddPeg))
            }
            if (workspaceTheme == WorkspaceUiTheme.FLAX_NEO) {
                add(DesktopMenuItemSpec("", isDivider = true))
                add(DesktopMenuItemSpec("Biblioteca de Símbolos", "Ctrl+L", onClick = onOpenSymbols))
                add(DesktopMenuItemSpec("Alternar Tween (${tweenType.labelPt})", onClick = onCycleTween))
                add(DesktopMenuItemSpec("Timeline no Topo", checked = flaxTimelineOnTop, onClick = onToggleFlaxTimelineTop))
            }
        }
    )

    val animationMenu = DesktopMenuSpec(
        title = "Animation",
        items = buildList {
            add(DesktopMenuItemSpec("Play / Pause", "Space", onClick = onTogglePlay))
            add(DesktopMenuItemSpec("Novo Animation Cel", "+ Cel", onClick = onNewFrame))
            add(DesktopMenuItemSpec("Duplicar Cel / Keyframe", "F6", onClick = onDuplicateFrame))
            add(DesktopMenuItemSpec("Excluir Cel", onClick = onDeleteFrame))
            if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) {
                add(DesktopMenuItemSpec("Novo Peg (+ Peg)", "Ctrl+P", onClick = onAddPeg))
            }
            if (workspaceTheme == WorkspaceUiTheme.FLAX_NEO) {
                add(DesktopMenuItemSpec("Alternar Tween (${tweenType.labelPt})", onClick = onCycleTween))
            }
            add(DesktopMenuItemSpec("", isDivider = true))
            add(DesktopMenuItemSpec("Enable Onion Skin", checked = onionSkinEnabled, onClick = onToggleOnion))
            add(DesktopMenuItemSpec("Light Table", checked = lightTableEnabled, onClick = onToggleLightTable))
            add(DesktopMenuItemSpec("", isDivider = true))
            add(DesktopMenuItemSpec("12 fps", checked = fps == 12) { onSetFps(12) })
            add(DesktopMenuItemSpec("15 fps", checked = fps == 15) { onSetFps(15) })
            add(DesktopMenuItemSpec("24 fps", checked = fps == 24) { onSetFps(24) })
        }
    )

    val layerMenu = DesktopMenuSpec(
        title = "Layer",
        items = listOf(
            DesktopMenuItemSpec("Nova Camada Raster", onClick = onAddLayer),
            DesktopMenuItemSpec("Duplicar Camada", onClick = onDuplicateLayer),
            DesktopMenuItemSpec("Limpar Camada", onClick = onClearLayer),
            DesktopMenuItemSpec("Excluir Camada Ativa", onClick = onDeleteLayer),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Gerenciador Completo…", onClick = onOpenLayersDialog)
        )
    )

    val selectMenu = DesktopMenuSpec(
        title = "Select",
        items = listOf(
            DesktopMenuItemSpec("Desmarcar Tudo", "Ctrl+D", onClick = onClearSelection),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Copiar Seleção", "Ctrl+C", onClick = onCopySelection),
            DesktopMenuItemSpec("Colar Seleção", "Ctrl+V", onClick = onPasteSelection),
            DesktopMenuItemSpec("Recortar Seleção", "Ctrl+X", onClick = onCutSelection),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Espelhar Horizontal", onClick = onFlipSelectionH),
            DesktopMenuItemSpec("Espelhar Vertical", onClick = onFlipSelectionV)
        )
    )

    val viewMenu = DesktopMenuSpec(
        title = "View",
        items = listOf(
            DesktopMenuItemSpec("Resetar Zoom / Centralizar", "Ctrl+0", onClick = onResetZoom),
            DesktopMenuItemSpec("Espelhar Horizontalmente", "H", checked = mirrorHorizontal, onClick = onToggleFlipH),
            DesktopMenuItemSpec("Grade / Régua", "G", checked = gridEnabled, onClick = onToggleGrid),
            DesktopMenuItemSpec("Onion Skin", "O", checked = onionSkinEnabled, onClick = onToggleOnion),
            DesktopMenuItemSpec("Light Table", checked = lightTableEnabled, onClick = onToggleLightTable)
        )
    )

    val filterMenu = DesktopMenuSpec(
        title = "Filter",
        items = listOf(
            DesktopMenuItemSpec("Stabilization +10", onClick = {
                onUpdateStudio(studioParams.copy(stabilization = (studioParams.stabilization + 10).coerceAtMost(100)))
            }),
            DesktopMenuItemSpec("Stabilization -10", onClick = {
                onUpdateStudio(studioParams.copy(stabilization = (studioParams.stabilization - 10).coerceAtLeast(0)))
            }),
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Anti-Aliasing: Nenhum", checked = studioParams.antiAliasingLevel == 0) {
                onUpdateStudio(studioParams.copy(antiAliasingLevel = 0))
            },
            DesktopMenuItemSpec("Anti-Aliasing: Fraco", checked = studioParams.antiAliasingLevel == 1) {
                onUpdateStudio(studioParams.copy(antiAliasingLevel = 1))
            },
            DesktopMenuItemSpec("Anti-Aliasing: Médio", checked = studioParams.antiAliasingLevel == 2) {
                onUpdateStudio(studioParams.copy(antiAliasingLevel = 2))
            },
            DesktopMenuItemSpec("Anti-Aliasing: Forte", checked = studioParams.antiAliasingLevel == 3) {
                onUpdateStudio(studioParams.copy(antiAliasingLevel = 3))
            },
            DesktopMenuItemSpec("", isDivider = true),
            DesktopMenuItemSpec("Pós-FX / Pro Studio…", onClick = onOpenProStudio)
        )
    )

    val windowMenu = DesktopMenuSpec(
        title = if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) "Windows" else "Window",
        items = buildList {
            if (workspaceTheme == WorkspaceUiTheme.CLIP_MODE) {
                add(DesktopMenuItemSpec("Command Bar", checked = studioParams.showCommandBar) {
                    onUpdateStudio(studioParams.copy(showCommandBar = !studioParams.showCommandBar))
                })
                add(DesktopMenuItemSpec("Sub Tool", checked = studioParams.showSubTool) {
                    onUpdateStudio(studioParams.copy(showSubTool = !studioParams.showSubTool))
                })
                add(DesktopMenuItemSpec("Tool Property", checked = studioParams.showToolProperty) {
                    onUpdateStudio(studioParams.copy(showToolProperty = !studioParams.showToolProperty))
                })
                add(DesktopMenuItemSpec("Color Wheel", checked = studioParams.showColorWheel) {
                    onUpdateStudio(studioParams.copy(showColorWheel = !studioParams.showColorWheel))
                })
                add(DesktopMenuItemSpec("Navigator", checked = studioParams.showNavigator) {
                    onUpdateStudio(studioParams.copy(showNavigator = !studioParams.showNavigator))
                })
                add(DesktopMenuItemSpec("Layer", checked = studioParams.showLayers) {
                    onUpdateStudio(studioParams.copy(showLayers = !studioParams.showLayers))
                })
                add(DesktopMenuItemSpec("Timeline", checked = studioParams.showTimeline) {
                    onUpdateStudio(studioParams.copy(showTimeline = !studioParams.showTimeline))
                })
            } else if (workspaceTheme == WorkspaceUiTheme.TONY_MODE) {
                add(DesktopMenuItemSpec("Alternar Xsheet / Timeline", checked = tonyShowXsheet, onClick = onToggleXsheet))
                add(DesktopMenuItemSpec("Timeline", checked = studioParams.showTimeline) {
                    onUpdateStudio(studioParams.copy(showTimeline = !studioParams.showTimeline))
                })
            } else if (workspaceTheme == WorkspaceUiTheme.FLAX_NEO) {
                add(DesktopMenuItemSpec("Biblioteca de Símbolos", "Ctrl+L", onClick = onOpenSymbols))
                add(DesktopMenuItemSpec("Timeline", checked = studioParams.showTimeline) {
                    onUpdateStudio(studioParams.copy(showTimeline = !studioParams.showTimeline))
                })
            }
            add(DesktopMenuItemSpec("", isDivider = true))
            add(DesktopMenuItemSpec("Restaurar Painéis Padrão") {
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
            })
        }
    )

    val helpMenu = DesktopMenuSpec(
        title = "Help",
        items = listOf(
            DesktopMenuItemSpec("Pro Studio & Busca Rápida", onClick = onOpenProStudio),
            DesktopMenuItemSpec("Trocar Tema de Cores…", onClick = onOpenColorTheme),
            DesktopMenuItemSpec("Trocar Modo (${workspaceTheme.labelPt})…", onClick = onOpenLayoutSwitcher)
        )
    )

    return listOf(
        fileMenu,
        editMenu,
        storyOrSceneMenu,
        animationMenu,
        layerMenu,
        selectMenu,
        viewMenu,
        filterMenu,
        windowMenu,
        helpMenu
    )
}
