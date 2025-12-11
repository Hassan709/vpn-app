package com.example.vpnapp

import android.content.Context
import android.content.SharedPreferences

/**
 * Manages proxy preferences to persist proxy state
 * This allows proxy to restart on app launch if it was previously enabled
 */
object ProxyPreferences {
    private const val PREFS_NAME = "proxy_preferences"
    private const val KEY_PROXY_ENABLED = "proxy_enabled"
    private const val KEY_PROXY_HOST = "proxy_host"
    private const val KEY_PROXY_PORT = "proxy_port"
    private const val KEY_PROXY_TYPE = "proxy_type"
    private const val KEY_PROXY_USERNAME = "proxy_username"
    private const val KEY_PROXY_PASSWORD = "proxy_password"
    
    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    
    fun saveProxyConfig(context: Context, config: ProxyManager.ProxyConfig, enabled: Boolean) {
        val prefs = getPrefs(context).edit()
        prefs.putBoolean(KEY_PROXY_ENABLED, enabled)
        prefs.putString(KEY_PROXY_HOST, config.host)
        prefs.putInt(KEY_PROXY_PORT, config.port)
        prefs.putString(KEY_PROXY_TYPE, config.type.name)
        prefs.putString(KEY_PROXY_USERNAME, config.username)
        prefs.putString(KEY_PROXY_PASSWORD, config.password)
        prefs.apply()
    }
    
    fun getProxyConfig(context: Context): ProxyManager.ProxyConfig? {
        val prefs = getPrefs(context)
        val host = prefs.getString(KEY_PROXY_HOST, null) ?: return null
        val port = prefs.getInt(KEY_PROXY_PORT, 8080)
        val typeStr = prefs.getString(KEY_PROXY_TYPE, "HTTP") ?: "HTTP"
        val username = prefs.getString(KEY_PROXY_USERNAME, "") ?: ""
        val password = prefs.getString(KEY_PROXY_PASSWORD, "") ?: ""
        
        val type = try {
            ProxyManager.ProxyType.valueOf(typeStr)
        } catch (e: Exception) {
            ProxyManager.ProxyType.HTTP
        }
        
        return ProxyManager.ProxyConfig(
            host = host,
            port = port,
            type = type,
            username = username,
            password = password,
            enabled = true
        )
    }
    
    fun isProxyEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_PROXY_ENABLED, false)
    }
    
    fun setProxyEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit()
            .putBoolean(KEY_PROXY_ENABLED, enabled)
            .apply()
    }
    
    fun clear(context: Context) {
        getPrefs(context).edit().clear().apply()
    }
}

