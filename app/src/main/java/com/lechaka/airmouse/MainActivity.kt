package com.lechaka.airmouse

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var statusText: TextView

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Android permits an FGS without notification permission; its notice remains
        // visible in the system's active-app/foreground-service area.
        startTrackingService()
    }

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) requestNotificationAndStart()
        else statusText.text = "Camera permission is required for hand tracking."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        statusText = TextView(this).apply {
            text = "AirMouse AI\n\nBackground hand tracking keeps running when you switch apps.\n\nAllow camera access, then start tracking."
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
        }

        val startButton = Button(this).apply {
            text = "Start hand tracking"
            setOnClickListener { checkCameraAndStart() }
        }
        val stopButton = Button(this).apply {
            text = "Stop hand tracking"
            setOnClickListener {
                stopService(Intent(this@MainActivity, HandTrackingService::class.java))
                statusText.text = "Hand tracking stopped."
            }
        }
        val accessibilityButton = Button(this).apply {
            text = "Enable mouse control"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            addView(statusText, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(startButton, LinearLayout.LayoutParams(-1, -2))
            addView(stopButton, LinearLayout.LayoutParams(-1, -2))
            addView(accessibilityButton, LinearLayout.LayoutParams(-1, -2))
        })

        checkCameraAndStart()
    }

    private fun checkCameraAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationAndStart()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun requestNotificationAndStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startTrackingService()
        }
    }

    private fun startTrackingService() {
        try {
            val intent = Intent(this, HandTrackingService::class.java)
            ContextCompat.startForegroundService(this, intent)
            statusText.text = "Starting camera tracking…\n\nKeep AirMouse AI running in its notification while you switch apps. Pinch clicks and hand movement are sent to the system mouse service."
        } catch (error: Exception) {
            statusText.text = "Could not start background tracking: ${error.localizedMessage}"
        }
    }
}
