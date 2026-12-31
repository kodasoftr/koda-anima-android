package com.kodanima.desktop

import com.kodanima.shared.platform.SharedHotspotInfo
import com.kodanima.shared.platform.SharedNetworkTransportMode
import com.kodanima.shared.platform.SharedRadioAdapterStatus
import com.kodanima.shared.platform.SharedRadioPeer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Real OS-level Bluetooth & Wi-Fi Direct / P2P / Hotspot hardware bridge for Windows & Linux.
 * - ZERO mock or fake devices: queries real system radios (`bluetoothctl`/`rfkill`/`nmcli`/`iw`
 *   on Linux, PowerShell `Get-PnpDevice`/`Get-NetAdapter` and `netsh wlan` on Windows).
 * - Reports explicit OS diagnostics when hardware or CLI tooling is unavailable.
 */
object DesktopRadioHardwareEngine {

    private fun isWindows(): Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("win")
    private fun isLinux(): Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("linux")

    private fun runCmd(cmd: List<String>, timeoutMs: Long = 5000L): Pair<Int, String> = runCatching {
        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val sb = StringBuilder()
        val reader = Thread({
            runCatching {
                proc.inputStream.bufferedReader().use { br ->
                    val buf = CharArray(2048)
                    var total = 0
                    while (true) {
                        val n = br.read(buf)
                        if (n <= 0) break
                        if (total < 262_144) {
                            val keep = minOf(n, 262_144 - total)
                            sb.append(buf, 0, keep)
                            total += keep
                        }
                    }
                }
            }
        }, "kodanima-radio-cmd").apply { isDaemon = true; start() }

        if (!proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            proc.destroyForcibly()
            runCatching { proc.inputStream.close() }
            reader.join(200L)
            return@runCatching -1 to "Tempo esgotado"
        }
        reader.join(500L)
        proc.exitValue() to sb.toString()
    }.getOrDefault(-1 to "")

    private fun generatePassphrase(): String {
        val chars = "abcdefghijkmnpqrstuvwxyz23456789"
        val rnd = SecureRandom()
        return buildString { repeat(10) { append(chars[rnd.nextInt(chars.length)]) } }
    }

    fun probeBluetoothAdapter(): SharedRadioAdapterStatus = when {
        isLinux() -> probeLinuxBluetooth()
        isWindows() -> probeWindowsBluetooth()
        else -> SharedRadioAdapterStatus(
            mode = SharedNetworkTransportMode.BLUETOOTH,
            hardwareDetected = false,
            enabled = false,
            adapterName = "Indisponível neste SO",
            detailPt = "Suporte direto a Bluetooth implementado para Windows e Linux."
        )
    }

    fun probeWifiDirectAdapter(): SharedRadioAdapterStatus = when {
        isLinux() -> probeLinuxWifiDirect()
        isWindows() -> probeWindowsWifiDirect()
        else -> SharedRadioAdapterStatus(
            mode = SharedNetworkTransportMode.WIFI_DIRECT,
            hardwareDetected = false,
            enabled = false,
            adapterName = "Indisponível neste SO",
            detailPt = "Suporte direto a Wi-Fi Direct / Hotspot implementado para Windows e Linux."
        )
    }

    suspend fun scanBluetoothDevices(): Pair<List<SharedRadioPeer>, String> = withContext(Dispatchers.IO) {
        when {
            isLinux() -> scanLinuxBluetooth()
            isWindows() -> scanWindowsBluetooth()
            else -> emptyList<SharedRadioPeer>() to "Escaneamento Bluetooth disponível no Windows e Linux."
        }
    }

    suspend fun scanWifiDirectNetworks(): Pair<List<SharedRadioPeer>, String> = withContext(Dispatchers.IO) {
        when {
            isLinux() -> scanLinuxWifi()
            isWindows() -> scanWindowsWifi()
            else -> emptyList<SharedRadioPeer>() to "Escaneamento Wi-Fi / P2P disponível no Windows e Linux."
        }
    }

    suspend fun connectBluetoothDevice(address: String): String = withContext(Dispatchers.IO) {
        val safeMac = address.trim()
        if (!Regex("""^[0-9A-Fa-f:]{11,17}$""").matches(safeMac) && isLinux()) {
            return@withContext "Endereço MAC inválido: $safeMac"
        }
        when {
            isLinux() -> {
                val (code, out) = runCmd(listOf("bluetoothctl", "connect", safeMac), timeoutMs = 12000L)
                if (code == 0 && out.contains("Connection successful", ignoreCase = true)) {
                    "Conectado via Bluetooth a $safeMac!"
                } else {
                    "Falha ao conectar ($safeMac): ${out.lines().lastOrNull { it.isNotBlank() }.orEmpty().take(120)}"
                }
            }
            isWindows() -> {
                openOsBluetoothSettings()
                "Abrindo configurações Bluetooth do Windows para parear/conectar $safeMac."
            }
            else -> "Não suportado neste SO."
        }
    }

