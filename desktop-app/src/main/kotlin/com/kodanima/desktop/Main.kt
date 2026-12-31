package com.kodanima.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kodanima.hw.linux.LinuxAccelerationConfigurator
import com.kodanima.hw.linux.LinuxHardwareDetector
import com.kodanima.hw.windows.WindowsAccelerationConfigurator
import com.kodanima.hw.windows.WindowsHardwareDetector
import com.kodanima.shared.HardwareAccelerationProfile
import com.kodanima.shared.RenderBackendKind
import com.kodanima.shared.detectPlatformName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date

private fun writeCrashLog(context: String, error: Throwable) {
    runCatching {
        val dir = File(System.getProperty("user.home") ?: ".", ".kodanima_desktop").apply { mkdirs() }
        val logFile = File(dir, "crash.log")
        if (logFile.exists() && logFile.length() > 1_048_576L) {
            logFile.writeText("")
        }
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(Date())
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        logFile.appendText("[$ts] [$context] ${error.javaClass.name}: ${error.message}\n$sw\n")
    }
}

private fun fallbackHardwareProfile(): HardwareAccelerationProfile {
    val os = detectPlatformName()
    return HardwareAccelerationProfile(
        platform = os,
        cpuName = System.getenv("PROCESSOR_IDENTIFIER").orEmpty().ifBlank { System.getProperty("os.arch").orEmpty().ifBlank { "CPU" } },
        cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
        gpuName = "Fallback",
        gpuVendor = "UNKNOWN",
        vramMb = 0L,
        backend = if (os == "windows") RenderBackendKind.SOFTWARE_WARP else RenderBackendKind.SOFTWARE_LLVMPIPE,
        hardwareAccelerated = false,
        vulkanAvailable = false,
        openGlAvailable = false,
        direct3DAvailable = false,
        mesaDriver = null
    )
}

private fun bootstrapHardwareAcceleration(): HardwareAccelerationProfile {
    return runCatching {
        when (detectPlatformName()) {
            "windows" -> {
                val report = WindowsAccelerationConfigurator.applySystemProperties(WindowsHardwareDetector.detect())
                WindowsHardwareDetector.toSharedProfile(report)
            }
            else -> {
                val report = LinuxAccelerationConfigurator.applySystemProperties(LinuxHardwareDetector.detect())
                LinuxHardwareDetector.toSharedProfile(report)
            }
        }
    }.getOrElse { err ->
        writeCrashLog("bootstrapHardwareAcceleration", err)
        fallbackHardwareProfile()
    }
}

/**
 * Direct Kotlin + Compose Multiplatform (Skia JVM) Desktop Application for Windows & Linux!
 * The old Rust egui UI translator has been completely removed.
 */
fun main() {
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        writeCrashLog("uncaught:${thread.name}", throwable)
    }

    val hwProfile = bootstrapHardwareAcceleration()
    val savedWorkspace = runCatching { DesktopStorage.load() }.getOrElse { err ->
        writeCrashLog("DesktopStorage.load", err)
        SavedDesktopWorkspace()
    }

    try {
        application {
            val windowState = rememberWindowState(width = 1320.dp, height = 780.dp)
            Window(
                onCloseRequest = {
                    DesktopStorage.save(savedWorkspace)
                    exitApplication()
                },
                state = windowState,
                title = "Kodanima 2D Studio — ${hwProfile.platform} (${hwProfile.backend.name})"
            ) {
                KodanimaDesktopApp(savedWorkspace, hwProfile)
            }
        }
    } catch (err: Throwable) {
        writeCrashLog("main", err)
        throw err
    }
}

