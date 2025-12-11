package com.example.vpnapp

import android.content.Context
import android.util.Log
import kotlinx.coroutines.*
import java.net.*
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.Request
import okhttp3.Response

object ProxyManager {
    private const val TAG = "ProxyManager"
    private var proxyJob: Job? = null
    private var proxyScope: CoroutineScope? = null
    private val isProxyActive = AtomicBoolean(false)
    private var currentProxyConfig: ProxyConfig? = null
    
    /**
     * Proxy configuration data class
     */
    data class ProxyConfig(
        val host: String,
        val port: Int,
        val type: ProxyType,
        val username: String = "",
        val password: String = "",
        val enabled: Boolean = true
    )
    
    enum class ProxyType {
        HTTP,
        HTTPS,
        SOCKS4,
        SOCKS5
    }
    
    /**
     * Start proxy connection
     * @return Boolean indicating if proxy was started successfully
     */
    fun startProxy(context: Context, config: ProxyConfig): Boolean {
        return try {
            if (isProxyActive.get()) {
                Log.w(TAG, "Proxy already active, stopping previous connection")
                stopProxy()
            }
            
            currentProxyConfig = config
            proxyScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            
            proxyJob = proxyScope?.launch {
                try {
                    isProxyActive.set(true)
                    Log.d(TAG, "Starting proxy: ${config.host}:${config.port} (${config.type})")
                    
                    when (config.type) {
                        ProxyType.HTTP, ProxyType.HTTPS -> {
                            startHttpProxy(context, config)
                        }
                        ProxyType.SOCKS4, ProxyType.SOCKS5 -> {
                            startSocksProxy(context, config)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error starting proxy: ${e.message}", e)
                    isProxyActive.set(false)
                }
            }
            
            true // Return true if proxy job was created successfully
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start proxy: ${e.message}", e)
            false
        }
    }
    
    /**
     * Start HTTP/HTTPS proxy
     */
    private suspend fun startHttpProxy(context: Context, config: ProxyConfig) {
        withContext(Dispatchers.IO) {
            try {
                // Set system proxy properties
                val proxyHost = config.host
                val proxyPort = config.port.toString()
                
                System.setProperty("http.proxyHost", proxyHost)
                System.setProperty("http.proxyPort", proxyPort)
                System.setProperty("https.proxyHost", proxyHost)
                System.setProperty("https.proxyPort", proxyPort)
                
                if (config.username.isNotEmpty() && config.password.isNotEmpty()) {
                    val auth = "${config.username}:${config.password}"
                    val encoded = android.util.Base64.encodeToString(
                        auth.toByteArray(),
                        android.util.Base64.NO_WRAP
                    )
                    System.setProperty("http.proxyUser", config.username)
                    System.setProperty("http.proxyPassword", config.password)
                }
                
                Log.d(TAG, "HTTP Proxy configured: $proxyHost:$proxyPort")
                
                // Keep proxy active
                while (isProxyActive.get()) {
                    delay(5000)
                    // Verify proxy is still working
                    verifyProxyConnection(config)
                }
            } catch (e: Exception) {
                Log.e(TAG, "HTTP Proxy error: ${e.message}", e)
                throw e
            }
        }
    }
    
    /**
     * Start SOCKS proxy
     */
    private suspend fun startSocksProxy(context: Context, config: ProxyConfig) {
        withContext(Dispatchers.IO) {
            try {
                // Set SOCKS proxy properties
                System.setProperty("socksProxyHost", config.host)
                System.setProperty("socksProxyPort", config.port.toString())
                
                if (config.type == ProxyType.SOCKS5 && config.username.isNotEmpty()) {
                    System.setProperty("java.net.socks.username", config.username)
                    System.setProperty("java.net.socks.password", config.password)
                }
                
                Log.d(TAG, "SOCKS Proxy configured: ${config.host}:${config.port}")
                
                // Keep proxy active
                while (isProxyActive.get()) {
                    delay(5000)
                    verifyProxyConnection(config)
                }
            } catch (e: Exception) {
                Log.e(TAG, "SOCKS Proxy error: ${e.message}", e)
                throw e
            }
        }
    }
    
    /**
     * Verify proxy connection is working
     */
    private suspend fun verifyProxyConnection(config: ProxyConfig) {
        withContext(Dispatchers.IO) {
            try {
                val proxy = when (config.type) {
                    ProxyType.HTTP, ProxyType.HTTPS -> {
                        Proxy(Proxy.Type.HTTP, InetSocketAddress(config.host, config.port))
                    }
                    ProxyType.SOCKS4, ProxyType.SOCKS5 -> {
                        Proxy(Proxy.Type.SOCKS, InetSocketAddress(config.host, config.port))
                    }
                }
                
                val url = URL("https://www.google.com")
                val connection = url.openConnection(proxy) as HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.requestMethod = "HEAD"
                
                val responseCode = connection.responseCode
                if (responseCode in 200..399) {
                    Log.d(TAG, "Proxy connection verified: $responseCode")
                } else {
                    Log.w(TAG, "Proxy verification returned: $responseCode")
                }
                connection.disconnect()
            } catch (e: Exception) {
                Log.w(TAG, "Proxy verification failed: ${e.message}")
            }
        }
    }
    
    /**
     * Stop proxy connection
     */
    fun stopProxy() {
        Log.d(TAG, "Stopping proxy")
        isProxyActive.set(false)
        proxyJob?.cancel()
        proxyScope?.cancel()
        
        // Clear system proxy properties
        System.clearProperty("http.proxyHost")
        System.clearProperty("http.proxyPort")
        System.clearProperty("https.proxyHost")
        System.clearProperty("https.proxyPort")
        System.clearProperty("socksProxyHost")
        System.clearProperty("socksProxyPort")
        System.clearProperty("java.net.socks.username")
        System.clearProperty("java.net.socks.password")
        
        currentProxyConfig = null
    }
    
    /**
     * Check if proxy is active
     */
    fun isProxyActive(): Boolean {
        return isProxyActive.get()
    }
    
    /**
     * Get current proxy config
     */
    fun getCurrentProxyConfig(): ProxyConfig? {
        return currentProxyConfig
    }
    
    /**
     * Create Proxy object for OkHttp
     */
    fun createOkHttpProxy(config: ProxyConfig): Proxy {
        val proxyType = when (config.type) {
            ProxyType.HTTP, ProxyType.HTTPS -> Proxy.Type.HTTP
            ProxyType.SOCKS4, ProxyType.SOCKS5 -> Proxy.Type.SOCKS
        }
        return Proxy(proxyType, InetSocketAddress(config.host, config.port))
    }
    
    /**
     * Create Authenticator for proxy authentication
     */
    fun createProxyAuthenticator(config: ProxyConfig): Authenticator? {
        if (config.username.isEmpty() || config.password.isEmpty()) {
            return null
        }
        
        return Authenticator { _, response ->
            val credential = Credentials.basic(config.username, config.password)
            response.request.newBuilder()
                .header("Proxy-Authorization", credential)
                .build()
        }
    }
}

