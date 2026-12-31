package com.kodanima.desktop

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.kodanima.shared.platform.SharedCoopWireConstants
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.PrintWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

sealed class CoopEvent {
    data class Log(val text: String) : CoopEvent()
    data class RoomFound(val room: DiscoveredRoom) : CoopEvent()
    data class PeerJoined(val peer: ConnectedPeer) : CoopEvent()
    data class PeerLeft(val peerId: String) : CoopEvent()
    data class RemoteStroke(val frameIndex: Int, val layerIndex: Int, val stroke: DrawingStroke) : CoopEvent()
    data class RemoteAddFrame(val insertAt: Int) : CoopEvent()
    data class RemoteUndo(val strokeId: String) : CoopEvent()
    data class Disconnected(val reason: String) : CoopEvent()
}

/**
 * Real TCP 8765 + UDP 8766 LAN/Internet cooperative engine compatible with Android Kodanima.
 * Uses JSON `KODANIMA_ROOM_BEACON_V2` beacons (matching Android's `MultiplayerStudioEngine`),
 * also accepts legacy pipe-delimited beacons, and enforces bounded TCP line reads.
 */
class DesktopCoopNetwork {
    companion object {
        const val TCP_PORT = SharedCoopWireConstants.TCP_PORT
        const val UDP_PORT = SharedCoopWireConstants.UDP_BEACON_PORT
        const val BEACON_PREFIX = "KODANIMA_ROOM_BEACON_V2"
        private const val MAX_TCP_LINE_BYTES = 2 * 1024 * 1024
    }

    val events = ConcurrentLinkedQueue<CoopEvent>()
    private val running = AtomicBoolean(false)
    private val discoveryRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var clientWriter: PrintWriter? = null
    private val peerWriters = ConcurrentHashMap<String, PrintWriter>()

    @Volatile var isHosting: Boolean = false
        private set
    @Volatile var isConnected: Boolean = false
        private set
    @Volatile var activeRoomName: String = ""
        private set
    @Volatile private var activeRoomId: String = ""
    @Volatile private var activeHostId: String = ""

    fun localLanIp(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull() ?: "127.0.0.1"
    }