    suspend fun startLocalHotspot(preferredSsid: String = "Kodanima-PC"): SharedHotspotInfo = withContext(Dispatchers.IO) {
        val ssid = preferredSsid.replace(Regex("[^A-Za-z0-9_-]"), "").take(20).ifEmpty { "Kodanima-PC" }
        val pwd = generatePassphrase()
        when {
            isLinux() -> {
                val (stCode, stOut) = runCmd(listOf("nmcli", "-t", "-f", "DEVICE,TYPE,STATE", "device", "status"))
                val wifiDev = if (stCode == 0) {
                    stOut.lineSequence()
                        .map { it.split(':') }
                        .firstOrNull { it.size >= 2 && it[1] == "wifi" }
                        ?.getOrNull(0)
                } else null
                if (wifiDev.isNullOrBlank()) {
                    return@withContext SharedHotspotInfo(false, detailPt = "Nenhuma interface Wi-Fi detectada via nmcli.")
                }
                val (code, out) = runCmd(
                    listOf("nmcli", "device", "wifi", "hotspot", "ifname", wifiDev, "ssid", ssid, "password", pwd),
                    timeoutMs = 12000L
                )
                if (code == 0) {
                    SharedHotspotInfo(true, ssid = ssid, passphrase = pwd, hostIp = "10.42.0.1", detailPt = "Hotspot Wi-Fi ativo em $wifiDev")
                } else {
                    SharedHotspotInfo(false, detailPt = "Falha ao criar hotspot: ${out.trim().take(140)}")
                }
            }
            isWindows() -> {
                val (setCode, setOut) = runCmd(
                    listOf("netsh", "wlan", "set", "hostednetwork", "mode=allow", "ssid=$ssid", "key=$pwd"),
                    timeoutMs = 8000L
                )
                val (startCode, startOut) = if (setCode == 0) {
                    runCmd(listOf("netsh", "wlan", "start", "hostednetwork"), timeoutMs = 8000L)
                } else setCode to setOut
                if (startCode == 0) {
                    SharedHotspotInfo(true, ssid = ssid, passphrase = pwd, hostIp = "192.168.137.1", detailPt = "Hosted Network Windows ativo!")
                } else {
                    openOsHotspotSettings()
                    SharedHotspotInfo(false, detailPt = "Driver moderno detectado: abri o Hotspot Móvel do Windows (${startOut.trim().take(80)}).")
                }
            }
            else -> SharedHotspotInfo(false, detailPt = "Hotspot não suportado neste SO.")
        }
    }

    suspend fun stopLocalHotspot(): String = withContext(Dispatchers.IO) {
        when {
            isLinux() -> {
                val (code, _) = runCmd(listOf("nmcli", "connection", "down", "Hotspot"), timeoutMs = 6000L)
                if (code == 0) "Hotspot Wi-Fi encerrado." else "Nenhum hotspot ativo."
            }
            isWindows() -> {
                val (code, _) = runCmd(listOf("netsh", "wlan", "stop", "hostednetwork"), timeoutMs = 6000L)
                if (code == 0) "Hosted Network encerrado." else "Nenhum Hosted Network ativo."
            }
            else -> "Não suportado."
        }
    }

    fun openOsBluetoothSettings() {
        runCatching {
            when {
                isWindows() -> ProcessBuilder("cmd", "/c", "start", "ms-settings:bluetooth").start()
                isLinux() -> {
                    val launched = runCatching { ProcessBuilder("blueman-manager").start(); true }.getOrDefault(false)
                    if (!launched) ProcessBuilder("gnome-control-center", "bluetooth").start()
                }
            }
        }
    }

    fun openOsHotspotSettings() {
        runCatching {
            when {
                isWindows() -> ProcessBuilder("cmd", "/c", "start", "ms-settings:network-mobilehotspot").start()
                isLinux() -> {
                    val launched = runCatching { ProcessBuilder("nm-connection-editor").start(); true }.getOrDefault(false)
                    if (!launched) ProcessBuilder("gnome-control-center", "wifi").start()
                }
            }
        }
    }

    // ---- Linux probes ----

