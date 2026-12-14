package com.lechaka.airmouse

import android.Manifest
import android.content.pm.PackageManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var diagnosticsText: TextView
    private lateinit var diagnosticsPanel: ScrollView
    private val diagnosticLog = mutableListOf<String>()
    private var lastFrameError = ""
    private lateinit var landmarkOverlay: LandmarkOverlay
    private lateinit var cameraExecutor: ExecutorService
    private var handLandmarker: HandLandmarker? = null
    private var lastDetectionTime = 0L
    private val firstFrameReported = AtomicBoolean(false)

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else statusText.text = "Camera permission is required."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        landmarkOverlay = LandmarkOverlay(this)
        statusText = TextView(this).apply {
            text = "AirMouse AI • Starting hand tracker…"
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(24, 22, 24, 22)
            setBackgroundColor(0xCC101820.toInt())
        }

        diagnosticsText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(16, 12, 16, 12)
            text = "No diagnostic events yet."
        }
        diagnosticsPanel = ScrollView(this).apply {
            visibility = View.GONE
            setBackgroundColor(0xEE101820.toInt())
            addView(diagnosticsText)
        }
        val diagnosticsButton = Button(this).apply {
            text = "Diagnostics"
            setOnClickListener {
                diagnosticsPanel.visibility = if (diagnosticsPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        val copyButton = Button(this).apply {
            text = "Copy report"
            setOnClickListener { copyDiagnosticReport() }
        }
        val accessibilityButton = Button(this).apply {
            text = "Enable mouse"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(diagnosticsButton, LinearLayout.LayoutParams(0, -2, 1f))
            addView(copyButton, LinearLayout.LayoutParams(0, -2, 1f))
            addView(accessibilityButton, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val topPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(statusText, LinearLayout.LayoutParams(-1, -2))
            addView(controls, LinearLayout.LayoutParams(-1, -2))
            addView(diagnosticsPanel, LinearLayout.LayoutParams(-1, 420))
        }
        val root = FrameLayout(this)
        root.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        root.addView(landmarkOverlay, FrameLayout.LayoutParams(-1, -1))
        root.addView(topPanel, FrameLayout.LayoutParams(-1, -2))
        setContentView(root)

        recordDiagnostic("APP", "AirMouse AI started")
        recordDiagnostic("DEVICE", "Android SDK " + android.os.Build.VERSION.SDK_INT + "; " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
        setupHandLandmarker()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun setupHandLandmarker() {
        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath("hand_landmarker.task")
                .build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result, _ -> showHandResult(result) }
                .setErrorListener { error ->
                    runOnUiThread {
                        statusText.text = "Hand tracker error: ${error.message}"
                    }
                    recordFailure("MEDIAPIPE", error)
                }
                .build()
            handLandmarker = HandLandmarker.createFromOptions(this, options)
            recordDiagnostic("MODEL", "Hand Landmarker model loaded successfully")
        } catch (error: Exception) {
            statusText.text = "Could not load hand model: ${error.localizedMessage}"
            recordFailure("MODEL LOAD", error)
        }
    }

    private fun showHandResult(result: HandLandmarkerResult) {
        val points = result.landmarks().firstOrNull()?.map {
            // The front-camera preview is mirrored for a natural selfie view.
            Pair(1f - it.x(), it.y())
        } ?: emptyList()

        val hand = result.landmarks().firstOrNull()
        val pointing = hand?.let { it.size > 8 && it[8].y() < it[6].y() } == true
        if (hand != null && points.size > 8) {
            val thumbTip = hand[4]
            val indexTip = hand[8]
            val pinchDistance = kotlin.math.sqrt(
                (thumbTip.x() - indexTip.x()) * (thumbTip.x() - indexTip.x()) +
                    (thumbTip.y() - indexTip.y()) * (thumbTip.y() - indexTip.y())
            )
            // Coordinates match the mirrored selfie preview used by the landmark overlay.
            AirMouseAccessibilityService.updateFromHand(
                points[8].first,
                points[8].second,
                pinchDistance < 0.055f
            )
        }

        recordDiagnostic("HAND DETECTION", if (points.isEmpty()) "Frame processed; no hand found" else "Hand detected; " + points.size + " landmarks received")
        if (points.isNotEmpty() && !AirMouseAccessibilityService.isRunning()) {
            recordDiagnostic("MOUSE CONTROL", "Accessibility service is not enabled; tap Enable mouse")
        }
        runOnUiThread {
            landmarkOverlay.setLandmarks(points)
            statusText.text = when {
                points.isEmpty() -> "AirMouse AI • Show one hand to the camera"
                pointing -> "Hand detected • Index finger raised"
                else -> "Hand detected • Tracking 21 landmarks"
            }
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            try {
            val cameraProvider = cameraProviderFuture.get()
            recordDiagnostic("CAMERA", "Camera provider initialized")
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                try {
                    val landmarker = handLandmarker
                    if (landmarker == null) {
                        runOnUiThread {
                            statusText.text = "Hand tracker is not loaded. Check model loading error."
                        }
                    } else {
                        // Rotate CameraX frames into upright portrait orientation before detection.
                        val sourceBitmap = imageProxy.toBitmap()
                        val rotation = imageProxy.imageInfo.rotationDegrees
                        val uprightBitmap = if (rotation != 0) {
                            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                            Bitmap.createBitmap(sourceBitmap, 0, 0, sourceBitmap.width, sourceBitmap.height, matrix, true)
                        } else {
                            sourceBitmap
                        }
                        if (firstFrameReported.compareAndSet(false, true)) {
                            runOnUiThread { statusText.text = "Camera frames received • Detecting hand…" }
                            recordDiagnostic("CAMERA FRAMES", "First frame received; rotation=" + rotation + " degrees; size=" + uprightBitmap.width + "x" + uprightBitmap.height)
                        }
                        val mpImage = BitmapImageBuilder(uprightBitmap).build()
                        val timestamp = maxOf(System.currentTimeMillis(), lastDetectionTime + 1)
                        lastDetectionTime = timestamp
                        landmarker.detectAsync(mpImage, timestamp)
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        statusText.text = "Frame processing error: ${error.localizedMessage}"
                    }
                    val signature = error.javaClass.simpleName + ": " + error.localizedMessage
                    if (signature != lastFrameError) {
                        lastFrameError = signature
                        recordFailure("FRAME PROCESSING", error)
                    }
                } finally {
                    imageProxy.close()
                }
            }
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    analysis
                )
                statusText.text = "Camera active • Waiting for hand detection…"
                recordDiagnostic("CAMERA", "Front camera bound to lifecycle successfully")
            } catch (error: Exception) {
                statusText.text = "Unable to start camera: ${error.localizedMessage}"
                recordFailure("CAMERA BIND", error)
            }
            } catch (error: Exception) {
                statusText.text = "Camera initialization failed: ${error.localizedMessage}"
                recordFailure("CAMERA INITIALIZATION", error)
            }
        }, ContextCompat.getMainExecutor(this))
    }


    private fun recordDiagnostic(stage: String, detail: String) {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        synchronized(diagnosticLog) {
            diagnosticLog.add("[$time] [$stage] $detail")
            if (diagnosticLog.size > 150) diagnosticLog.removeAt(0)
        }
        runOnUiThread {
            synchronized(diagnosticLog) {
                diagnosticsText.text = diagnosticLog.joinToString("\n")
            }
        }
    }

    private fun recordFailure(stage: String, error: Throwable) {
        val details = error.javaClass.name + ": " + (error.localizedMessage ?: "No message") + "\n" + error.stackTraceToString()
        recordDiagnostic("$stage ERROR", details)
    }

    private fun copyDiagnosticReport() {
        val report = synchronized(diagnosticLog) { diagnosticLog.joinToString("\n\n") }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("AirMouse AI diagnostic report", report))
        statusText.text = "Diagnostic report copied to clipboard"
    }

    override fun onDestroy() {
        super.onDestroy()
        handLandmarker?.close()
        cameraExecutor.shutdown()
    }
}