    private fun localBroadcastTargets(): List<InetAddress> {
        val targets = linkedSetOf<InetAddress>()
        runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .forEach { iface ->
                    iface.interfaceAddresses.forEach { addr ->
                        val bcast = addr.broadcast
                        if (bcast is Inet4Address) targets.add(bcast)
                    }
                }
        }
        return targets.toList()
    }

    private fun localIpv4Set(): Set<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .toSet()
    }.getOrDefault(emptySet())

    private fun readLineBounded(input: InputStream, maxBytes: Int = MAX_TCP_LINE_BYTES): String? {
        val baos = ByteArrayOutputStream(256)
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString(Charsets.UTF_8.name())
            }
            if (b == '\n'.code) {
                return baos.toString(Charsets.UTF_8.name()).trimEnd('\r')
            }
            if (baos.size() < maxBytes) {
                baos.write(b)
            } else {
                // Drain remaining bytes until newline to stay framed safely without OOM
                var next = input.read()
                while (next != -1 && next != '\n'.code) {
                    next = input.read()
                }
                return ""
            }
        }
    }

    private fun parseBeaconPacket(msg: String, senderIp: String, localIps: Set<String>): DiscoveredRoom? {
        val trimmed = msg.trim()
        if (trimmed.isEmpty()) return null

        // 1. Primary JSON format (matches Android MultiplayerStudioEngine.kt)
        if (trimmed.startsWith("{")) {
            val json = runCatching { JsonParser.parseString(trimmed).asJsonObject }.getOrNull() ?: return null
            val magic = json.get("magic")?.asString.orEmpty()
            if (magic != BEACON_PREFIX && magic != "KODANIMA_ROOM_BEACON_V1") return null
            val roomId = json.get("roomId")?.asString.orEmpty().ifBlank { senderIp }
            val hostId = json.get("hostId")?.asString.orEmpty()
            val hostIp = senderIp.ifBlank { json.get("hostIp")?.asString.orEmpty() }.ifBlank { "127.0.0.1" }
            if (isHosting && (roomId == activeRoomId || hostId == activeHostId || hostIp in localIps)) {
                return null
            }
            return DiscoveredRoom(
                roomId = roomId,
                roomName = json.get("roomName")?.asString?.ifBlank { "Sala Kodanima" } ?: "Sala Kodanima",
                hostName = json.get("hostName")?.asString?.ifBlank { "Host" } ?: "Host",
                hostIp = hostIp,
                hostPort = json.get("hostPort")?.asInt ?: TCP_PORT,
                fps = json.get("fps")?.asInt ?: 12,
                frameCount = json.get("frameCount")?.asInt ?: 1
            )
        }

        // 2. Legacy pipe-delimited fallback for older desktop builds
        if (trimmed.startsWith(BEACON_PREFIX)) {
            val parts = trimmed.split("|")
            if (parts.size >= 5) {
                val roomId = parts.getOrElse(1) { senderIp }
                if (isHosting && (roomId == activeHostId || senderIp in localIps)) return null
                return DiscoveredRoom(
                    roomId = roomId,
                    roomName = parts.getOrElse(2) { "Sala Kodanima" },
                    hostName = parts.getOrElse(3) { "Host" },
                    hostIp = senderIp.ifBlank { "127.0.0.1" },
                    hostPort = parts.getOrElse(4) { TCP_PORT.toString() }.toIntOrNull() ?: TCP_PORT,
                    fps = parts.getOrElse(5) { "12" }.toIntOrNull() ?: 12,
                    frameCount = parts.getOrElse(6) { "1" }.toIntOrNull() ?: 1
                )
            }
        }
        return null
    }

    fun startDiscoveryListener() {
        if (discoveryRunning.getAndSet(true)) return
        Thread {
            runCatching {
                val localIps = localIpv4Set()
                DatagramSocket(null).use { sock ->
                    sock.reuseAddress = true
                    sock.broadcast = true
                    sock.soTimeout = 1000
                    sock.bind(InetSocketAddress(UDP_PORT))
                    val buf = ByteArray(16_384)
                    val pkt = DatagramPacket(buf, buf.size)
                    while (discoveryRunning.get()) {
                        try {
                            pkt.length = buf.size
                            sock.receive(pkt)
                            val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                            val senderIp = pkt.address?.hostAddress.orEmpty()
                            parseBeaconPacket(msg, senderIp, localIps)?.let { room ->
                                events.add(CoopEvent.RoomFound(room))
                            }
                        } catch (_: SocketTimeoutException) {
                            // Keep listening silently
                        }
                    }
                }
            }
            discoveryRunning.set(false)
        }.apply { isDaemon = true; name = "kodanima-udp-discovery"; start() }
    }

    fun startHost(roomName: String, artistId: String, artistName: String, fps: Int, frameCount: Int) {
        stopAll()
        running.set(true)
        isHosting = true
        isConnected = true
        activeRoomName = roomName
        activeRoomId = "room_${UUID.randomUUID().toString().take(8)}"
        activeHostId = artistId
        val ip = localLanIp()

        Thread {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(TCP_PORT))
                }
                serverSocket = ss
                events.add(CoopEvent.Log("Host ativo em $ip:$TCP_PORT ($roomName)"))
                startBeaconSender(activeRoomId, roomName, artistId, artistName, ip, fps, frameCount)
                while (running.get()) {
                    val sock = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    sock.soTimeout = 1000
                    val pid = "peer_${sock.port}"
                    val writer = PrintWriter(sock.getOutputStream(), true)
                    peerWriters[pid] = writer
                    events.add(CoopEvent.PeerJoined(ConnectedPeer(pid, "Artista ${sock.inetAddress.hostAddress}")))
                    Thread {
                        try {
                            val input = BufferedInputStream(sock.getInputStream())
                            while (running.get()) {
                                val line = try {
                                    readLineBounded(input) ?: break
                                } catch (_: SocketTimeoutException) {
                                    continue
                                }
                                if (line.isEmpty()) continue
                                handleIncomingLine(line)
                                peerWriters.forEach { (id, w) ->
                                    if (id != pid) runCatching { synchronized(w) { w.println(line) } }
                                }
                            }
                        } finally {
                            peerWriters.remove(pid)
                            runCatching { sock.close() }
                            events.add(CoopEvent.PeerLeft(pid))
                        }
                    }.apply { isDaemon = true; name = "kodanima-tcp-peer-$pid"; start() }
                }
            } catch (e: Exception) {
                events.add(CoopEvent.Disconnected("Erro ao hospedar: ${e.message}"))
            }
        }.apply { isDaemon = true; name = "kodanima-tcp-host"; start() }
    }

    private fun startBeaconSender(
        roomId: String,
        roomName: String,
        hostId: String,
        hostName: String,
        hostIp: String,
        fps: Int,
        frames: Int
    ) {
        Thread {
            runCatching {
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    val safeRoom = SharedCoopWireConstants.sanitizeWireToken(roomName, 64).ifEmpty { "Sala Kodanima" }
                    val safeHost = SharedCoopWireConstants.sanitizeWireToken(hostName, 48).ifEmpty { "Host" }
                    val safeHostId = SharedCoopWireConstants.sanitizeWireToken(hostId, 64)
                    val targets = localBroadcastTargets()
                    while (running.get() && isHosting) {
                        val json = JsonObject().apply {
                            addProperty("magic", BEACON_PREFIX)
                            addProperty("roomId", roomId)
                            addProperty("roomName", safeRoom)
                            addProperty("hostId", safeHostId)
                            addProperty("hostName", safeHost)
                            addProperty("hostAvatarColor", 0xFF987EDCL)
                            addProperty("hostIp", hostIp)
                            addProperty("hostPort", TCP_PORT)
                            addProperty("controlPort", 0)
                            addProperty("frameCount", frames)
                            addProperty("fps", fps)
                            addProperty("peerCount", peerWriters.size + 1)
                        }
                        val payload = json.toString().toByteArray(Charsets.UTF_8)
                        for (bcast in targets) {
                            runCatching { sock.send(DatagramPacket(payload, payload.size, bcast, UDP_PORT)) }
                        }
                        Thread.sleep(1600)
                    }
                }
            }
        }.apply { isDaemon = true; name = "kodanima-udp-beacon"; start() }
    }

    fun joinRoom(ip: String, port: Int, artistName: String) {
        stopAll()
        running.set(true)
        Thread {
            try {
                val sock = Socket()
                sock.connect(InetSocketAddress(ip, port), 4500)
                sock.soTimeout = 1000
                clientSocket = sock
                clientWriter = PrintWriter(sock.getOutputStream(), true)
                isConnected = true
                activeRoomName = "$ip:$port"
                events.add(CoopEvent.Log("Conectado em $ip:$port"))
                val safeArtist = SharedCoopWireConstants.sanitizeWireToken(artistName, 48).ifEmpty { "Artista" }
                clientWriter?.let { w -> synchronized(w) { w.println("HELLO|$safeArtist") } }
                val input = BufferedInputStream(sock.getInputStream())
                while (running.get()) {
                    val line = try {
                        readLineBounded(input) ?: break
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    if (line.isEmpty()) continue
                    handleIncomingLine(line)
                }
                events.add(CoopEvent.Disconnected("Conexão encerrada pelo host."))
            } catch (e: Exception) {
                events.add(CoopEvent.Disconnected("Falha ao conectar em $ip:$port — ${e.message}"))
            } finally {
                isConnected = false
            }
        }.apply { isDaemon = true; name = "kodanima-tcp-client"; start() }
    }

    fun sendStroke(frameIdx: Int, layerIdx: Int, stroke: DrawingStroke) {
        val json = DesktopStorage.toCompactJson(stroke).replace("\n", " ")
        broadcastLine("STROKE|$frameIdx|$layerIdx|$json")
    }

    fun sendAddFrame(insertAt: Int) {
        broadcastLine("ADD_FRAME|$insertAt")
    }

    fun sendUndo(strokeId: String) {
        broadcastLine("UNDO|$strokeId")
    }

    private fun broadcastLine(line: String) {
        if (isHosting) {
            peerWriters.values.forEach { w -> runCatching { synchronized(w) { w.println(line) } } }
        } else {
            clientWriter?.let { w -> runCatching { synchronized(w) { w.println(line) } } }
        }
    }

    private fun handleIncomingLine(line: String) {
        val parts = line.split("|", limit = 4)
        when (parts.firstOrNull()) {
            "STROKE" -> if (parts.size == 4) {
                val fi = parts[1].toIntOrNull() ?: return
                val li = parts[2].toIntOrNull() ?: return
                val ds = DesktopStorage.fromJson(parts[3], DrawingStroke::class.java) ?: return
                events.add(CoopEvent.RemoteStroke(fi, li, ds))
            }
            "ADD_FRAME" -> parts.getOrNull(1)?.toIntOrNull()?.let { events.add(CoopEvent.RemoteAddFrame(it)) }
            "UNDO" -> parts.getOrNull(1)?.let { events.add(CoopEvent.RemoteUndo(it)) }
            "HELLO" -> parts.getOrNull(1)?.let { events.add(CoopEvent.Log("$it entrou na sessão.")) }
        }
    }

    fun stopAll() {
        running.set(false)
        isHosting = false
        isConnected = false
        activeRoomName = ""
        activeRoomId = ""
        activeHostId = ""
        peerWriters.values.forEach { runCatching { it.close() } }
        peerWriters.clear()
        runCatching { clientWriter?.close() }
        clientWriter = null
        runCatching { clientSocket?.close() }
        clientSocket = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}