@Composable
private fun KodanimaDesktopApp(
    workspace: SavedDesktopWorkspace,
    hw: HardwareAccelerationProfile
) {
    var screen by remember { mutableStateOf(AppScreen.HOME) }
    var activeAnimIdx by remember { mutableIntStateOf(0) }
    var activeMangaIdx by remember { mutableIntStateOf(0) }
    var active3dIdx by remember { mutableIntStateOf(0) }
    var themeTick by remember { mutableIntStateOf(0) }
    val prefs = workspace.prefs

    val coop = remember { DesktopCoopNetwork() }
    val cachedLanIp = remember { coop.localLanIp() }
    val discoveredRooms = remember { mutableStateListOf<DiscoveredRoom>() }
    val peers = remember { mutableStateListOf<ConnectedPeer>() }
    val netLogs = remember { mutableStateListOf("Kodanima Kotlin Desktop iniciado. Escutando salas Android em UDP 8766.") }

    fun appendNetLog(line: String) {
        netLogs.add(line)
        while (netLogs.size > 200) {
            netLogs.removeAt(0)
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { coop.startDiscoveryListener() }
        }
        while (true) {
            while (true) {
                val ev = coop.events.poll() ?: break
                when (ev) {
                    is CoopEvent.Log -> appendNetLog(ev.text)
                    is CoopEvent.Disconnected -> { appendNetLog(ev.reason); peers.clear() }
                    is CoopEvent.PeerJoined -> { peers.removeAll { it.id == ev.peer.id }; peers.add(ev.peer) }
                    is CoopEvent.PeerLeft -> peers.removeAll { it.id == ev.peerId }
                    is CoopEvent.RoomFound -> {
                        val idx = discoveredRooms.indexOfFirst { it.roomId == ev.room.roomId }
                        if (idx >= 0) discoveredRooms[idx] = ev.room else discoveredRooms.add(ev.room)
                    }
                    is CoopEvent.RemoteStroke -> {
                        workspace.animProjects.getOrNull(activeAnimIdx)?.let { p ->
                            while (p.frames.size <= ev.frameIndex) p.frames.add(AnimationFrame(label = "${p.frames.size + 1}"))
                            p.frames.getOrNull(ev.frameIndex)?.let { f ->
                                val li = ev.layerIndex.coerceIn(0, (f.layers.size - 1).coerceAtLeast(0))
                                f.layers.getOrNull(li)?.strokes?.add(ev.stroke)
                            }
                        }
                    }
                    is CoopEvent.RemoteAddFrame -> {
                        workspace.animProjects.getOrNull(activeAnimIdx)?.let { p ->
                            val at = ev.insertAt.coerceIn(0, p.frames.size)
                            p.frames.add(at, AnimationFrame(label = "${p.frames.size + 1}"))
                        }
                    }
                    is CoopEvent.RemoteUndo -> {
                        workspace.animProjects.getOrNull(activeAnimIdx)?.frames?.forEach { f ->
                            f.layers.forEach { l -> l.strokes.removeAll { it.id == ev.strokeId } }
                        }
                    }
                }
            }
            delay(80)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            coop.stopAll()
            DesktopStorage.save(workspace)
        }
    }

    val _tt = themeTick
    val palette = resolvePalette(prefs.themeId, prefs.customBgHex, prefs.customPanelHex, prefs.customAccentHex)
    val scheme = if (palette.isLight) {
        lightColorScheme(primary = palette.accent, background = palette.bg, surface = palette.panel)
    } else {
        darkColorScheme(primary = palette.accent, background = palette.bg, surface = palette.panel)
    }

    MaterialTheme(colorScheme = scheme) {
        when (screen) {
            AppScreen.HOME -> DesktopHomeScreen(
                workspace = workspace,
                palette = palette,
                hw = hw,
                lanIp = cachedLanIp,
                isCoopActive = coop.isConnected || coop.isHosting,
                peerCount = peers.size + 1,
                onOpenAnim = { activeAnimIdx = it; screen = AppScreen.EDITOR },
                onOpenManga = { activeMangaIdx = it; screen = AppScreen.MANGA_EDITOR },
                onOpen3D = { active3dIdx = it; screen = AppScreen.STUDIO_3D },
                onCreateAnim = { name, w, h, fps ->
                    workspace.animProjects.add(AnimationProject(name = name, width = w, height = h, fps = fps))
                    activeAnimIdx = workspace.animProjects.lastIndex
                    DesktopStorage.saveAsync(workspace)
                    screen = AppScreen.EDITOR
                },
                onCreateManga = { name ->
                    workspace.mangaProjects.add(MangaProject(name = name))
                    activeMangaIdx = workspace.mangaProjects.lastIndex
                    DesktopStorage.saveAsync(workspace)
                    screen = AppScreen.MANGA_EDITOR
                },
                onCreate3D = { name ->
                    workspace.scene3dProjects.add(Studio3DProject(name = name))
                    active3dIdx = workspace.scene3dProjects.lastIndex
                    DesktopStorage.saveAsync(workspace)
                    screen = AppScreen.STUDIO_3D
                },
                onDeleteAnim = { i -> if (i in workspace.animProjects.indices) { workspace.animProjects.removeAt(i); DesktopStorage.saveAsync(workspace); themeTick++ } },
                onDeleteManga = { i -> if (i in workspace.mangaProjects.indices) { workspace.mangaProjects.removeAt(i); DesktopStorage.saveAsync(workspace); themeTick++ } },
                onDelete3D = { i -> if (i in workspace.scene3dProjects.indices) { workspace.scene3dProjects.removeAt(i); DesktopStorage.saveAsync(workspace); themeTick++ } },
                onImportProject = {
                    DesktopStorage.chooseOpenFile("Importar Projeto", "koda2d", "khq", "json")?.let { file ->
                        val text = file.readText(Charsets.UTF_8)
                        val anim = DesktopStorage.fromJson(text, AnimationProject::class.java)
                        val manga = DesktopStorage.fromJson(text, MangaProject::class.java)
                        val scene3d = DesktopStorage.fromJson(text, Studio3DProject::class.java)
                        val hasAnimFrames = anim != null && ((anim.frames as Any?) as? List<*>)?.isNotEmpty() == true
                        val hasMangaPages = manga != null && ((manga.pages as Any?) as? List<*>)?.isNotEmpty() == true
                        val has3dObjs = scene3d != null && ((scene3d.objects as Any?) as? List<*>)?.isNotEmpty() == true
                        when {
                            hasAnimFrames && anim != null -> {
                                workspace.animProjects.add(DesktopStorage.sanitizeAnimationProject(anim))
                                activeAnimIdx = workspace.animProjects.lastIndex
                                DesktopStorage.saveAsync(workspace)
                                screen = AppScreen.EDITOR
                            }
                            hasMangaPages && manga != null -> {
                                workspace.mangaProjects.add(DesktopStorage.sanitizeMangaProject(manga))
                                activeMangaIdx = workspace.mangaProjects.lastIndex
                                DesktopStorage.saveAsync(workspace)
                                screen = AppScreen.MANGA_EDITOR
                            }
                            has3dObjs && scene3d != null -> {
                                workspace.scene3dProjects.add(DesktopStorage.sanitizeStudio3DProject(scene3d))
                                active3dIdx = workspace.scene3dProjects.lastIndex
                                DesktopStorage.saveAsync(workspace)
                                screen = AppScreen.STUDIO_3D
                            }
                        }
                    }
                },
                onNavigate = { screen = it }
            )
            AppScreen.EDITOR -> {
                if (workspace.animProjects.isEmpty()) workspace.animProjects.add(AnimationProject())
                val p = workspace.animProjects[activeAnimIdx.coerceIn(0, workspace.animProjects.lastIndex)]
                DesktopEditorScreen(
                    project = p,
                    prefs = prefs,
                    symbols = workspace.symbols,
                    palette = palette,
                    coop = coop,
                    onSave = { DesktopStorage.saveAsync(workspace) },
                    onNavigate = { screen = it },
                    onPrefsChanged = { DesktopStorage.saveAsync(workspace); themeTick++ }
                )
            }
            AppScreen.MANGA_EDITOR -> {
                if (workspace.mangaProjects.isEmpty()) workspace.mangaProjects.add(MangaProject())
                val mp = workspace.mangaProjects[activeMangaIdx.coerceIn(0, workspace.mangaProjects.lastIndex)]
                DesktopMangaProScreen(
                    project = mp,
                    palette = palette,
                    onSave = { DesktopStorage.saveAsync(workspace) },
                    onBack = { screen = AppScreen.HOME }
                )
            }
            AppScreen.STUDIO_3D -> {
                if (workspace.scene3dProjects.isEmpty()) workspace.scene3dProjects.add(Studio3DProject())
                val sp = workspace.scene3dProjects[active3dIdx.coerceIn(0, workspace.scene3dProjects.lastIndex)]
                DesktopStudio3DScreen(
                    project = sp,
                    palette = palette,
                    onSave = { DesktopStorage.saveAsync(workspace) },
                    onBack = { screen = AppScreen.HOME }
                )
            }
            AppScreen.SETTINGS -> DesktopSettingsScreen(
                prefs = prefs,
                palette = palette,
                hw = hw,
                onPrefsUpdated = { DesktopStorage.saveAsync(workspace); themeTick++ },
                onBack = { screen = AppScreen.HOME }
            )
            AppScreen.NETWORK_STUDIO -> DesktopNetworkScreen(
                coop = coop,
                prefs = prefs,
                project = workspace.animProjects.getOrNull(activeAnimIdx),
                discovered = discoveredRooms,
                peers = peers,
                logs = netLogs,
                palette = palette,
                friends = workspace.friends,
                onWorkspaceChanged = { DesktopStorage.saveAsync(workspace); themeTick++ },
                onClearLogs = { netLogs.clear() },
                onOpenEditor = { screen = AppScreen.EDITOR },
                onBack = { screen = AppScreen.HOME }
            )
        }
    }
}