    private fun probeLinuxBluetooth(): SharedRadioAdapterStatus {
        val btDir = File("/sys/class/bluetooth")
        val hcis = btDir.listFiles()?.map { it.name }?.filter { it.startsWith("hci") }.orEmpty()
        val (code, out) = runCmd(listOf("bluetoothctl", "show"), timeoutMs = 3000L)
        val hasHw = hcis.isNotEmpty() || (code == 0 && out.contains("Controller", ignoreCase = true))
        val mac = Regex("""Controller\s+([0-9A-Fa-f:]{17})""").find(out)?.groupValues?.getOrNull(1).orEmpty()
        val name = Regex("""Name:\s*(.+)""").find(out)?.groupValues?.getOrNull(1)?.trim()
            ?: hcis.firstOrNull()
            ?: "Sem adaptador Bluetooth"
        val powered = out.contains("Powered: yes", ignoreCase = true)
        val detail = when {
            !hasHw -> "Nenhum rádio Bluetooth encontrado (/sys/class/bluetooth vazio)."
            code != 0 -> "Adaptador ${hcis.joinToString()} detectado (instale bluez/bluetoothctl)."
            powered -> "Bluetooth ligado ($mac) via BlueZ."
            else -> "Bluetooth desligado ($mac) — ligue nas configurações ou via rfkill/bluetoothctl."
        }
        return SharedRadioAdapterStatus(
            mode = SharedNetworkTransportMode.BLUETOOTH,
            hardwareDetected = hasHw,
            enabled = powered,
            adapterName = name,
            localAddress = mac,
            supportsP2pOrHotspot = hasHw,
            detailPt = detail
        )
    }

    private fun scanLinuxBluetooth(): Pair<List<SharedRadioPeer>, String> {
        // Trigger brief scan if bluetoothctl is available
        runCmd(listOf("bluetoothctl", "--timeout", "4", "scan", "on"), timeoutMs = 5500L)
        val (code, out) = runCmd(listOf("bluetoothctl", "devices"), timeoutMs = 3500L)
        if (code != 0) {
            return emptyList<SharedRadioPeer>() to "bluetoothctl indisponível (instale o pacote bluez)."
        }
        val (_, pairedOut) = runCmd(listOf("bluetoothctl", "devices", "Paired"), timeoutMs = 2500L)
        val pairedSet = Regex("""([0-9A-Fa-f:]{17})""").findAll(pairedOut).map { it.groupValues[1] }.toSet()
        val list = out.lineSequence().mapNotNull { line ->
            val m = Regex("""^Device\s+([0-9A-Fa-f:]{17})\s+(.+)$""").find(line.trim()) ?: return@mapNotNull null
            val mac = m.groupValues[1]
            val name = m.groupValues[2].trim().ifEmpty { mac }
            val paired = mac in pairedSet
            SharedRadioPeer(
                id = "bt_$mac",
                name = name,
                address = mac,
                mode = SharedNetworkTransportMode.BLUETOOTH,
                statusLabelPt = if (paired) "Pareado" else "Encontrado",
                pairedOrConnected = paired
            )
        }.toList()
        val msg = if (list.isEmpty()) "Nenhum dispositivo Bluetooth próximo encontrado." else "${list.size} dispositivo(s) Bluetooth encontrado(s)."
        return list to msg
    }

    private fun probeLinuxWifiDirect(): SharedRadioAdapterStatus {
        val (stCode, stOut) = runCmd(listOf("nmcli", "-t", "-f", "DEVICE,TYPE,STATE,CONNECTION", "device", "status"), timeoutMs = 3500L)
        val wifiLine = if (stCode == 0) {
            stOut.lineSequence().map { it.split(':') }.firstOrNull { it.size >= 3 && it[1] == "wifi" }
        } else null
        val (_, iwOut) = runCmd(listOf("iw", "list"), timeoutMs = 3000L)
        val supportsP2p = iwOut.contains("P2P-client", ignoreCase = true) || iwOut.contains("P2P-GO", ignoreCase = true)
        val supportsAp = iwOut.contains("* AP", ignoreCase = true)
        val hasHw = wifiLine != null || supportsP2p || supportsAp
        val enabled = wifiLine?.getOrNull(2)?.equals("unavailable", ignoreCase = true) == false
        val devName = wifiLine?.getOrNull(0) ?: "Sem interface Wi-Fi"
        val conn = wifiLine?.getOrNull(3).orEmpty()
        val detail = when {
            !hasHw -> "Nenhum rádio Wi-Fi detectado via nmcli/iw."
            supportsP2p && supportsAp -> "Interface $devName suporta Wi-Fi Direct (P2P) e Hotspot (AP)."
            supportsAp -> "Interface $devName suporta Hotspot Wi-Fi local (AP)."
            enabled -> "Interface $devName ativa${if (conn.isNotBlank()) " ($conn)" else ""}."
            else -> "Interface $devName indisponível."
        }
        return SharedRadioAdapterStatus(
            mode = SharedNetworkTransportMode.WIFI_DIRECT,
            hardwareDetected = hasHw,
            enabled = enabled,
            adapterName = devName,
            localAddress = conn,
            supportsP2pOrHotspot = supportsP2p || supportsAp,
            detailPt = detail
        )
    }

