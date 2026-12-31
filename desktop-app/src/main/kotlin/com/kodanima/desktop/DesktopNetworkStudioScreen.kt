package com.kodanima.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kodanima.shared.platform.SharedHotspotInfo
import com.kodanima.shared.platform.SharedNetworkTransportMode
import com.kodanima.shared.platform.SharedRadioAdapterStatus
import com.kodanima.shared.platform.SharedRadioPeer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1:1 Desktop mirror of Android `NetworkStudioScreen`:
 * - Exact header (`WifiTethering`, "Kodanima Online & Servidor Local")
 * - Same 3 tabs: "Minha Conta & Servidor", "Salas Locais", "Amigos & Parcerias"
 * - Same transport icons (`Wifi`, `WifiTethering`, `Bluetooth`) wired to real
 *   Windows & Linux radio hardware APIs (`DesktopRadioHardwareEngine`).
 */
@Composable
fun DesktopNetworkStudioContent(
    coop: DesktopCoopNetwork,
    prefs: DesktopPreferences,
    project: AnimationProject?,
    discovered: List<DiscoveredRoom>,
    peers: List<ConnectedPeer>,
    friends: MutableList<SavedFriendEntry>,
    logs: List<String>,
    palette: ResolvedPalette,
    onWorkspaceChanged: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenEditor: () -> Unit,
    onBack: () -> Unit
) {
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabTitles = listOf("Minha Conta & Servidor", "Salas Locais", "Amigos & Parcerias")

    var draftName by remember(prefs.artistId) { mutableStateOf(prefs.artistName) }
    var activeTransport by remember {
        mutableStateOf(
            SharedNetworkTransportMode.entries.firstOrNull { it.id == prefs.preferredTransport }
                ?: SharedNetworkTransportMode.WIFI_LAN
        )
    }
    var roomName by remember { mutableStateOf("Sala Kodanima Desktop") }
    var ip by remember { mutableStateOf("192.168.0.10") }
    var portTxt by remember { mutableStateOf("${DesktopCoopNetwork.TCP_PORT}") }
    val localIp = remember { coop.localLanIp() }

    // Real OS Radio Hardware state (Bluetooth + Wi-Fi Direct / Hotspot)
    var btStatus by remember { mutableStateOf<SharedRadioAdapterStatus?>(null) }
    var wifiStatus by remember { mutableStateOf<SharedRadioAdapterStatus?>(null) }
    var btDevices by remember { mutableStateOf<List<SharedRadioPeer>>(emptyList()) }
    var wifiNetworks by remember { mutableStateOf<List<SharedRadioPeer>>(emptyList()) }
    var btScanning by remember { mutableStateOf(false) }
    var wifiScanning by remember { mutableStateOf(false) }
    var radioFeedback by remember { mutableStateOf("") }
    var hotspotInfo by remember { mutableStateOf(SharedHotspotInfo(false)) }

    var newFriendName by remember { mutableStateOf("") }
    var newFriendAddr by remember { mutableStateOf("") }
    var friendsTick by remember { mutableIntStateOf(0) }

    fun refreshRadios() {
        scope.launch {
            val (bt, wf) = withContext(Dispatchers.IO) {
                DesktopRadioHardwareEngine.probeBluetoothAdapter() to DesktopRadioHardwareEngine.probeWifiDirectAdapter()
            }
            btStatus = bt
            wifiStatus = wf
        }
    }

    LaunchedEffect(Unit) {
        coop.startDiscoveryListener()
        refreshRadios()
    }

    val avatarColors = listOf(0xFF987EDC, 0xFF00E5FF, 0xFFEC407A, 0xFF00E676, 0xFFFF9800, 0xFF42A5F5)

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        // Exact Android NetworkStudioScreen Top Bar
        Surface(
            color = palette.panel,
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    "Voltar",
                    tint = palette.text,
                    modifier = Modifier.size(22.dp).clickable(onClick = onBack)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WifiTethering, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kodanima Online & Servidor Local", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = palette.text)
                    }
                    Text("Desenho colaborativo em tempo real via Wi-Fi / Hotspot / Bluetooth", fontSize = 11.sp, color = palette.textDim)
                }
                if (coop.isConnected || coop.isHosting) {
                    Button(
                        onClick = onOpenEditor,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                    ) { Text("Desenhar Juntos", fontSize = 11.5.sp) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { coop.stopAll() }) { Text("Desconectar", color = palette.danger, fontSize = 11.5.sp) }
                }
            }
        }

        // Exact 3 Android Tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = palette.panelAlt,
            contentColor = palette.accent,
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                    color = palette.accent
                )
            }
        ) {
            tabTitles.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            title,
                            fontSize = 12.sp,
                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == idx) palette.accent else palette.textDim
                        )
                    }
                )
            }
        }

        when (selectedTab) {
            0 -> {
                // TAB 1: Minha Conta & Servidor (+ Real Radio Transports!)
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Account card
                    Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Minha Conta Artista", fontWeight = FontWeight.Bold, color = palette.accent, fontSize = 13.5.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape).background(Color(prefs.artistAvatarColorHex)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(draftName.take(1).uppercase().ifEmpty { "K" }, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                                }
                                OutlinedTextField(
                                    value = draftName,
                                    onValueChange = { draftName = it },
                                    label = { Text("Nome do Artista") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        prefs.artistName = draftName.trim().ifEmpty { "Artista Kodanima" }
                                        onWorkspaceChanged()
                                        radioFeedback = "Perfil salvo!"
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                                ) {
                                    Icon(Icons.Default.Check, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Salvar", fontSize = 11.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Cor do Avatar:", fontSize = 11.sp, color = palette.textDim)
                                avatarColors.forEach { hx ->
                                    Box(
                                        Modifier.size(22.dp).clip(CircleShape).background(Color(hx))
                                            .border(if (prefs.artistAvatarColorHex == hx) 2.dp else 1.dp, if (prefs.artistAvatarColorHex == hx) palette.text else palette.border, CircleShape)
                                            .clickable { prefs.artistAvatarColorHex = hx; onWorkspaceChanged() }
                                    )
                                }
                            }
                        }
                    }

                    // 3-Mode Transport Selector (Exact Android Icons: Wifi, WifiTethering, Bluetooth)
                    Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Hub, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Modo de Transporte / Rádio (Hardware Real do SO)", fontWeight = FontWeight.Bold, color = palette.accent, modifier = Modifier.weight(1f), fontSize = 13.sp)
                                OutlinedButton(onClick = { refreshRadios() }) {
                                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Atualizar", fontSize = 10.5.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                SharedNetworkTransportMode.entries.forEach { mode ->
                                    val sel = activeTransport == mode
                                    val icon = when (mode) {
                                        SharedNetworkTransportMode.WIFI_LAN -> Icons.Default.Wifi
                                        SharedNetworkTransportMode.WIFI_DIRECT -> Icons.Default.WifiTethering
                                        SharedNetworkTransportMode.BLUETOOTH -> Icons.Default.Bluetooth
                                    }
                                    val statusText = when (mode) {
                                        SharedNetworkTransportMode.WIFI_LAN -> "IP: $localIp"
                                        SharedNetworkTransportMode.WIFI_DIRECT -> wifiStatus?.let { if (it.hardwareDetected) "Hardware OK" else "Sem Wi-Fi" } ?: "Verificando..."
                                        SharedNetworkTransportMode.BLUETOOTH -> btStatus?.let { if (it.enabled) "Ativo" else if (it.hardwareDetected) "Desligado" else "Sem BT" } ?: "Verificando..."
                                    }
                                    Surface(
                                        color = if (sel) palette.accent.copy(alpha = 0.2f) else palette.panelAlt,
                                        shape = RoundedCornerShape(10.dp),
                                        border = androidx.compose.foundation.BorderStroke(if (sel) 1.5.dp else 1.dp, if (sel) palette.accent else palette.border),
                                        modifier = Modifier.weight(1f).clickable {
                                            activeTransport = mode
                                            prefs.preferredTransport = mode.id
                                            onWorkspaceChanged()
                                        }
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Icon(icon, null, tint = if (sel) palette.accent else palette.textDim, modifier = Modifier.size(18.dp))
                                                Text(mode.labelPt, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(statusText, fontSize = 10.sp, color = palette.secondary)
                                        }
                                    }
                                }
                            }
                            if (activeTransport == SharedNetworkTransportMode.BLUETOOTH) {
                                val bt = btStatus
                                Text(bt?.detailPt ?: "Consultando adaptador Bluetooth...", fontSize = 11.sp, color = palette.textDim)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { DesktopRadioHardwareEngine.openOsBluetoothSettings() }) {
                                        Icon(Icons.Default.Settings, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Config. Bluetooth do SO", fontSize = 11.sp)
                                    }
                                    Button(
                                        onClick = { selectedTab = 1 },
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)
                                    ) { Text("Buscar Dispositivos", fontSize = 11.sp) }
                                }
                            } else if (activeTransport == SharedNetworkTransportMode.WIFI_DIRECT) {
                                val wf = wifiStatus
                                Text(wf?.detailPt ?: "Consultando interface Wi-Fi Direct...", fontSize = 11.sp, color = palette.textDim)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                hotspotInfo = if (hotspotInfo.active) {
                                                    radioFeedback = DesktopRadioHardwareEngine.stopLocalHotspot()
                                                    SharedHotspotInfo(false)
                                                } else {
                                                    val info = DesktopRadioHardwareEngine.startLocalHotspot("Kodanima-PC")
                                                    radioFeedback = info.detailPt
                                                    info
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = if (hotspotInfo.active) palette.danger else palette.accent, contentColor = Color.White)
                                    ) {
                                        Icon(Icons.Default.WifiTethering, null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(if (hotspotInfo.active) "Parar Hotspot" else "Criar Hotspot Wi-Fi", fontSize = 11.sp)
                                    }
                                    OutlinedButton(onClick = { DesktopRadioHardwareEngine.openOsHotspotSettings() }) {
                                        Icon(Icons.Default.Settings, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Config. Wi-Fi/Hotspot", fontSize = 11.sp)
                                    }
                                }
                                if (hotspotInfo.active) {
                                    Text("SSID: ${hotspotInfo.ssid} • Senha: ${hotspotInfo.passphrase} • Host IP: ${hotspotInfo.hostIp}", fontSize = 11.sp, color = Color(0xFF00E676), fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (radioFeedback.isNotBlank()) {
                                Text(radioFeedback, fontSize = 11.sp, color = palette.secondary)
                            }
                        }
                    }

                    // Server Host + Manual IP Join Row
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.Router, null, tint = palette.accent, modifier = Modifier.size(17.dp))
                                    Text("Hospedar Sala (TCP 8765 / UDP 8766)", fontWeight = FontWeight.Bold, color = palette.text, fontSize = 12.5.sp)
                                }
                                OutlinedTextField(value = roomName, onValueChange = { roomName = it }, label = { Text("Nome da Sala") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        coop.startHost(roomName, prefs.artistId, prefs.artistName, project?.fps ?: 12, project?.frames?.size ?: 1)
                                    }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) { Text("Hospedar Sala", fontSize = 11.sp) }
                                    OutlinedButton(onClick = { clip.setText(AnnotatedString("$localIp:${DesktopCoopNetwork.TCP_PORT}")) }) {
                                        Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copiar IP", fontSize = 11.sp)
                                    }
                                }
                                Text("Seu IP local: $localIp:${DesktopCoopNetwork.TCP_PORT}", fontSize = 11.sp, color = palette.secondary)
                            }
                        }
                        Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.Wifi, null, tint = palette.accent, modifier = Modifier.size(17.dp))
                                    Text("Conectar por IP (LAN / Internet)", fontWeight = FontWeight.Bold, color = palette.text, fontSize = 12.5.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("IP") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = portTxt, onValueChange = { portTxt = it }, label = { Text("Porta") }, singleLine = true, modifier = Modifier.width(88.dp))
                                }
                                Button(onClick = {
                                    coop.joinRoom(ip.trim(), portTxt.trim().toIntOrNull() ?: DesktopCoopNetwork.TCP_PORT, prefs.artistName)
                                }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) { Text("Conectar", fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }

            1 -> {
                // TAB 2: Salas Locais (UDP Beacons + Real Bluetooth Scan + Real Wi-Fi Scan)
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Wifi, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Salas Locais LAN (${discovered.size})", fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = { coop.startDiscoveryListener() }) { Text("Atualizar", fontSize = 10.5.sp) }
                            }
                            if (discovered.isEmpty()) Text("Escutando beacons UDP 8766 (compatível com Android)...", fontSize = 11.sp, color = palette.textDim)
                            discovered.forEach { r ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.panelAlt).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(r.roomName, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text("${r.hostName} • ${r.hostIp}:${r.hostPort}", color = palette.textDim, fontSize = 10.5.sp)
                                    }
                                    Button(onClick = { coop.joinRoom(r.hostIp, r.hostPort, prefs.artistName) }) { Text("Entrar", fontSize = 11.sp) }
                                }
                            }
                        }
                    }

                    // Real Bluetooth Hardware Scan
                    Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Bluetooth, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Dispositivos Bluetooth (${btDevices.size})", fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                                if (btScanning) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                                Spacer(Modifier.width(6.dp))
                                OutlinedButton(enabled = !btScanning, onClick = {
                                    btScanning = true
                                    scope.launch {
                                        val (list, msg) = DesktopRadioHardwareEngine.scanBluetoothDevices()
                                        btDevices = list
                                        radioFeedback = msg
                                        btScanning = false
                                    }
                                }) { Text("Escanear BT", fontSize = 10.5.sp) }
                            }
                            if (btDevices.isEmpty()) Text(btStatus?.detailPt ?: "Clique em Escanear BT para buscar hardware real.", fontSize = 11.sp, color = palette.textDim)
                            btDevices.forEach { d ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.panelAlt).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(d.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text("${d.address} • ${d.statusLabelPt}", color = palette.textDim, fontSize = 10.5.sp)
                                    }
                                    OutlinedButton(onClick = {
                                        scope.launch { radioFeedback = DesktopRadioHardwareEngine.connectBluetoothDevice(d.address) }
                                    }) { Text("Conectar", fontSize = 10.5.sp) }
                                }
                            }
                        }
                    }

                    // Real Wi-Fi Direct / Networks Hardware Scan
                    Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.WifiTethering, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Redes Wi-Fi / P2P (${wifiNetworks.size})", fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                                if (wifiScanning) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                                Spacer(Modifier.width(6.dp))
                                OutlinedButton(enabled = !wifiScanning, onClick = {
                                    wifiScanning = true
                                    scope.launch {
                                        val (list, msg) = DesktopRadioHardwareEngine.scanWifiDirectNetworks()
                                        wifiNetworks = list
                                        radioFeedback = msg
                                        wifiScanning = false
                                    }
                                }) { Text("Escanear Wi-Fi", fontSize = 10.5.sp) }
                            }
                            if (wifiNetworks.isEmpty()) Text(wifiStatus?.detailPt ?: "Clique em Escanear Wi-Fi para listar redes próximas.", fontSize = 11.sp, color = palette.textDim)
                            wifiNetworks.forEach { n ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.panelAlt).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(n.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text("${n.address} • ${n.statusLabelPt}${if (n.signalLabel.isNotBlank()) " • ${n.signalLabel}" else ""}", color = palette.textDim, fontSize = 10.5.sp)
                                    }
                                }
                            }
                        }
                    }
                    if (radioFeedback.isNotBlank()) Text(radioFeedback, fontSize = 11.sp, color = palette.secondary)
                }
            }

            else -> {
                // TAB 3: Amigos & Parcerias (+ Live Connection Log)
                val _ft = friendsTick
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Group, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Text("Amigos & Parcerias (${friends.size})", fontWeight = FontWeight.Bold, color = palette.text)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = newFriendName, onValueChange = { newFriendName = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = newFriendAddr, onValueChange = { newFriendAddr = it }, label = { Text("IP ou MAC") }, singleLine = true, modifier = Modifier.weight(1f))
                                Button(onClick = {
                                    if (newFriendAddr.isNotBlank()) {
                                        friends.add(
                                            SavedFriendEntry(
                                                name = newFriendName.trim().ifEmpty { "Parceiro" },
                                                address = newFriendAddr.trim(),
                                                transport = activeTransport.id
                                            )
                                        )
                                        newFriendName = ""; newFriendAddr = ""
                                        friendsTick++; onWorkspaceChanged()
                                    }
                                }, colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.accentFg)) {
                                    Icon(Icons.Default.PersonAdd, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Adicionar", fontSize = 11.sp)
                                }
                            }
                            if (friends.isEmpty()) Text("Nenhum amigo salvo ainda. Adicione o IP/MAC do celular ou PC parceiro.", fontSize = 11.sp, color = palette.textDim)
                            friends.forEach { fr ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.panelAlt).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(fr.name, color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text("${fr.address} • ${fr.transport}", color = palette.textDim, fontSize = 10.5.sp)
                                    }
                                    OutlinedButton(onClick = {
                                        if (fr.address.contains(':')) {
                                            scope.launch { radioFeedback = DesktopRadioHardwareEngine.connectBluetoothDevice(fr.address) }
                                        } else {
                                            coop.joinRoom(fr.address, DesktopCoopNetwork.TCP_PORT, prefs.artistName)
                                        }
                                    }) { Text("Conectar", fontSize = 10.5.sp) }
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Default.Delete, "Excluir", tint = palette.danger, modifier = Modifier.size(18.dp).clickable {
                                        friends.removeAll { it.id == fr.id }
                                        friendsTick++; onWorkspaceChanged()
                                    })
                                }
                            }
                        }
                    }

                    Surface(color = palette.panel, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Log de Conexão (${peers.size} conectados)", fontWeight = FontWeight.Bold, color = palette.text, modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = onClearLogs) { Text("Limpar", fontSize = 10.5.sp) }
                            }
                            logs.asReversed().take(50).forEach { line ->
                                Text(line, fontSize = 10.5.sp, color = palette.textDim)
                            }
                            if (logs.isEmpty()) Text("Sem eventos registrados ainda.", fontSize = 11.sp, color = palette.textDim)
                        }
                    }
                }
            }
        }
    }
}
