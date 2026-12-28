package com.lechaka.airmouse

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.sqrt

/**
 * Owns camera analysis independently of MainActivity so hand tracking continues
 * while the user switches to other apps. AccessibilityService performs gestures.
 */
class HandTrackingService : LifecycleService() {
    private var cameraProvider: ProcessCameraProvider? = null
    private var handLandmarker: HandLandmarker? = null
    private lateinit var cameraExecutor: ExecutorService
    private var lastTimestamp = 0L
    private var lastFrameError = ""

    override fun onCreate() {
        super.onCreate()
        cameraExecutor = Executors.newSingleThreadExecutor()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            startHandTrackingCamera()
        } catch (error: Exception) {
            Log.e(TAG, "Could not start foreground camera service", error)
            AirMouseAccessibilityService.notifyHandLost()
            stopSelf()
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AirMouse hand tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps AirMouse AI hand tracking active across apps."
            }
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("AirMouse AI is tracking")
            .setContentText("Hand control stays active while you use other apps.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun startHandTrackingCamera() {
        if (handLandmarker != null) return
        try {
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath("hand_landmarker.task")
                        .build()
                )
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result, _ -> processHandResult(result) }
                .setErrorListener { error ->
                    Log.e(TAG, "MediaPipe error: ${error.message}", error)
                    AirMouseAccessibilityService.notifyHandLost()
                }
                .build()
            handLandmarker = HandLandmarker.createFromOptions(this, options)
            Log.i(TAG, "MediaPipe hand model loaded")

            val providerFuture = ProcessCameraProvider.getInstance(this)
            providerFuture.addListener({
                try {
                    val provider = providerFuture.get()
                    cameraProvider = provider
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(cameraExecutor) { proxy ->
                        try {
                            val landmarker = handLandmarker
                            if (landmarker != null) {
                                val source = proxy.toBitmap()
                                val rotation = proxy.imageInfo.rotationDegrees
                                val upright = if (rotation != 0) {
                                    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                                    Bitmap.createBitmap(
                                        source, 0, 0, source.width, source.height, matrix, true
                                    )
                                } else {
                                    source
                                }
                                val timestamp = maxOf(
                                    System.currentTimeMillis(),
                                    lastTimestamp + 1
                                )
                                lastTimestamp = timestamp
                                landmarker.detectAsync(
                                    BitmapImageBuilder(upright).build(),
                                    timestamp
                                )
                            }
                        } catch (error: Exception) {
                            val signature = error.javaClass.simpleName + ": " + error.localizedMessage
                            if (signature != lastFrameError) {
                                lastFrameError = signature
                                Log.e(TAG, "Camera frame processing failed", error)
                                AirMouseAccessibilityService.notifyHandLost()
                            }
                        } finally {
                            proxy.close()
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
                        analysis
                    )
                    Log.i(TAG, "Front camera analysis bound to foreground service lifecycle")
                } catch (error: Exception) {
                    Log.e(TAG, "Could not bind front camera", error)
                    AirMouseAccessibilityService.notifyHandLost()
                    stopSelf()
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (error: Exception) {
            Log.e(TAG, "Could not initialize hand tracker", error)
            AirMouseAccessibilityService.notifyHandLost()
            stopSelf()
        }
    }

    private fun processHandResult(result: HandLandmarkerResult) {
        val hand = result.landmarks().firstOrNull()
        if (hand == null || hand.size <= 8) {
            AirMouseAccessibilityService.notifyHandLost()
            return
        }
        val thumb = hand[4]
        val index = hand[8]
        val dx = thumb.x() - index.x()
        val dy = thumb.y() - index.y()
        val pinchDistance = sqrt(dx * dx + dy * dy)

        // A sustained closed fist is the deliberate Android Back gesture.
        val fist = listOf(
            8 to 6,
            12 to 10,
            16 to 14,
            20 to 18
        ).all { (tip, pip) -> hand[tip].y() > hand[pip].y() + 0.015f } &&
            pinchDistance >= 0.055f

        // CameraX analysis frames are not mirrored like a front-camera preview.
        // Mirror X here so moving the hand right moves the on-screen pointer right.
        AirMouseAccessibilityService.updateFromHand(
            1f - index.x(),
            index.y(),
            pinchDistance < 0.055f,
            fist
        )
    }

    override fun onDestroy() {
        AirMouseAccessibilityService.notifyHandLost()
        try {
            cameraProvider?.unbindAll()
        } catch (error: Exception) {
            Log.w(TAG, "Camera cleanup warning", error)
        }
        handLandmarker?.close()
        handLandmarker = null
        cameraExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AirMouseTracking"
        private const val CHANNEL_ID = "airmouse_tracking"
        private const val NOTIFICATION_ID = 4102
    }
}
