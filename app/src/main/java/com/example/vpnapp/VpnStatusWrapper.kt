package com.example.vpnapp

import android.content.Context
import android.util.Log

/**
 * Wrapper for VpnStatus to handle import issues
 * This provides a fallback if the OpenVPN library is not available
 */

// Try to import OpenVPN classes, use reflection if direct import fails
object VpnStatusWrapper {
    private const val TAG = "VpnStatusWrapper"
    private var vpnStatusClass: Class<*>? = null
    private var openVpnApiClass: Class<*>? = null
    private var openVpnServiceClass: Class<*>? = null
    private var isLibraryAvailable = false
    
    init {
        try {
            // Try to load the classes using reflection
            vpnStatusClass = Class.forName("de.blinkt.openvpn.core.VpnStatus")
            openVpnApiClass = Class.forName("de.blinkt.openvpn.OpenVpnApi")
            openVpnServiceClass = Class.forName("de.blinkt.openvpn.core.OpenVPNService")
            isLibraryAvailable = true
            Log.d(TAG, "OpenVPN library loaded successfully")
        } catch (e: ClassNotFoundException) {
            Log.w(TAG, "OpenVPN library not found, using fallback implementation")
            isLibraryAvailable = false
        }
    }
    
    fun isVPNActive(): Boolean {
        if (!isLibraryAvailable) return false
        
        return try {
            val method = vpnStatusClass?.getMethod("isVPNActive")
            method?.invoke(null) as? Boolean ?: false
        } catch (e: Exception) {
            Log.e(TAG, "Error checking VPN status: ${e.message}")
            false
        }
    }
    
    fun getLastConnectedVPNStatus(): ConnectionStatus {
        if (!isLibraryAvailable) return ConnectionStatus.DISCONNECTED
        
        return try {
            val method = vpnStatusClass?.getMethod("getLastConnectedVPNStatus")
            val status = method?.invoke(null)
            convertConnectionStatus(status)
        } catch (e: Exception) {
            Log.e(TAG, "Error getting VPN status: ${e.message}")
            ConnectionStatus.DISCONNECTED
        }
    }
    
    fun startVpn(context: Context, config: ByteArray, name: String, profileName: String, status: ConnectionStatus) {
        if (!isLibraryAvailable) {
            Log.e(TAG, "Cannot start VPN: OpenVPN library not available")
            return
        }
        
        try {
            // Get the enum class first
            val enumClass = Class.forName("de.blinkt.openvpn.core.VpnStatus\$ConnectionStatus")
            
            // Get the enum instance
            val enumInstance = getConnectionStatusEnum(status)
            if (enumInstance == null) {
                Log.e(TAG, "Failed to get connection status enum")
                return
            }
            
            // Get the method with the correct parameter types
            val method = openVpnApiClass?.getMethod(
                "startVpn",
                Context::class.java,
                ByteArray::class.java,
                String::class.java,
                String::class.java,
                enumClass
            )
            
            // Invoke with the enum instance
            method?.invoke(null, context, config, name, profileName, enumInstance)
        } catch (e: Exception) {
            Log.e(TAG, "Error starting VPN: ${e.message}", e)
        }
    }
    
    fun stopVpn(context: Context) {
        if (!isLibraryAvailable) {
            Log.e(TAG, "Cannot stop VPN: OpenVPN library not available")
            return
        }
        
        try {
            val method = openVpnServiceClass?.getMethod("stop", Context::class.java)
            method?.invoke(null, context)
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping VPN: ${e.message}")
        }
    }
    
    private fun convertConnectionStatus(status: Any?): ConnectionStatus {
        if (status == null) return ConnectionStatus.DISCONNECTED
        
        return try {
            val statusString = status.toString()
            when {
                statusString.contains("CONNECTED", ignoreCase = true) -> ConnectionStatus.CONNECTED
                statusString.contains("CONNECTING", ignoreCase = true) -> ConnectionStatus.CONNECTING
                statusString.contains("DISCONNECTED", ignoreCase = true) -> ConnectionStatus.DISCONNECTED
                statusString.contains("AUTH_FAILED", ignoreCase = true) -> ConnectionStatus.AUTH_FAILED
                else -> ConnectionStatus.DISCONNECTED
            }
        } catch (e: Exception) {
            ConnectionStatus.DISCONNECTED
        }
    }
    
    private fun getConnectionStatusEnum(status: ConnectionStatus): Any? {
        if (!isLibraryAvailable) return null
        
        return try {
            val enumClass = Class.forName("de.blinkt.openvpn.core.VpnStatus\$ConnectionStatus")
            val valueOf = enumClass.getMethod("valueOf", String::class.java)
            when (status) {
                ConnectionStatus.CONNECTED -> valueOf.invoke(null, "LEVEL_CONNECTED")
                ConnectionStatus.CONNECTING -> valueOf.invoke(null, "LEVEL_CONNECTING")
                ConnectionStatus.DISCONNECTED -> valueOf.invoke(null, "LEVEL_DISCONNECTED")
                ConnectionStatus.AUTH_FAILED -> valueOf.invoke(null, "LEVEL_AUTH_FAILED")
            }
        } catch (e: Exception) {
            null
        }
    }
    
    fun isLibraryAvailable(): Boolean = isLibraryAvailable
}

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    AUTH_FAILED
}