private class LandmarkOverlay(context: android.content.Context) : View(context) {
    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 255, 170)
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 210, 255)
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    @Volatile private var landmarks: List<Pair<Float, Float>> = emptyList()

    fun setLandmarks(points: List<Pair<Float, Float>>) {
        landmarks = points
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val points = landmarks
        if (points.isEmpty()) return

        // MediaPipe's 21-point hand layout, drawn as connected finger bones.
        val connections = arrayOf(
            intArrayOf(0, 1, 2, 3, 4),
            intArrayOf(0, 5, 6, 7, 8),
            intArrayOf(5, 9, 10, 11, 12),
            intArrayOf(9, 13, 14, 15, 16),
            intArrayOf(13, 17, 18, 19, 20),
            intArrayOf(0, 17)
        )
        fun px(index: Int) = points[index].first * width
        fun py(index: Int) = points[index].second * height

        connections.forEach { chain ->
            for (i in 0 until chain.size - 1) {
                val a = chain[i]
                val b = chain[i + 1]
                if (a < points.size && b < points.size) {
                    canvas.drawLine(px(a), py(a), px(b), py(b), linePaint)
                }
            }
        }
        points.forEach { point ->
            canvas.drawCircle(point.first * width, point.second * height, 8f, pointPaint)
        }
    }
}