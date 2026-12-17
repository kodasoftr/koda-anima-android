package com.example.ui.screens

import android.net.Uri
import android.view.KeyEvent as AndroidKeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.engine.KhqSavedProjectEntry
import com.example.engine.KhqStorageEngine
import com.example.engine.MangaBalloonEngine
import com.example.engine.MangaLayerCompositor
import com.example.engine.MangaPanelEngine
import com.example.engine.PaperTextureEngine
import com.example.model.AnimationProject
import com.example.model.AppLanguage
import com.example.model.AppScreen
import com.example.model.AppUiMode
import com.example.model.LocalAppStrings
import com.example.ui.components.ImportWindowPapersIcon
import com.example.ui.components.KeyboardShortcutsDialog
import com.example.ui.components.NewProjectCreatorModal
import com.example.ui.components.NewProjectPaperIcon
import com.example.ui.components.Ps2AboutModal
import com.example.ui.components.ThreeWheelsIcon
import com.example.ui.components.TouchGesturesDialog
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.OrangeAccent
import com.example.viewmodel.KodanimaViewModel
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: KodanimaViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 2 })
    var showUnifiedCreatorModal by remember { mutableStateOf(false) }
    var projectToDelete by remember { mutableStateOf<AnimationProject?>(null) }
    var khqToDelete by remember { mutableStateOf<KhqSavedProjectEntry?>(null) }
    var showKeyboardShortcutTrigger by remember { mutableStateOf(false) }
    var showShortcutsDialog by remember { mutableStateOf(false) }
    var showTouchGesturesDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showThreeWheelsMenu by remember { mutableStateOf(false) }
    var showAboutPs2Modal by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.initializeWithContext(context)
    }

    // File picker for .koda2d and .kodanima project packages
    val projectFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val uriStr = uri.toString()
                val isKhq = uriStr.endsWith(".khq", ignoreCase = true)
                val isKoda2d = uriStr.endsWith(".koda2d", ignoreCase = true) ||
                    (context.contentResolver.getType(uri)?.contains("zip") == true)
                if (isKhq) {
                    viewModel.importKhqFromUri(context, uri)
                } else if (isKoda2d) {
                    viewModel.importKoda2dFromUri(context, uri)
                    Toast.makeText(context, "Pacote .koda2d importado com sucesso!", Toast.LENGTH_SHORT).show()
                } else {
                    // Try .khq ZIP first, then JSON / .koda2d
                    val importedKhq = viewModel.tryImportKhqFromUriSync(context, uri)
                    if (importedKhq == null) {
                        val jsonText = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                            BufferedReader(InputStreamReader(inputStream)).use { it.readText() }
                        } ?: ""
                        if (jsonText.isBlank()) throw IllegalArgumentException("Arquivo vazio")
                        viewModel.importProjectFromJson(jsonText)
                        viewModel.saveCurrentProject(context)
                        Toast.makeText(context, "Projeto importado e salvo!", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                try {
                    viewModel.importKoda2dFromUri(context, uri)
                    Toast.makeText(context, "Projeto .koda2d importado com sucesso!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(context, "Erro ao carregar: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .testTag("home_header_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Koda Anima Logo -> Opens PS2 2D Animated Android Showcase About Screen
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showAboutPs2Modal = true }
                            .padding(end = 8.dp, top = 2.dp, bottom = 2.dp)
                            .testTag("home_about_logo_button")
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.ic_kodanima_k),
                            contentDescription = "Sobre Kodanima2D",
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Text(
                                text = "Kodanima2D",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "v${com.example.BuildConfig.VERSION_NAME} • Sobre",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Minimalist Right Action: 3-Wheels Menu Trigger (contains LAN, UI Mode, Language, Settings)
                    val isLanActive = uiState.isLocalServerActive || uiState.multiplayerRole != com.example.model.MultiplayerRole.NONE
                    IconButton(
                        onClick = { showThreeWheelsMenu = !showThreeWheelsMenu },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (showThreeWheelsMenu) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else Color.Transparent
                            )
                            .testTag("home_three_wheels_button")
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            ThreeWheelsIcon(
                                tint = MaterialTheme.colorScheme.onSurface,
                                accentColor = CyanAccent,
                                size = 24.dp
                            )
                            if (isLanActive) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(NeonGreen)
                                )
                            }
                        }
                    }
                }

                // Minimalist Expandable 3-Wheels Menu Tray (LAN, UI Mode Mobile/PC, Language, Settings)
                AnimatedVisibility(visible = showThreeWheelsMenu) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f),
                            tonalElevation = 6.dp,
                            shadowElevation = 10.dp,
                            modifier = Modifier.testTag("home_three_wheels_tray")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // LAN / Colaboração Local
                                val lanActive = uiState.isLocalServerActive || uiState.multiplayerRole != com.example.model.MultiplayerRole.NONE
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            showThreeWheelsMenu = false
                                            viewModel.navigateTo(AppScreen.NETWORK_STUDIO)
                                        }
                                        .testTag("home_network_button"),
                                    color = if (lanActive) NeonGreen.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.WifiTethering,
                                            contentDescription = strings.onlineBannerTitle,
                                            tint = if (lanActive) NeonGreen else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "LAN",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                val nextUiMode = if (uiState.preferences.uiMode == AppUiMode.PC) AppUiMode.MOBILE else AppUiMode.PC
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            viewModel.setUiMode(nextUiMode)
                                            showThreeWheelsMenu = false
                                        }
                                        .testTag("home_ui_mode_toggle"),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (uiState.preferences.uiMode == AppUiMode.PC) Icons.Default.DesktopWindows else Icons.Default.PhoneAndroid,
                                            contentDescription = "Modo de Interface",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (uiState.preferences.uiMode == AppUiMode.PC) "PC" else "Mobile",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            showLanguageDialog = true
                                            showThreeWheelsMenu = false
                                        }
                                        .testTag("home_language_globe_button"),
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Language,
                                            contentDescription = strings.languagePickerTitle,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Text(
                                            text = strings.code.uppercase(),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        showThreeWheelsMenu = false
                                        viewModel.navigateTo(AppScreen.SETTINGS)
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .testTag("home_settings_button")
                                ) {
                                    Icon(
                                        Icons.Default.Settings,
                                        contentDescription = strings.settings,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWideTvOrTablet = maxWidth >= 720.dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1280.dp)
                    .padding(horizontal = if (isWideTvOrTablet) 28.dp else 16.dp)
            ) {
            Spacer(modifier = Modifier.height(4.dp))

            // Incoming Friend Request Notifications
            val pendingRequests = uiState.friendRequests
            if (pendingRequests.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pendingRequests.forEach { req ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp)),
                            tonalElevation = 4.dp,
                            shadowElevation = 4.dp,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Pedido de Parceria Recebido!",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = "Deseja ser parceiro de ${req.senderName} (#${req.senderId})?",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    IconButton(
                                        onClick = { viewModel.rejectFriendRequest(req.id) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF3366).copy(alpha = 0.16f))
                                            .testTag("reject_friend_${req.id}")
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Recusar", tint = Color(0xFFFF3366), modifier = Modifier.size(18.dp))
                                    }

                                    IconButton(
                                        onClick = { viewModel.acceptFriendRequest(req.id) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(NeonGreen.copy(alpha = 0.16f))
                                            .testTag("accept_friend_${req.id}")
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = NeonGreen, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Header for Saved Projects
            val animCount = if (uiState.savedProjectEntries.isNotEmpty()) uiState.savedProjectEntries.size else uiState.savedProjects.size
            val mangaCount = uiState.savedKhqProjects.size
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${strings.savedProjects} (${animCount + mangaCount})",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = {
                        val count = viewModel.compactAllProjectsNow(context)
                        Toast.makeText(context, "$count projetos compactados em .koda2d!", Toast.LENGTH_SHORT).show()
                    }) {
                        Text(strings.compactKoda2d, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    }

                    IconButton(
                        onClick = { showKeyboardShortcutTrigger = !showKeyboardShortcutTrigger },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("home_lightbulb_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = strings.tipsAndShortcuts,
                            tint = if (showKeyboardShortcutTrigger) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    AnimatedVisibility(visible = showKeyboardShortcutTrigger) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = { showShortcutsDialog = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_keyboard_shortcuts_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Keyboard,
                                    contentDescription = strings.keyboardShortcuts,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = { showTouchGesturesDialog = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_touch_gestures_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.TouchApp,
                                    contentDescription = strings.touchGestures,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Top Discrete Tabs: Animação 2D | Manga Studio (touch, mouse, D-Pad Left/Right)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                            when (keyEvent.nativeKeyEvent.keyCode) {
                                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (pagerState.currentPage > 0) {
                                        coroutineScope.launch { pagerState.animateScrollToPage(0) }
                                        return@onPreviewKeyEvent true
                                    }
                                }
                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (pagerState.currentPage < 1) {
                                        coroutineScope.launch { pagerState.animateScrollToPage(1) }
                                        return@onPreviewKeyEvent true
                                    }
                                }
                            }
                        }
                        false
                    },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val isAnimTab = pagerState.currentPage == 0
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .focusable()
                            .clickable { coroutineScope.launch { pagerState.animateScrollToPage(0) } }
                            .testTag("home_tab_animation"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isAnimTab) MaterialTheme.colorScheme.primary else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Movie,
                                contentDescription = null,
                                tint = if (isAnimTab) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${strings.tabAnimation2D} ($animCount)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isAnimTab) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    val isMangaTab = pagerState.currentPage == 1
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .focusable()
                            .clickable { coroutineScope.launch { pagerState.animateScrollToPage(1) } }
                            .testTag("home_tab_manga"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMangaTab) OrangeAccent else Color.Transparent
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.EditNote,
                                contentDescription = null,
                                tint = if (isMangaTab) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${strings.tabMangaStudio} ($mangaCount)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isMangaTab) Color.Black else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Swipeable HorizontalPager for Animation 2D (.koda2d) & Manga Studio (.khq)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.nativeKeyEvent.action == AndroidKeyEvent.ACTION_DOWN) {
                            when (keyEvent.nativeKeyEvent.keyCode) {
                                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (pagerState.currentPage > 0) {
                                        coroutineScope.launch { pagerState.animateScrollToPage(0) }
                                        return@onPreviewKeyEvent true
                                    }
                                }
                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (pagerState.currentPage < 1) {
                                        coroutineScope.launch { pagerState.animateScrollToPage(1) }
                                        return@onPreviewKeyEvent true
                                    }
                                }
                            }
                        }
                        false
                    }
                    .testTag("home_projects_pager")
            ) { pageIndex ->
                if (pageIndex == 0) {
                    if (animCount == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Movie, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(64.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = strings.noProjectsTitle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = strings.noProjectsHint,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 160.dp),
                            contentPadding = PaddingValues(bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (uiState.savedProjectEntries.isNotEmpty()) {
                                items(uiState.savedProjectEntries, key = { it.project.id }) { entry ->
                                    ProjectCard(
                                        project = entry.project,
                                        isCompressed = entry.isCompressed,
                                        fileSizeLabel = entry.formattedSize,
                                        onOpen = { viewModel.openProjectEntry(context, entry) },
                                        onDuplicate = { viewModel.duplicateProject(context, entry.project.id) },
                                        onDelete = { projectToDelete = entry.project }
                                    )
                                }
                            } else {
                                items(uiState.savedProjects, key = { it.id }) { project ->
                                    ProjectCard(
                                        project = project,
                                        isCompressed = false,
                                        fileSizeLabel = null,
                                        onOpen = { viewModel.openProject(project) },
                                        onDuplicate = { viewModel.duplicateProject(context, project.id) },
                                        onDelete = { projectToDelete = project }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (mangaCount == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.EditNote, contentDescription = null, tint = OrangeAccent.copy(alpha = 0.7f), modifier = Modifier.size(64.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = strings.noMangaProjectsTitle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = strings.noMangaProjectsHint,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 160.dp),
                            contentPadding = PaddingValues(bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(uiState.savedKhqProjects, key = { it.project.id }) { khqEntry ->
                                MangaProjectCard(
                                    khqEntry = khqEntry,
                                    onOpen = { viewModel.openKhqProjectEntry(context, khqEntry) },
                                    onDuplicate = { viewModel.duplicateKhqProject(context, khqEntry.project.id) },
                                    onDelete = { khqToDelete = khqEntry }
                                )
                            }
                        }
                    }
                }
            }
            }

            // Centered Floating Bottom Dock: Elevated borderless Material 3 pills with crisp icons & labels
            val importInteraction = remember { MutableInteractionSource() }
            val importPressed by importInteraction.collectIsPressedAsState()
            val importScale by animateFloatAsState(
                targetValue = if (importPressed) 0.95f else 1f,
                label = "import_pill_scale"
            )
            val createInteraction = remember { MutableInteractionSource() }
            val createPressed by createInteraction.collectIsPressedAsState()
            val createScale by animateFloatAsState(
                targetValue = if (createPressed) 0.95f else 1f,
                label = "create_pill_scale"
            )

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                    .testTag("home_floating_bottom_tray"),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                shadowElevation = 16.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { projectFilePicker.launch(arrayOf("application/json", "*/*")) },
                        interactionSource = importInteraction,
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        tonalElevation = 2.dp,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .graphicsLayer(scaleX = importScale, scaleY = importScale)
                            .testTag("home_import_file_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ImportWindowPapersIcon(
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                accentColor = CyanAccent,
                                size = 22.dp
                            )
                            Text(
                                text = "Importar",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        onClick = { showUnifiedCreatorModal = true },
                        interactionSource = createInteraction,
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Transparent,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .graphicsLayer(scaleX = createScale, scaleY = createScale)
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        CyanAccent.copy(alpha = 0.92f)
                                    )
                                ),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .testTag("home_create_project_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NewProjectPaperIcon(
                                tint = MaterialTheme.colorScheme.onPrimary,
                                accentColor = NeonGreen,
                                size = 22.dp
                            )
                            Text(
                                text = "Criar Projeto",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUnifiedCreatorModal) {
        NewProjectCreatorModal(
            initialTab = pagerState.currentPage,
            savedCustomResolutions = uiState.preferences.savedCustomResolutions,
            savedCustomMangaPresets = uiState.mangaCustomPresets,
            onSaveCustomResolution = { resName, w, h ->
                viewModel.saveCustomResolution(resName, w, h)
            },
            onDeleteCustomResolution = { res ->
                viewModel.deleteCustomResolution(res)
            },
            onSaveMangaPreset = { preset -> viewModel.saveCustomMangaPreset(context, preset) },
            onDeleteMangaPreset = { presetId -> viewModel.deleteCustomMangaPreset(context, presetId) },
            onCreateAnimationProject = { name, res, fps, bg ->
                viewModel.createAndOpenNewProject(context, name, res, fps, bg)
                showUnifiedCreatorModal = false
            },
            onCreateMangaProject = { mangaProject ->
                viewModel.createAndOpenMangaProject(context, mangaProject)
                showUnifiedCreatorModal = false
            },
            onDismiss = { showUnifiedCreatorModal = false }
        )
    }

    if (khqToDelete != null) {
        val target = khqToDelete!!
        Dialog(onDismissRequest = { khqToDelete = null }) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(strings.deleteMangaTitle, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${strings.deleteConfirmPrefix} '${target.project.name}'?", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { khqToDelete = null }, modifier = Modifier.weight(1f)) {
                            Text(strings.cancel)
                        }
                        Button(
                            onClick = {
                                viewModel.deleteKhqProject(context, target.project.id)
                                khqToDelete = null
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(strings.delete)
                        }
                    }
                }
            }
        }
    }

    // Delete Confirmation Dialog
    if (projectToDelete != null) {
        Dialog(onDismissRequest = { projectToDelete = null }) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Excluir Animação?",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = OrangeAccent
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Tem certeza de que deseja excluir '${projectToDelete?.name}'? Esta ação não pode ser desfeita.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { projectToDelete = null }) {
                            Text("Cancelar", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                projectToDelete?.let { viewModel.deleteProject(context, it.id) }
                                projectToDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = OrangeAccent, contentColor = Color.White)
                        ) {
                            Text("Excluir")
                        }
                    }
                }
            }
        }
    }

    // Keyboard Shortcuts Configurator Dialog
    if (showShortcutsDialog) {
        KeyboardShortcutsDialog(
            initialBindings = uiState.preferences.keyboardShortcuts,
            onSave = { updatedMap ->
                viewModel.updateKeyboardShortcuts(updatedMap)
                Toast.makeText(context, "Atalhos salvos com sucesso!", Toast.LENGTH_SHORT).show()
            },
            onResetFactory = {
                val restored = viewModel.resetKeyboardShortcutsToFactory()
                Toast.makeText(context, "Atalhos redefinidos para padrão de fábrica!", Toast.LENGTH_SHORT).show()
                restored
            },
            onDismiss = { showShortcutsDialog = false },
            troinhaPresets = uiState.troinhaPresets,
            onUpdateTroinhaShortcut = { id, keyCode, ctrl, shift ->
                viewModel.assignTroinhaPresetShortcut(context, id, keyCode, ctrl, shift)
            }
        )
    }

    // Procreate Multi-Finger Touch Gestures Configurator Dialog
    if (showTouchGesturesDialog) {
        TouchGesturesDialog(
            initialGestures = uiState.preferences.touchGestures,
            onSave = { updatedGestures ->
                viewModel.updateTouchGestures(updatedGestures)
                Toast.makeText(context, "Gestos de toque salvos!", Toast.LENGTH_SHORT).show()
            },
            onResetFactory = {
                val restored = viewModel.resetTouchGesturesToFactory()
                Toast.makeText(context, "Gestos redefinidos para o padrão de fábrica!", Toast.LENGTH_SHORT).show()
                restored
            },
            onDismiss = { showTouchGesturesDialog = false }
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentLanguageCode = strings.code,
            onSelectLanguage = { lang ->
                viewModel.setAppLanguage(lang.code)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    val totalDrawingsCount = (if (uiState.savedProjectEntries.isNotEmpty()) uiState.savedProjectEntries.size else uiState.savedProjects.size) + uiState.savedKhqProjects.size
    Ps2AboutModal(
        visible = showAboutPs2Modal,
        savedDrawingsCount = totalDrawingsCount,
        onDismiss = { showAboutPs2Modal = false }
    )
    }
}

@Composable
private fun LanguagePickerDialog(
    currentLanguageCode: String,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("language_picker_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = strings.languagePickerTitle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = strings.languagePickerSubtitle,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("language_picker_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = strings.close)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val isSelected = currentLanguageCode.equals(lang.code, ignoreCase = true)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectLanguage(lang) }
                                .testTag("lang_option_${lang.code}"),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            tonalElevation = if (isSelected) 4.dp else 0.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                                    ) {
                                        Text(
                                            text = lang.badgeCode,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = lang.nativeLabel,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    project: AnimationProject,
    isCompressed: Boolean = false,
    fileSizeLabel: String? = null,
    onOpen: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    val formattedDate = remember(project.updatedAt) { dateFormat.format(Date(project.updatedAt)) }

    var showMenu by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onOpen() }
            .testTag("project_card_${project.id}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp, pressedElevation = 1.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            val targetFrame = project.frames.getOrNull(project.lastActiveFrameIndex) ?: project.frames.firstOrNull()
            val hasDrawableContent = remember(targetFrame) {
                targetFrame != null && (
                    targetFrame.layers.any { it.strokes.isNotEmpty() || it.imageAttachment != null } ||
                        targetFrame.localLayers.any { it.strokes.isNotEmpty() || it.imageAttachment != null }
                    )
            }
            val thumbBitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
                initialValue = null,
                project.id,
                project.updatedAt,
                project.lastActiveFrameIndex,
                project.canvasBackground,
                hasDrawableContent
            ) {
                value = if (targetFrame != null && (hasDrawableContent || project.canvasBackground.style != com.example.model.CanvasBackgroundStyle.SOLIDO || project.canvasBackground.primaryColor != 0xFFFFFFFFL)) {
                    kotlinx.coroutines.withContext(com.example.engine.KodanimaDispatchers.backgroundRender) {
                        val srcW = project.resolution.width.coerceAtLeast(1)
                        val srcH = project.resolution.height.coerceAtLeast(1)
                        val maxThumb = 280f
                        val scale = kotlin.math.min(maxThumb / srcW.toFloat(), maxThumb / srcH.toFloat()).coerceAtMost(1f)
                        val tw = (srcW * scale).toInt().coerceAtLeast(1)
                        val th = (srcH * scale).toInt().coerceAtLeast(1)
                        val bmp = android.graphics.Bitmap.createBitmap(tw, th, android.graphics.Bitmap.Config.ARGB_8888)
                        val canvas = android.graphics.Canvas(bmp)
                        PaperTextureEngine.drawBackgroundSettingsToCanvas(
                            canvas = canvas,
                            width = tw.toFloat(),
                            height = th.toFloat(),
                            bg = project.canvasBackground,
                            drawCheckerboardWhenTransparent = true
                        )
                        canvas.save()
                        canvas.scale(scale, scale)
                        val combinedLayers = com.example.engine.KodanimaGraphicsEngine.composeOrderedFrameLayers(targetFrame)
                        com.example.engine.KodanimaGraphicsEngine.drawLayersStackToCanvas(
                            layers = combinedLayers,
                            canvas = canvas,
                            targetWidth = srcW,
                            targetHeight = srcH
                        )
                        com.example.engine.KodanimaGraphicsEngine.drawFrameTextsToCanvas(
                            canvas = canvas,
                            frame = targetFrame,
                            embeddedFonts = project.embeddedFonts
                        )
                        canvas.restore()
                        bmp.asImageBitmap()
                    }
                } else null
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                val cachedThumb = thumbBitmap
                if (cachedThumb != null) {
                    androidx.compose.foundation.Image(
                        bitmap = cachedThumb,
                        contentDescription = "Miniatura de ${project.name}",
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (!hasDrawableContent) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.LightGray,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = "${project.frames.size} quadros",
                            fontSize = 10.sp,
                            color = Color.Gray
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Q ${project.lastActiveFrameIndex + 1}/${project.frames.size}",
                        fontSize = 9.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = if (isCompressed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                ) {
                    Text(
                        text = if (isCompressed) "${fileSizeLabel ?: ".koda2d"}" else "Local",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCompressed) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${project.resolution.name} • ${project.fps} FPS",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formattedDate,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("project_menu_${project.id}")
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Mais opções do projeto",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Duplicar") },
                            leadingIcon = {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMenu = false
                                onDuplicate()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Excluir", color = OrangeAccent) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaProjectCard(
    khqEntry: KhqSavedProjectEntry,
    onOpen: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    val formattedDate = remember(khqEntry.project.updatedAt) { dateFormat.format(Date(khqEntry.project.updatedAt)) }

    val thumbBitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        khqEntry.project.id,
        khqEntry.project.updatedAt,
        khqEntry.file.lastModified()
    ) {
        value = kotlinx.coroutines.withContext(com.example.engine.KodanimaDispatchers.backgroundRender) {
            val loaded = KhqStorageEngine.loadProjectFromFile(khqEntry.file) ?: return@withContext null
            val page = loaded.pages.firstOrNull() ?: return@withContext null
            val srcW = page.widthPx.coerceAtLeast(1)
            val srcH = page.heightPx.coerceAtLeast(1)
            val maxThumb = 280f
            val scale = kotlin.math.min(maxThumb / srcW.toFloat(), maxThumb / srcH.toFloat()).coerceAtMost(1f)
            val tw = (srcW * scale).toInt().coerceAtLeast(16)
            val th = (srcH * scale).toInt().coerceAtLeast(16)
            val bmp = android.graphics.Bitmap.createBitmap(tw, th, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            PaperTextureEngine.drawBackgroundSettingsToCanvas(
                canvas = canvas,
                width = tw.toFloat(),
                height = th.toFloat(),
                bg = loaded.effectivePaperBackground(),
                drawCheckerboardWhenTransparent = true
            )
            val layersBmp = MangaLayerCompositor.composePageLayersBitmap(
                page = page,
                project = loaded,
                targetW = tw,
                targetH = th
            )
            canvas.drawBitmap(layersBmp, 0f, 0f, null)
            layersBmp.recycle()

            canvas.save()
            canvas.scale(scale, scale)
            val panelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
            }
            for (panel in page.panels) {
                panelPaint.color = panel.borderColor.toInt()
                panelPaint.strokeWidth = panel.borderWidth
                canvas.drawPath(MangaPanelEngine.buildPanelPath(panel), panelPaint)
            }
            for (balloon in page.balloons) {
                MangaBalloonEngine.drawBalloon(canvas, balloon, loaded.embeddedFonts, context, isSelected = false)
            }
            for (lt in page.looseTexts) {
                MangaBalloonEngine.drawLooseText(canvas, lt, loaded.embeddedFonts, context, isSelected = false)
            }
            canvas.restore()
            bmp.asImageBitmap()
        }
    }

    var showMenu by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onOpen() }
            .testTag("home_khq_card_${khqEntry.project.id}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp, pressedElevation = 1.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                val cachedThumb = thumbBitmap
                if (cachedThumb != null) {
                    androidx.compose.foundation.Image(
                        bitmap = cachedThumb,
                        contentDescription = "Miniatura de ${khqEntry.project.name}",
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.EditNote,
                        contentDescription = null,
                        tint = OrangeAccent.copy(alpha = 0.45f),
                        modifier = Modifier.size(30.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${khqEntry.pageCount} pág",
                        fontSize = 9.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = OrangeAccent
                ) {
                    Text(
                        text = khqEntry.formattedSize,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = khqEntry.project.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Mangá .KHQ • ${khqEntry.project.dpi} DPI",
                        fontSize = 11.sp,
                        color = OrangeAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formattedDate,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("home_khq_menu_${khqEntry.project.id}")
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Mais opções do mangá",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Duplicar") },
                            leadingIcon = {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMenu = false
                                onDuplicate()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Excluir", color = OrangeAccent) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}


