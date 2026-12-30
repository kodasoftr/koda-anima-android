package com.kodanima.desktop

import java.io.BufferedReader
import java.io.InputStreamReader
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
import java.util.Collections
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
 * Uses idle read-timeout continuation so quiet sessions never disconnect prematurely.
 */
class DesktopCoopNetwork {
    companion object {
        const val TCP_PORT = 8765
        const val UDP_PORT = 8766
        const val BEACON_PREFIX = "KODANIMA_ROOM_BEACON_V2"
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

    fun localLanIp(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull() ?: "127.0.0.1"
    }

    fun startDiscoveryListener() {
        if (discoveryRunning.getAndSet(true)) return
        Thread {
            runCatching {
                DatagramSocket(null).use { sock ->
                    sock.reuseAddress = true
                    sock.broadcast = true
                    sock.soTimeout = 1000
                    sock.bind(InetSocketAddress(UDP_PORT))
                    val buf = ByteArray(2048)
                    while (discoveryRunning.get()) {
                        try {
                            val pkt = DatagramPacket(buf, buf.size)
                            sock.receive(pkt)
                            val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                            if (msg.startsWith(BEACON_PREFIX)) {
                                val parts = msg.split("|")
                                if (parts.size >= 5) {
                                    events.add(
                                        CoopEvent.RoomFound(
                                            DiscoveredRoom(
                                                roomId = parts.getOrElse(1) { pkt.address.hostAddress },
                                                roomName = parts.getOrElse(2) { "Sala Kodanima" },
                                                hostName = parts.getOrElse(3) { "Host" },
                                                hostIp = pkt.address.hostAddress ?: "127.0.0.1",
                                                hostPort = parts.getOrElse(4) { TCP_PORT.toString() }.toIntOrNull() ?: TCP_PORT,
                                                fps = parts.getOrElse(5) { "12" }.toIntOrNull() ?: 12,
                                                frameCount = parts.getOrElse(6) { "1" }.toIntOrNull() ?: 1
                                            )
                                        )
                                    )
                                }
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
        val ip = localLanIp()

        Thread {
            try {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(TCP_PORT))
                }
                serverSocket = ss
                events.add(CoopEvent.Log("Host ativo em $ip:$TCP_PORT ($roomName)"))
                startBeaconSender(roomName, artistId, artistName, fps, frameCount)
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
                            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                            while (running.get()) {
                                val line = try {
                                    reader.readLine() ?: break
                                } catch (_: SocketTimeoutException) {
                                    continue
                                }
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
                    }.apply { isDaemon = true; start() }
                }
            } catch (e: Exception) {
                events.add(CoopEvent.Disconnected("Erro ao hospedar: ${e.message}"))
            }
        }.apply { isDaemon = true; name = "kodanima-tcp-host"; start() }
    }

    private fun startBeaconSender(roomName: String, id: String, hostName: String, fps: Int, frames: Int) {
        Thread {
            runCatching {
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    val bcast = InetAddress.getByName("255.255.255.255")
                    val safeId = id.replace("|", "_").replace("\n", " ").replace("\r", " ")
                    val safeRoom = roomName.replace("|", " ").replace("\n", " ").replace("\r", " ")
                    val safeHost = hostName.replace("|", " ").replace("\n", " ").replace("\r", " ")
                    val payload = "$BEACON_PREFIX|$safeId|$safeRoom|$safeHost|$TCP_PORT|$fps|$frames".toByteArray(Charsets.UTF_8)
                    while (running.get() && isHosting) {
                        runCatching { sock.send(DatagramPacket(payload, payload.size, bcast, UDP_PORT)) }
                        Thread.sleep(2000)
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
                val sock = Socket(ip, port)
                sock.soTimeout = 1000
                clientSocket = sock
                clientWriter = PrintWriter(sock.getOutputStream(), true)
                isConnected = true
                activeRoomName = "$ip:$port"
                events.add(CoopEvent.Log("Conectado em $ip:$port"))
                val safeArtist = artistName.replace("|", " ").replace("\n", " ").replace("\r", " ")
                clientWriter?.let { w -> synchronized(w) { w.println("HELLO|$safeArtist") } }
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                while (running.get()) {
                    val line = try {
                        reader.readLine() ?: break
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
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
