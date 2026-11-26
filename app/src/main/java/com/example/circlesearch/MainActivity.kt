package com.example.circlesearch

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.circlesearch.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        loadSettings()

        binding.grantOverlayButton.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")), REQUEST_OVERLAY)
            }
        }
        binding.saveSettingsButton.setOnClickListener {
            val mode = if (binding.aiMode.isChecked) AppConfig.MODE_AI else AppConfig.MODE_GOOGLE
            val url = binding.apiBaseUrl.text?.toString().orEmpty()
            val key = binding.apiKey.text?.toString().orEmpty()
            val model = binding.modelName.text?.toString().orEmpty()
            if (url.isBlank() || model.isBlank()) {
                Toast.makeText(this, "API URL and model are required.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (mode == AppConfig.MODE_AI && key.isBlank()) {
                Toast.makeText(this, "Enter an API key for AI Vision mode.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            AppConfig.save(this, mode, url, key, model)
            Toast.makeText(this, "Settings saved.", Toast.LENGTH_SHORT).show()
        }
        binding.startStopButton.setOnClickListener {
            if (CircleOverlayService.isRunning) {
                stopService(Intent(this, CircleOverlayService::class.java))
                updateRunning(false)
            } else if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant overlay permission first.", Toast.LENGTH_LONG).show()
            } else {
                val i = Intent(this, CircleOverlayService::class.java).setAction(CircleOverlayService.ACTION_START)
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
                updateRunning(true)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermission()
        updateRunning(CircleOverlayService.isRunning)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY) refreshPermission()
    }

    private fun loadSettings() {
        binding.apiBaseUrl.setText(AppConfig.baseUrl(this))
        binding.apiKey.setText(AppConfig.apiKey(this))
        binding.modelName.setText(AppConfig.model(this))
        if (AppConfig.mode(this) == AppConfig.MODE_AI) binding.aiMode.isChecked = true
        else binding.googleMode.isChecked = true
    }

    private fun refreshPermission() {
        val granted = Settings.canDrawOverlays(this)
        binding.overlayPermissionStatus.text = if (granted) "Overlay permission: Granted"
            else "Overlay permission: Not granted"
        binding.grantOverlayButton.isEnabled = !granted
    }

    private fun updateRunning(running: Boolean) {
        binding.startStopButton.text = if (running) "Stop Floating Circle Button"
            else "Start Floating Circle Button"
        binding.statusText.text = if (running) "Floating trigger is active" else "Overlay service stopped"
    }

    companion object { private const val REQUEST_OVERLAY = 4101 }
}