    private fun scanLinuxWifi(): Pair<List<SharedRadioPeer>, String> {
        val (code, out) = runCmd(
            listOf("nmcli", "-t", "-f", "SSID,BSSID,SIGNAL,SECURITY", "device", "wifi", "list", "--rescan", "yes"),
            timeoutMs = 8000L
        )
        if (code != 0) {
            return emptyList<SharedRadioPeer>() to "nmcli indisponível (instale NetworkManager para escanear Wi-Fi)."
        }
        val peers = out.lineSequence().mapNotNull { line ->
            val clean = line.replace("\\:", "#")
            val parts = clean.split(':')
            if (parts.size < 3) return@mapNotNull null
            val ssid = parts[0].trim().ifEmpty { "(Rede Oculta)" }
            val bssid = parts[1].replace("#", ":").trim()
            val sig = parts[2].trim()
            val sec = parts.getOrNull(3)?.trim().orEmpty()
            SharedRadioPeer(
                id = "wifi_$bssid",
                name = ssid,
                address = bssid,
                mode = SharedNetworkTransportMode.WIFI_DIRECT,
                statusLabelPt = if (sec.isBlank()) "Aberta" else sec,
                signalLabel = if (sig.isNotBlank()) "$sig%" else ""
            )
        }.distinctBy { it.name + it.address }.take(20).toList()
        val msg = if (peers.isEmpty()) "Nenhuma rede Wi-Fi detectada." else "${peers.size} rede(s) Wi-Fi encontrada(s)."
        return peers to msg
    }

    // ---- Windows probes ----

    private fun probeWindowsBluetooth(): SharedRadioAdapterStatus {
        val ps = "Get-PnpDevice -Class Bluetooth -Status OK | Select-Object -ExpandProperty FriendlyName"
        val (code, out) = runCmd(listOf("powershell", "-NoProfile", "-Command", ps), timeoutMs = 4500L)
        val lines = if (code == 0) out.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList() else emptyList()
        val radioName = lines.firstOrNull {
            it.contains("Radio", true) || it.contains("Adapter", true) || it.contains("Intel", true) || it.contains("Realtek", true) || it.contains("Qualcomm", true)
        } ?: lines.firstOrNull()
        val hasHw = radioName != null
        return SharedRadioAdapterStatus(
            mode = SharedNetworkTransportMode.BLUETOOTH,
            hardwareDetected = hasHw,
            enabled = hasHw,
            adapterName = radioName ?: "Sem adaptador Bluetooth",
            supportsP2pOrHotspot = hasHw,
            detailPt = if (hasHw) "Bluetooth ativo no Windows (${lines.size} dispositivo(s)/serviço(s) OK)." else "Nenhum rádio Bluetooth ativo detectado via PnP."
        )
    }

    private fun scanWindowsBluetooth(): Pair<List<SharedRadioPeer>, String> {
        val ps = "Get-PnpDevice -Class Bluetooth -Status OK | ForEach-Object { \"\$(\$_.FriendlyName)|\$(\$_.InstanceId)\" }"
        val (code, out) = runCmd(listOf("powershell", "-NoProfile", "-Command", ps), timeoutMs = 5000L)
        if (code != 0) return emptyList<SharedRadioPeer>() to "Não foi possível consultar Bluetooth via PowerShell."
        val peers = out.lineSequence().mapNotNull { line ->
            val p = line.trim().split('|')
            if (p.size < 2 || p[0].isBlank()) return@mapNotNull null
            val name = p[0].trim()
            val inst = p[1].trim()
            // Skip low-level enumerator pseudo-entries
            if (name.contains("Enumerator", true) || name.contains("Protocol", true)) return@mapNotNull null
            val macMatch = Regex("""([0-9A-Fa-f]{12})""").find(inst)?.groupValues?.getOrNull(1)
            val addr = if (macMatch != null) macMatch.chunked(2).joinToString(":") else inst.take(24)
            SharedRadioPeer(
                id = "bt_$addr",
                name = name,
                address = addr,
                mode = SharedNetworkTransportMode.BLUETOOTH,
                statusLabelPt = "Pareado / OK",
                pairedOrConnected = true
            )
        }.toList()
        val msg = if (peers.isEmpty()) "Nenhum dispositivo Bluetooth pareado encontrado." else "${peers.size} dispositivo(s) Bluetooth ativo(s)."
        return peers to msg
    }

