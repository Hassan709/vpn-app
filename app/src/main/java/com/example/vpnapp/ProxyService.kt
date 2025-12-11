package com.example.vpnapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

class ProxyService : Service() {
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var proxyJob: Job? = null
    
    companion object {
        private const val TAG = "ProxyService"
        private const val CHANNEL_ID = "ProxyServiceChannel"
        private const val NOTIFICATION_ID = 1002
        
        fun startService(context: Context, proxyConfig: ProxyManager.ProxyConfig) {
            val intent = Intent(context, ProxyService::class.java).apply {
                putExtra("proxy_host", proxyConfig.host)
                putExtra("proxy_port", proxyConfig.port)
                putExtra("proxy_type", proxyConfig.type.name)
                putExtra("proxy_username", proxyConfig.username)
                putExtra("proxy_password", proxyConfig.password)
                putExtra("proxy_enabled", proxyConfig.enabled)
            }
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
        
        fun stopService(context: Context) {
            val intent = Intent(context, ProxyService::class.java)
            context.stopService(intent)
        }
    }
    
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        Log.d(TAG, "ProxyService created")
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val proxyHost = intent?.getStringExtra("proxy_host") ?: return START_NOT_STICKY
        val proxyPort = intent?.getIntExtra("proxy_port", 8080) ?: 8080
        val proxyTypeStr = intent?.getStringExtra("proxy_type") ?: "HTTP"
        val proxyUsername = intent?.getStringExtra("proxy_username") ?: ""
        val proxyPassword = intent?.getStringExtra("proxy_password") ?: ""
        val proxyEnabled = intent?.getBooleanExtra("proxy_enabled", true) ?: true
        
        val proxyType = ProxyManager.ProxyType.valueOf(proxyTypeStr)
        val proxyConfig = ProxyManager.ProxyConfig(
            host = proxyHost,
            port = proxyPort,
            type = proxyType,
            username = proxyUsername,
            password = proxyPassword,
            enabled = proxyEnabled
        )
        
        startForeground(NOTIFICATION_ID, createNotification(proxyConfig))
        
        if (proxyEnabled) {
            startProxy(proxyConfig)
            // Initialize network traffic router
            NetworkTrafficRouter.initializeWithProxy(proxyConfig)
        }
        
        return START_STICKY
    }
    
    private fun startProxy(config: ProxyManager.ProxyConfig) {
        proxyJob?.cancel()
        proxyJob = serviceScope.launch {
            try {
                Log.d(TAG, "Starting proxy in background (independent of VPN): ${config.host}:${config.port}")
                
                // Convert to SDK config
                val sdkConfig = ProxySDKConfig(
                    host = config.host,
                    port = config.port,
                    type = when (config.type) {
                        ProxyManager.ProxyType.HTTP -> ProxyType.HTTP
                        ProxyManager.ProxyType.HTTPS -> ProxyType.HTTPS
                        ProxyManager.ProxyType.SOCKS4 -> ProxyType.SOCKS4
                        ProxyManager.ProxyType.SOCKS5 -> ProxyType.SOCKS5
                    },
                    username = config.username,
                    password = config.password
                )
                
                // Initialize and start using SDK interface
                ProxySDKManager.initialize(this@ProxyService, sdkConfig)
                ProxySDKManager.startProxy(this@ProxyService, sdkConfig)
                
                // Also start legacy proxy manager for compatibility
                ProxyManager.startProxy(this@ProxyService, config)
                NetworkTrafficRouter.initializeWithProxy(config)
                
                // Keep service running independently - not tied to VPN
                while (ProxySDKManager.isProxyActive() || ProxyManager.isProxyActive()) {
                    delay(10000)
                    updateNotification(config)
                    
                    // Restart if connection dropped
                    if (!ProxySDKManager.isProxyActive() && !ProxyManager.isProxyActive()) {
                        Log.w(TAG, "Proxy connection dropped, attempting to reconnect...")
                        ProxySDKManager.startProxy(this@ProxyService, sdkConfig)
                        ProxyManager.startProxy(this@ProxyService, config)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in proxy service: ${e.message}", e)
            }
        }
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Proxy Service Channel",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Channel for Proxy Service"
            }
            
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    private fun createNotification(config: ProxyManager.ProxyConfig): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Proxy Active")
            .setContentText("Routing traffic through ${config.host}:${config.port}")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
    
    private fun updateNotification(config: ProxyManager.ProxyConfig) {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(
            NOTIFICATION_ID,
            createNotification(config)
        )
    }
    
    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
    
    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "ProxyService destroyed")
        proxyJob?.cancel()
        ProxySDKManager.stopProxy(this)
        ProxyManager.stopProxy()
        NetworkTrafficRouter.clear()
        serviceScope.cancel()
    }
}

