package com.example.vpnapp

import android.content.Context
import android.net.VpnService
import android.util.Log
import java.io.IOException
import java.io.InputStream

object VPNHelper {
    private const val TAG = "VPNHelper"
    
    /**
     * Request VPN permission from user
     */
    fun prepareVPN(context: Context): Boolean {
        val intent = VpnService.prepare(context)
        return intent == null
    }
    
    /**
     * Start VPN connection with OVPN config
     */
    fun startVPN(context: Context, config: String, name: String = "VPN Connection") {
        try {
            // Try using direct import first
            if (VpnStatusWrapper.isLibraryAvailable()) {
                try {
                    @Suppress("UNCHECKED_CAST")
                    val connectionStatusClass = Class.forName("de.blinkt.openvpn.core.VpnStatus\$ConnectionStatus")
                    val connectingStatus = connectionStatusClass.getField("LEVEL_CONNECTING").get(null)
                    
                    val openVpnApiClass = Class.forName("de.blinkt.openvpn.OpenVpnApi")
                    val startVpnMethod = openVpnApiClass.getMethod(
                        "startVpn",
                        Context::class.java,
                        ByteArray::class.java,
                        String::class.java,
                        String::class.java,
                        connectingStatus.javaClass
                    )
                    startVpnMethod.invoke(null, context, config.toByteArray(), name, "vpn", connectingStatus)
                    Log.d(TAG, "VPN started successfully")
                } catch (e: Exception) {
                    // Fallback to wrapper
                    VpnStatusWrapper.startVpn(context, config.toByteArray(), name, "vpn", ConnectionStatus.CONNECTING)
                    Log.d(TAG, "VPN started using wrapper")
                }
            } else {
                VpnStatusWrapper.startVpn(context, config.toByteArray(), name, "vpn", ConnectionStatus.CONNECTING)
                Log.d(TAG, "VPN started using wrapper (library not available)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting VPN: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Stop VPN connection
     */
    fun stopVPN(context: Context) {
        try {
            if (VpnStatusWrapper.isLibraryAvailable()) {
                try {
                    val openVpnServiceClass = Class.forName("de.blinkt.openvpn.core.OpenVPNService")
                    val stopMethod = openVpnServiceClass.getMethod("stop", Context::class.java)
                    stopMethod.invoke(null, context)
                    Log.d(TAG, "VPN stopped successfully")
                } catch (e: Exception) {
                    VpnStatusWrapper.stopVpn(context)
                    Log.d(TAG, "VPN stopped using wrapper")
                }
            } else {
                VpnStatusWrapper.stopVpn(context)
                Log.d(TAG, "VPN stopped using wrapper (library not available)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping VPN: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Check if VPN is connected
     */
    fun isVPNConnected(): Boolean {
        return VpnStatusWrapper.isVPNActive()
    }
    
    /**
     * Get current VPN status
     */
    fun getVPNStatus(): ConnectionStatus {
        return VpnStatusWrapper.getLastConnectedVPNStatus()
    }
    
    /**
     * Read OVPN config from assets
     */
    fun readConfigFromAssets(context: Context, fileName: String): String? {
        return try {
            val inputStream: InputStream = context.assets.open(fileName)
            val size = inputStream.available()
            val buffer = ByteArray(size)
            inputStream.read(buffer)
            inputStream.close()
            String(buffer)
        } catch (e: IOException) {
            Log.e(TAG, "Error reading config file: ${e.message}")
            null
        }
    }
    
    /**
     * Create a sample OVPN config (for testing purposes)
     * Note: This is a template. For real connections, you need actual certificate files
     */
    fun createSampleConfig(
        server: String = "vpn.example.com",
        port: Int = 1194,
        protocol: String = "udp",
        username: String = "",
        password: String = ""
    ): String {
        return """
            client
            dev tun
            proto $protocol
            remote $server $port
            resolv-retry infinite
            nobind
            persist-key
            persist-tun
            verb 3
            auth-user-pass
            comp-lzo
            redirect-gateway def1
            dhcp-option DNS 8.8.8.8
            dhcp-option DNS 8.8.4.4
            <ca>
            -----BEGIN CERTIFICATE-----
            [Your CA Certificate Here]
            -----END CERTIFICATE-----
            </ca>
            <cert>
            -----BEGIN CERTIFICATE-----
            [Your Client Certificate Here]
            -----END CERTIFICATE-----
            </cert>
            <key>
            -----BEGIN PRIVATE KEY-----
            [Your Private Key Here]
            -----END PRIVATE KEY-----
            </key>
        """.trimIndent()
    }
    
    /**
     * Load OVPN config from a file path
     */
    fun loadConfigFromFile(filePath: String): String? {
        return try {
            java.io.File(filePath).readText()
        } catch (e: Exception) {
            Log.e(TAG, "Error reading config file: ${e.message}")
            null
        }
    }
}