    private fun probeWindowsWifiDirect(): SharedRadioAdapterStatus {
        val (ifCode, ifOut) = runCmd(listOf("netsh", "wlan", "show", "interfaces"), timeoutMs = 4000L)
        val (_, drvOut) = runCmd(listOf("netsh", "wlan", "show", "drivers"), timeoutMs = 4000L)
        val desc = Regex("""Description\s*:\s*(.+)""", RegexOption.IGNORE_CASE).find(ifOut)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex("""Descrição\s*:\s*(.+)""", RegexOption.IGNORE_CASE).find(ifOut)?.groupValues?.getOrNull(1)?.trim()
        val state = Regex("""State\s*:\s*(.+)""", RegexOption.IGNORE_CASE).find(ifOut)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex("""Estado\s*:\s*(.+)""", RegexOption.IGNORE_CASE).find(ifOut)?.groupValues?.getOrNull(1)?.trim()
            ?: ""
        val ssid = Regex("""^\s*SSID\s*:\s*(.+)""", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)).find(ifOut)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val hasHw = ifCode == 0 && !desc.isNullOrBlank()
        val supportsHosted = drvOut.contains("Hosted network supported  : Yes", ignoreCase = true) ||
            drvOut.contains("Rede hospedada compatível  : Sim", ignoreCase = true) ||
            drvOut.contains("Wi-Fi Direct", ignoreCase = true)
        val enabled = hasHw && (state.contains("connected", true) || state.contains("conectado", true) || state.contains("disconnected", true))
        val detail = when {
            !hasHw -> "Nenhuma interface Wi-Fi encontrada (netsh wlan)."
            supportsHosted -> "Suporta Wi-Fi Direct / Hosted Network • Estado: $state"
            else -> "Interface Wi-Fi ativa • Estado: $state (use Hotspot Móvel do Windows)."
        }
        return SharedRadioAdapterStatus(
            mode = SharedNetworkTransportMode.WIFI_DIRECT,
            hardwareDetected = hasHw,
            enabled = enabled,
            adapterName = desc ?: "Sem interface Wi-Fi",
            localAddress = ssid,
            supportsP2pOrHotspot = supportsHosted || hasHw,
            detailPt = detail
        )
    }

    private fun scanWindowsWifi(): Pair<List<SharedRadioPeer>, String> {
        val (code, out) = runCmd(listOf("netsh", "wlan", "show", "networks", "mode=bssid"), timeoutMs = 6000L)
        if (code != 0) return emptyList<SharedRadioPeer>() to "Não foi possível listar redes Wi-Fi (netsh wlan)."
        val peers = mutableListOf<SharedRadioPeer>()
        var curSsid = ""
        var curAuth = ""
        var curBssid = ""
        for (rawLine in out.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.startsWith("SSID ", true) && line.contains(':') -> {
                    curSsid = line.substringAfter(':').trim().ifEmpty { "(Rede Oculta)" }
                    curBssid = ""
                }
                line.startsWith("Authentication", true) || line.startsWith("Autenticação", true) -> {
                    curAuth = line.substringAfter(':').trim()
                }
                line.startsWith("BSSID ", true) && line.contains(':') -> {
                    curBssid = line.substringAfter(':').trim()
                }
                (line.startsWith("Signal", true) || line.startsWith("Sinal", true)) && line.contains(':') -> {
                    val sig = line.substringAfter(':').trim()
                    if (curSsid.isNotBlank()) {
                        peers.add(
                            SharedRadioPeer(
                                id = "wifi_${curBssid.ifEmpty { curSsid }}",
                                name = curSsid,
                                address = curBssid,
                                mode = SharedNetworkTransportMode.WIFI_DIRECT,
                                statusLabelPt = curAuth.ifEmpty { "Wi-Fi" },
                                signalLabel = sig
                            )
                        )
                    }
                }
            }
        }
        val unique = peers.distinctBy { it.name + it.address }.take(20)
        val msg = if (unique.isEmpty()) "Nenhuma rede Wi-Fi detectada." else "${unique.size} rede(s) Wi-Fi encontrada(s)."
        return unique to msg
    }
}
