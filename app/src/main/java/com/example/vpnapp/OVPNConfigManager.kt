package com.example.vpnapp

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

object OVPNConfigManager {
    private const val TAG = "OVPNConfigManager"
    
    /**
     * Parse OVPN config from string
     */
    fun parseConfig(configString: String): OVPNConfig? {
        return try {
            val lines = configString.lines()
            var server = ""
            var port = 1194
            var protocol = "udp"
            var caCert = ""
            var clientCert = ""
            var clientKey = ""
            var username = ""
            var password = ""
            var isInCa = false
            var isInCert = false
            var isInKey = false
            
            for (line in lines) {
                val trimmed = line.trim()
                
                when {
                    trimmed.startsWith("remote ") -> {
                        val parts = trimmed.split("\\s+".toRegex())
                        if (parts.size >= 2) {
                            server = parts[1]
                            if (parts.size >= 3) {
                                port = parts[2].toIntOrNull() ?: 1194
                            }
                        }
                    }
                    trimmed.startsWith("proto ") -> {
                        protocol = trimmed.substringAfter("proto ").trim()
                    }
                    trimmed == "<ca>" -> isInCa = true
                    trimmed == "</ca>" -> isInCa = false
                    trimmed == "<cert>" -> isInCert = true
                    trimmed == "</cert>" -> isInCert = false
                    trimmed == "<key>" -> isInKey = true
                    trimmed == "</key>" -> isInKey = false
                    trimmed.startsWith("auth-user-pass") -> {
                        // Handle inline username/password if present
                    }
                    isInCa -> caCert += line + "\n"
                    isInCert -> clientCert += line + "\n"
                    isInKey -> clientKey += line + "\n"
                }
            }
            
            if (server.isNotEmpty()) {
                OVPNConfig(
                    server = server,
                    port = port,
                    protocol = protocol,
                    caCert = caCert.trim(),
                    clientCert = clientCert.trim(),
                    clientKey = clientKey.trim(),
                    username = username,
                    password = password
                )
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing config: ${e.message}")
            null
        }
    }
    
    /**
     * Read OVPN config from InputStream
     */
    fun readConfigFromStream(inputStream: InputStream): String? {
        return try {
            val reader = BufferedReader(InputStreamReader(inputStream))
            val config = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                config.append(line).append("\n")
            }
            reader.close()
            config.toString()
        } catch (e: Exception) {
            Log.e(TAG, "Error reading config stream: ${e.message}")
            null
        }
    }
    
    /**
     * Validate OVPN config
     */
    fun validateConfig(config: OVPNConfig): Boolean {
        return config.server.isNotEmpty() && 
               config.port > 0 && 
               config.port < 65536 &&
               (config.protocol == "udp" || config.protocol == "tcp")
    }
}

data class OVPNConfig(
    val server: String,
    val port: Int,
    val protocol: String,
    val caCert: String = "",
    val clientCert: String = "",
    val clientKey: String = "",
    val username: String = "",
    val password: String = ""
) {
    fun toConfigString(): String {
        val sb = StringBuilder()
        sb.append("client\n")
        sb.append("dev tun\n")
        sb.append("proto $protocol\n")
        sb.append("remote $server $port\n")
        sb.append("resolv-retry infinite\n")
        sb.append("nobind\n")
        sb.append("persist-key\n")
        sb.append("persist-tun\n")
        sb.append("verb 3\n")
        
        if (caCert.isNotEmpty()) {
            sb.append("<ca>\n")
            sb.append(caCert)
            sb.append("\n</ca>\n")
        }
        
        if (clientCert.isNotEmpty()) {
            sb.append("<cert>\n")
            sb.append(clientCert)
            sb.append("\n</cert>\n")
        }
        
        if (clientKey.isNotEmpty()) {
            sb.append("<key>\n")
            sb.append(clientKey)
            sb.append("\n</key>\n")
        }
        
        if (username.isNotEmpty() || password.isNotEmpty()) {
            sb.append("auth-user-pass\n")
        }
        
        sb.append("redirect-gateway def1\n")
        sb.append("dhcp-option DNS 8.8.8.8\n")
        sb.append("dhcp-option DNS 8.8.4.4\n")
        
        return sb.toString()
    }
}

