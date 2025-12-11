package com.example.vpnapp

import android.content.Context
import android.util.Log
import kotlinx.coroutines.*
import okhttp3.*
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Network Traffic Router - Routes all network traffic through proxy
 * This works alongside VPN to provide dual-layer routing
 */
object NetworkTrafficRouter {
    private const val TAG = "NetworkTrafficRouter"
    private var okHttpClient: OkHttpClient? = null
    private var proxyConfig: ProxyManager.ProxyConfig? = null
    
    /**
     * Initialize OkHttp client with proxy configuration
     */
    fun initializeWithProxy(config: ProxyManager.ProxyConfig) {
        proxyConfig = config
        
        val proxy = ProxyManager.createOkHttpProxy(config)
        val authenticator = ProxyManager.createProxyAuthenticator(config)
        
        val clientBuilder = OkHttpClient.Builder()
            .proxy(proxy)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
        
        authenticator?.let {
            clientBuilder.proxyAuthenticator(it)
        }
        
        okHttpClient = clientBuilder.build()
        
        // Set system-wide proxy selector
        setSystemProxySelector(config)
        
        Log.d(TAG, "NetworkTrafficRouter initialized with proxy: ${config.host}:${config.port}")
    }
    
    /**
     * Set system-wide proxy selector
     */
    private fun setSystemProxySelector(config: ProxyManager.ProxyConfig) {
        val proxySelector = object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> {
                val proxy = ProxyManager.createOkHttpProxy(config)
                return listOf(proxy)
            }
            
            override fun connectFailed(uri: URI?, sa: java.net.SocketAddress?, ioe: IOException?) {
                Log.w(TAG, "Proxy connection failed: ${ioe?.message}")
            }
        }
        
        ProxySelector.setDefault(proxySelector)
    }
    
    /**
     * Get configured OkHttp client
     */
    fun getOkHttpClient(): OkHttpClient {
        return okHttpClient ?: OkHttpClient()
    }
    
    /**
     * Make HTTP request through proxy
     */
    suspend fun makeRequest(url: String): Response? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .build()
            
            val client = getOkHttpClient()
            val response = client.newCall(request).execute()
            
            if (response.isSuccessful) {
                Log.d(TAG, "Request successful: $url")
            } else {
                Log.w(TAG, "Request failed: ${response.code} - $url")
            }
            
            response
        } catch (e: Exception) {
            Log.e(TAG, "Error making request: ${e.message}", e)
            null
        }
    }
    
    /**
     * Test proxy connection
     */
    suspend fun testProxyConnection(): Boolean = withContext(Dispatchers.IO) {
        try {
            val response = makeRequest("https://www.google.com")
            val isSuccess = response?.isSuccessful == true
            Log.d(TAG, "Proxy test result: $isSuccess")
            isSuccess
        } catch (e: Exception) {
            Log.e(TAG, "Proxy test failed: ${e.message}")
            false
        }
    }
    
    /**
     * Clear proxy configuration
     */
    fun clear() {
        okHttpClient = null
        proxyConfig = null
        ProxySelector.setDefault(null)
        Log.d(TAG, "NetworkTrafficRouter cleared")
    }
    
    /**
     * Check if router is configured
     */
    fun isConfigured(): Boolean {
        return okHttpClient != null && proxyConfig != null
    }
}

