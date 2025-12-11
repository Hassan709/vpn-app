package com.example.vpnapp

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.vpnapp.databinding.ActivityMainBinding
// Use wrapper instead of direct import to handle library availability
// import de.blinkt.openvpn.core.VpnStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import android.util.Log

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var isVPNConnected = false
    private var vpnStatusListener: Any? = null
    private var isRestoringProxyState = false
    private var uiUpdateJob: Job? = null
    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            connectVPN()
        } else {
            Toast.makeText(this, "VPN permission denied", Toast.LENGTH_SHORT).show()
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        
        setupUI()
        setupVPNStatusListener()
        checkVPNStatus()
        restoreProxyState()
    }
    
    private fun restoreProxyState() {
        // Restore proxy state on app launch - independent of VPN
        if (ProxyPreferences.isProxyEnabled(this)) {
            val savedConfig = ProxyPreferences.getProxyConfig(this)
            if (savedConfig != null) {
                // Temporarily disable listener to avoid triggering during restoration
                isRestoringProxyState = true
                
                // Enable fields first so we can set values
                enableProxyFields(true)
                
                // Set values
                binding.etProxyHost.setText(savedConfig.host)
                binding.etProxyPort.setText(savedConfig.port.toString())
                binding.etProxyUsername.setText(savedConfig.username)
                binding.etProxyPassword.setText(savedConfig.password)
                
                // Set proxy type radio button
                when (savedConfig.type) {
                    ProxyManager.ProxyType.HTTP -> binding.rbProxyHttp.isChecked = true
                    ProxyManager.ProxyType.HTTPS -> binding.rbProxyHttps.isChecked = true
                    ProxyManager.ProxyType.SOCKS5 -> binding.rbProxySocks5.isChecked = true
                    else -> binding.rbProxyHttp.isChecked = true
                }
                
                // Set switch state (this won't trigger listener due to isRestoringProxyState flag)
                binding.switchProxyEnabled.isChecked = true
                
                // Re-enable listener
                isRestoringProxyState = false
                
                // Auto-start proxy if it was enabled (only if not already active)
                if (!ProxySDKManager.isProxyActive() && !ProxyManager.isProxyActive()) {
                    startProxy()
                }
            }
        }
    }
    
    private fun setupUI() {
        binding.btnConnect.setOnClickListener {
            if (isVPNConnected) {
                disconnectVPN()
            } else {
                requestVPNPermission()
            }
        }
        
        binding.btnSelectServer.setOnClickListener {
            showServerSelectionDialog()
        }
        
        // Proxy switch listener - independent control
        binding.switchProxyEnabled.setOnCheckedChangeListener { _, isChecked ->
            // Skip if we're restoring state to avoid duplicate calls
            if (isRestoringProxyState) {
                return@setOnCheckedChangeListener
            }
            
            enableProxyFields(isChecked)
            ProxyPreferences.setProxyEnabled(this, isChecked)
            
            if (isChecked) {
                // Start proxy independently when enabled
                startProxy()
            } else {
                // Stop proxy independently when disabled
                stopProxy()
            }
        }
        
        // Enable/disable proxy fields initially
        enableProxyFields(binding.switchProxyEnabled.isChecked)
        
        // Update UI periodically
        uiUpdateJob = lifecycleScope.launch {
            try {
                while (true) {
                    updateUI()
                    updateProxyStatus()
                    delay(1000)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Normal cancellation, ignore
            } catch (e: Exception) {
                // Handle any other errors gracefully
            }
        }
    }
    
    private fun enableProxyFields(enabled: Boolean) {
        binding.etProxyHost.isEnabled = enabled
        binding.etProxyPort.isEnabled = enabled
        binding.rgProxyType.isEnabled = enabled
        binding.etProxyUsername.isEnabled = enabled
        binding.etProxyPassword.isEnabled = enabled
    }
    
    private fun setupVPNStatusListener() {
        try {
            // Try to use OpenVPN library if available
            val vpnStatusClass = Class.forName("de.blinkt.openvpn.core.VpnStatus")
            val stateListenerClass = Class.forName("de.blinkt.openvpn.core.VpnStatus\$StateListener")
            
            // Create listener using reflection
            vpnStatusListener = java.lang.reflect.Proxy.newProxyInstance(
                stateListenerClass.classLoader,
                arrayOf(stateListenerClass)
            ) { _, method, args ->
                if (method.name == "updateState" && args != null && args.size >= 4) {
                    val level = args[3]
                    runOnUiThread {
                        updateVPNStatusFromReflection(level)
                    }
                }
                null
            }
            
            // Add listener
            val addStateListenerMethod = vpnStatusClass.getMethod("addStateListener", stateListenerClass)
            addStateListenerMethod.invoke(null, vpnStatusListener)
        } catch (e: Exception) {
            // Library not available, listener setup will be skipped
            Log.d("MainActivity", "OpenVPN library not available, status updates will be limited")
        }
    }
    
    private fun updateVPNStatusFromReflection(level: Any?) {
        val statusString = level?.toString() ?: "DISCONNECTED"
        val status = when {
            statusString.contains("LEVEL_CONNECTED", ignoreCase = true) -> ConnectionStatus.CONNECTED
            statusString.contains("LEVEL_CONNECTING", ignoreCase = true) -> ConnectionStatus.CONNECTING
            statusString.contains("LEVEL_DISCONNECTED", ignoreCase = true) -> ConnectionStatus.DISCONNECTED
            statusString.contains("LEVEL_AUTH_FAILED", ignoreCase = true) -> ConnectionStatus.AUTH_FAILED
            else -> ConnectionStatus.DISCONNECTED
        }
        updateVPNStatus(status)
    }
    
    private fun checkVPNStatus() {
        isVPNConnected = VPNHelper.isVPNConnected()
        updateUI()
    }
    
    private fun updateVPNStatus(status: ConnectionStatus) {
        when (status) {
            ConnectionStatus.CONNECTED -> {
                isVPNConnected = true
                binding.statusText.text = "Connected"
                binding.statusIndicator.setBackgroundColor(getColor(android.R.color.holo_green_dark))
                binding.btnConnect.text = "Disconnect"
                
                // Proxy runs independently - don't start/stop based on VPN
                // Proxy should already be running if enabled
                
                Toast.makeText(this, "VPN Connected", Toast.LENGTH_SHORT).show()
            }
            ConnectionStatus.CONNECTING -> {
                binding.statusText.text = "Connecting..."
                binding.statusIndicator.setBackgroundColor(getColor(android.R.color.holo_orange_dark))
                binding.btnConnect.text = "Connecting..."
                binding.btnConnect.isEnabled = false
            }
            ConnectionStatus.DISCONNECTED -> {
                isVPNConnected = false
                binding.statusText.text = "Disconnected"
                binding.statusIndicator.setBackgroundColor(getColor(android.R.color.holo_red_dark))
                binding.btnConnect.text = "Connect"
                binding.btnConnect.isEnabled = true
                
                // Proxy continues running independently - don't stop it
                
                Toast.makeText(this, "VPN Disconnected", Toast.LENGTH_SHORT).show()
            }
            ConnectionStatus.AUTH_FAILED -> {
                binding.statusText.text = "Authentication Failed"
                binding.statusIndicator.setBackgroundColor(getColor(android.R.color.holo_red_dark))
                binding.btnConnect.text = "Connect"
                binding.btnConnect.isEnabled = true
                Toast.makeText(this, "VPN Authentication Failed", Toast.LENGTH_LONG).show()
            }
            else -> {
                binding.statusText.text = status.toString()
            }
        }
    }
    
    private fun updateUI() {
        try {
            val status = VPNHelper.getVPNStatus()
            updateVPNStatus(status)
            
            // Update connection info if connected
            if (isVPNConnected) {
                val serverInfo = binding.etServerAddress.text.toString()
                val proxyInfo = if (ProxySDKManager.isProxyActive() || ProxyManager.isProxyActive()) {
                    val proxyConfig = ProxyManager.getCurrentProxyConfig()
                    if (proxyConfig != null) {
                        " | Proxy: ${proxyConfig.host}:${proxyConfig.port}"
                    } else {
                        " | Proxy: Active"
                    }
                } else {
                    ""
                }
                if (serverInfo.isNotEmpty()) {
                    binding.tvServerInfo.text = "VPN: $serverInfo$proxyInfo"
                } else {
                    binding.tvServerInfo.text = "VPN: Connected"
                }
            } else {
                binding.tvServerInfo.text = "No active connection"
            }
        } catch (e: Exception) {
            // Handle errors gracefully
        }
    }
    
    private fun requestVPNPermission() {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            connectVPN()
        }
    }
    
    private fun connectVPN() {
        val serverAddress = binding.etServerAddress.text.toString().trim()
        val serverPort = binding.etServerPort.text.toString().trim()
        val protocol = if (binding.rbUdp.isChecked) "udp" else "tcp"
        
        if (serverAddress.isEmpty()) {
            Toast.makeText(this, "Please enter server address", Toast.LENGTH_SHORT).show()
            return
        }
        
        val port = if (serverPort.isEmpty()) 1194 else serverPort.toIntOrNull() ?: 1194
        
        // Create OVPN config
        val config = VPNHelper.createSampleConfig(
            server = serverAddress,
            port = port,
            protocol = protocol
        )
        
        // Start VPN
        VPNHelper.startVPN(this, config, "My VPN Connection")
        
        binding.btnConnect.isEnabled = false
        binding.btnConnect.text = "Connecting..."
    }
    
    private fun disconnectVPN() {
        VPNHelper.stopVPN(this)
        // Don't stop proxy - it runs independently
        binding.btnConnect.isEnabled = true
    }
    
    private fun startProxy() {
        if (!binding.switchProxyEnabled.isChecked) {
            return
        }
        
        val proxyHost = binding.etProxyHost.text.toString().trim()
        val proxyPortStr = binding.etProxyPort.text.toString().trim()
        
        if (proxyHost.isEmpty()) {
            Toast.makeText(this, "Please enter proxy server address", Toast.LENGTH_SHORT).show()
            // Temporarily disable listener to avoid recursion
            isRestoringProxyState = true
            binding.switchProxyEnabled.isChecked = false
            isRestoringProxyState = false
            ProxyPreferences.setProxyEnabled(this, false)
            return
        }
        
        val proxyPort = if (proxyPortStr.isEmpty()) {
            8080
        } else {
            proxyPortStr.toIntOrNull()?.takeIf { it in 1..65535 } ?: run {
                Toast.makeText(this, "Invalid port number", Toast.LENGTH_SHORT).show()
                isRestoringProxyState = true
                binding.switchProxyEnabled.isChecked = false
                isRestoringProxyState = false
                ProxyPreferences.setProxyEnabled(this, false)
                return
            }
        }
        
        val proxyType = when {
            binding.rbProxyHttp.isChecked -> ProxyManager.ProxyType.HTTP
            binding.rbProxyHttps.isChecked -> ProxyManager.ProxyType.HTTPS
            binding.rbProxySocks5.isChecked -> ProxyManager.ProxyType.SOCKS5
            else -> ProxyManager.ProxyType.HTTP
        }
        
        val proxyUsername = binding.etProxyUsername.text.toString().trim()
        val proxyPassword = binding.etProxyPassword.text.toString().trim()
        
        val proxyConfig = ProxyManager.ProxyConfig(
            host = proxyHost,
            port = proxyPort,
            type = proxyType,
            username = proxyUsername,
            password = proxyPassword,
            enabled = true
        )
        
        try {
            // Save proxy config for persistence
            ProxyPreferences.saveProxyConfig(this, proxyConfig, true)
            
            // Start proxy service in background - runs independently of VPN
            ProxyService.startService(this, proxyConfig)
            
            Toast.makeText(this, "Proxy started: $proxyHost:$proxyPort", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to start proxy: ${e.message}", Toast.LENGTH_LONG).show()
            isRestoringProxyState = true
            binding.switchProxyEnabled.isChecked = false
            isRestoringProxyState = false
            ProxyPreferences.setProxyEnabled(this, false)
        }
    }
    
    private fun stopProxy() {
        try {
            val wasActive = ProxySDKManager.isProxyActive() || ProxyManager.isProxyActive()
            
            if (wasActive) {
                ProxyService.stopService(this)
                ProxySDKManager.stopProxy(this)
                ProxyManager.stopProxy()
                ProxyPreferences.setProxyEnabled(this, false)
                Toast.makeText(this, "Proxy stopped", Toast.LENGTH_SHORT).show()
            }
            // If not active, silently return - no need to show toast
        } catch (e: Exception) {
            Toast.makeText(this, "Error stopping proxy: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun updateProxyStatus() {
        try {
            // Check both SDK and legacy proxy status
            val isActive = try {
                ProxySDKManager.isProxyActive() || ProxyManager.isProxyActive()
            } catch (e: Exception) {
                false
            }
            
            val config = try {
                ProxyManager.getCurrentProxyConfig()
            } catch (e: Exception) {
                null
            }
            
            val sdkStatus = try {
                ProxySDKManager.getProxyStatus()
            } catch (e: Exception) {
                ProxyStatus.DISCONNECTED
            }
            
            if (isActive) {
                val statusText = when (sdkStatus) {
                    ProxyStatus.CONNECTED -> "Connected"
                    ProxyStatus.CONNECTING -> "Connecting..."
                    ProxyStatus.ERROR -> "Error"
                    else -> "Active"
                }
                
                if (config != null) {
                    binding.tvProxyStatus.text = "Proxy: $statusText (${config.host}:${config.port})"
                } else {
                    binding.tvProxyStatus.text = "Proxy: $statusText"
                }
                binding.tvProxyStatus.setTextColor(getColor(android.R.color.holo_green_dark))
            } else {
                binding.tvProxyStatus.text = "Proxy: Inactive (Independent of VPN)"
                binding.tvProxyStatus.setTextColor(getColor(android.R.color.holo_red_dark))
            }
        } catch (e: Exception) {
            // Handle errors gracefully
        }
    }
    
    private fun showServerSelectionDialog() {
        val servers = listOf(
            "Free VPN Server 1" to "freevpn.example.com",
            "Free VPN Server 2" to "vpn2.example.com",
            "Free VPN Server 3" to "vpn3.example.com"
        )
        
        val serverNames = servers.map { it.first }.toTypedArray()
        
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Select VPN Server")
            .setItems(serverNames) { _, which ->
                val selectedServer = servers[which]
                binding.etServerAddress.setText(selectedServer.second)
                binding.tvSelectedServer.text = "Selected: ${selectedServer.first}"
                Toast.makeText(this, "Server selected: ${selectedServer.first}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    
    override fun onDestroy() {
        super.onDestroy()
        // Cancel UI update job to prevent memory leaks
        uiUpdateJob?.cancel()
        // Remove VPN status listener
        try {
            val vpnStatusClass = Class.forName("de.blinkt.openvpn.core.VpnStatus")
            val removeStateListenerMethod = vpnStatusClass.getMethod("removeStateListener", Any::class.java)
            vpnStatusListener?.let { removeStateListenerMethod.invoke(null, it) }
        } catch (e: Exception) {
            // Library not available, ignore
        }
    }
}
