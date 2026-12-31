package com.kodanima.shared.platform

/**
 * Pure-Kotlin cross-platform contracts for Bluetooth Classic/BLE, Wi-Fi Direct/P2P,
 * and Wi-Fi/LAN real-time collaboration shared across Android, Windows, and Linux.
 */
enum class SharedNetworkTransportMode(val id: String, val labelPt: String, val descPt: String) {
    WIFI_LAN("WIFI_LAN", "Wi-Fi / LAN", "Roteador local ou Internet (TCP 8765 / UDP 8766)"),
    WIFI_DIRECT("WIFI_DIRECT", "Wi-Fi Direct / Hotspot", "Conexão P2P direta ou hotspot local sem roteador"),
    BLUETOOTH("BLUETOOTH", "Bluetooth", "Descoberta e pareamento Bluetooth direto")
}

data class SharedRadioAdapterStatus(
    val mode: SharedNetworkTransportMode,
    val hardwareDetected: Boolean,
    val enabled: Boolean,
    val adapterName: String,
    val localAddress: String = "",
    val supportsP2pOrHotspot: Boolean = false,
    val detailPt: String = ""
)

data class SharedRadioPeer(
    val id: String,
    val name: String,
    val address: String,
    val mode: SharedNetworkTransportMode,
    val statusLabelPt: String,
    val pairedOrConnected: Boolean = false,
    val signalLabel: String = ""
)

data class SharedHotspotInfo(
    val active: Boolean,
    val ssid: String = "",
    val passphrase: String = "",
    val hostIp: String = "",
    val detailPt: String = ""
)

object SharedCoopWireConstants {
    const val SERVICE_NAME = "Kodanima2DCoop"
    const val BT_RFCOMM_UUID = "8ce255c0-200a-11e0-ac64-0800200c9a66"
    const val TCP_PORT = 8765
    const val UDP_BEACON_PORT = 8766

    fun sanitizeWireToken(raw: String, maxLen: Int = 64): String =
        raw.replace('|', ' ')
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(maxLen)
}
