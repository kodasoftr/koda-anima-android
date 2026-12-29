package com.example.engine

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat

data class WifiDirectPeerItem(
    val deviceName: String,
    val deviceAddress: String,
    val statusLabel: String,
    val isConnected: Boolean = false
)

/**
 * Native Android Wi-Fi Direct (`WifiP2pManager`) + Local-Only Hotspot (`WifiManager.startLocalOnlyHotspot`)
 * helper for direct peer-to-peer pairing without requiring a router or internet access.
 */
class WifiDirectP2pHelper(
    private val context: Context,
    private val onPeersChanged: (List<WifiDirectPeerItem>) -> Unit,
    private val onP2pConnected: (isGroupOwner: Boolean, groupOwnerIp: String) -> Unit,
    private val onStatusMessage: (String) -> Unit,
    private val onHotspotStarted: ((ssid: String, passphrase: String, hostIp: String) -> Unit)? = null,
    private val onHotspotStopped: (() -> Unit)? = null
) {
    companion object {
        private const val TAG = "WifiDirectP2pHelper"

        private fun statusToLabel(status: Int): String = when (status) {
            WifiP2pDevice.CONNECTED -> "Conectado"
            WifiP2pDevice.INVITED -> "Convidado"
            WifiP2pDevice.FAILED -> "Falhou"
            WifiP2pDevice.AVAILABLE -> "Disponível"
            WifiP2pDevice.UNAVAILABLE -> "Indisponível"
            else -> "Desconhecido"
        }
    }

    private var manager: WifiP2pManager? = null
    private var channel: WifiP2pManager.Channel? = null
    private var isRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            val mgr = manager ?: return
            val ch = channel ?: return
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (!PermissionHelper.hasWifiDirectPermission(ctx)) return
                    try {
                        mgr.requestPeers(ch) { peerList ->
                            val items = peerList.deviceList.map { d ->
                                WifiDirectPeerItem(
                                    deviceName = d.deviceName.ifBlank { d.deviceAddress },
                                    deviceAddress = d.deviceAddress,
                                    statusLabel = statusToLabel(d.status),
                                    isConnected = d.status == WifiP2pDevice.CONNECTED
                                )
                            }
                            onPeersChanged(items)
                        }
                    } catch (e: SecurityException) {
                        Log.w(TAG, "Missing permission for requestPeers: ${e.message}")
                    } catch (e: Throwable) {
                        Log.w(TAG, "requestPeers unavailable: ${e.message}")
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val netInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java)
                    } else {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO) as? NetworkInfo
                    }
                    if (netInfo?.isConnected == true) {
                        requestGroupInfoNow()
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestGroupInfoNow() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!PermissionHelper.hasWifiDirectPermission(context)) return
        try {
            mgr.requestConnectionInfo(ch) { info ->
                val ownerIp = info?.groupOwnerAddress?.hostAddress
                if (info?.groupFormed == true && !ownerIp.isNullOrBlank()) {
                    onP2pConnected(info.isGroupOwner, ownerIp)
                }
            }
        } catch (_: Throwable) {}
    }

    fun start() {
        if (manager == null) {
            manager = runCatching {
                context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
            }.getOrNull()
        }
        val mgr = manager ?: run {
            onStatusMessage("Este dispositivo não suporta Wi-Fi Direct.")
            return
        }
        if (channel == null) {
            channel = runCatching {
                mgr.initialize(context, Looper.getMainLooper(), null)
            }.getOrNull()
            if (channel == null) {
                onStatusMessage("Wi-Fi Direct indisponível neste hardware.")
                return
            }
        }
        if (!isRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
            }
            val registered = runCatching {
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
                true
            }.getOrDefault(false)
            isRegistered = registered
        }
        requestGroupInfoNow()
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers() {
        start()
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!PermissionHelper.hasWifiDirectPermission(context)) {
            onStatusMessage("Permissão de pareamento por proximidade (Wi-Fi Direct) necessária.")
            return
        }
        try {
            mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onStatusMessage("Buscando dispositivos próximos via Wi-Fi Direct...")
                }

                override fun onFailure(reason: Int) {
                    onStatusMessage("Wi-Fi Direct: ative o Wi-Fi para descobrir celulares próximos (cód. $reason).")
                }
            })
        } catch (_: SecurityException) {
            onStatusMessage("Permissão Wi-Fi Direct negada.")
        } catch (e: Throwable) {
            onStatusMessage("Wi-Fi Direct indisponível (${e.javaClass.simpleName}).")
        }
    }

    @SuppressLint("MissingPermission")
    fun createGroupForHosting() {
        start()
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!PermissionHelper.hasWifiDirectPermission(context)) return
        try {
            mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onStatusMessage("Grupo Wi-Fi Direct criado! Amigos podem parear diretamente.")
                    mainHandler.postDelayed({ requestGroupInfoNow() }, 300L)
                    mainHandler.postDelayed({ requestGroupInfoNow() }, 950L)
                }

                override fun onFailure(reason: Int) {
                    if (reason == WifiP2pManager.BUSY) {
                        requestGroupInfoNow()
                    } else {
                        Log.w(TAG, "createGroup reason=$reason")
                    }
                }
            })
        } catch (_: Throwable) {}
    }

    @SuppressLint("MissingPermission")
    fun startLocalOnlyHotspot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            onStatusMessage("Hotspot Local automático requer Android 8.0+. Ative o Roteador Wi-Fi manualmente.")
            return
        }
        if (!PermissionHelper.hasWifiDirectPermission(context)) {
            onStatusMessage("Permissão de dispositivos próximos necessária para iniciar o Hotspot Local.")
            return
        }
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: run {
            onStatusMessage("Serviço Wi-Fi indisponível neste dispositivo.")
            return
        }
        if (hotspotReservation != null) {
            onStatusMessage("Hotspot Local já está ativo!")
            return
        }
        try {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                    if (reservation == null) return
                    hotspotReservation = reservation
                    val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        reservation.softApConfiguration.ssid ?: "KodanimaAP"
                    } else {
                        @Suppress("DEPRECATION")
                        reservation.wifiConfiguration?.SSID?.trim('"') ?: "KodanimaAP"
                    }
                    val pass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        reservation.softApConfiguration.passphrase ?: ""
                    } else {
                        @Suppress("DEPRECATION")
                        reservation.wifiConfiguration?.preSharedKey?.trim('"') ?: ""
                    }
                    val apIp = resolveLocalApIpAddress() ?: "192.168.43.1"
                    onStatusMessage("Hotspot Local ativo: $ssid")
                    onHotspotStarted?.invoke(ssid, pass, apIp)
                }

                override fun onStopped() {
                    hotspotReservation = null
                    onHotspotStopped?.invoke()
                }

                override fun onFailed(reason: Int) {
                    hotspotReservation = null
                    onStatusMessage("Não foi possível abrir o Hotspot Local (cód. $reason). Desative o roteador externo e tente novamente.")
                    onHotspotStopped?.invoke()
                }
            }, mainHandler)
        } catch (e: SecurityException) {
            onStatusMessage("Permissão negada ao iniciar Hotspot Local.")
        } catch (e: Exception) {
            onStatusMessage("Hotspot Local indisponível: ${e.localizedMessage ?: "erro interno"}")
        }
    }

    fun stopLocalOnlyHotspot() {
        try {
            hotspotReservation?.close()
        } catch (_: Exception) {}
        hotspotReservation = null
        onHotspotStopped?.invoke()
    }

    private fun resolveLocalApIpAddress(): String? {
        return try {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val intf = interfaces.nextElement()
                if (intf.isLoopback || !intf.isUp) continue
                val n = intf.name.lowercase()
                if (n.contains("ap") || n.contains("swlan") || n.contains("wlan")) {
                    for (ia in intf.interfaceAddresses) {
                        val addr = ia.address
                        if (addr is java.net.Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(deviceAddress: String) {
        start()
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!PermissionHelper.hasWifiDirectPermission(context)) {
            onStatusMessage("Permissão Wi-Fi Direct necessária para parear.")
            return
        }
        val config = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            wps.setup = WpsInfo.PBC
        }
        try {
            mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onStatusMessage("Pareando via Wi-Fi Direct... Aceite no outro celular se solicitado.")
                }

                override fun onFailure(reason: Int) {
                    onStatusMessage("Falha no pareamento Wi-Fi Direct (cód. $reason).")
                }
            })
        } catch (_: Throwable) {}
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        stopLocalOnlyHotspot()
        if (isRegistered) {
            try { context.unregisterReceiver(receiver) } catch (_: Throwable) {}
            isRegistered = false
        }
        val mgr = manager
        val ch = channel
        if (mgr != null && ch != null) {
            try { mgr.removeGroup(ch, null) } catch (_: Throwable) {}
        }
    }
}
