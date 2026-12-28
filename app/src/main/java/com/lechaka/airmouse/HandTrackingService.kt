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

    // Adaptive low-pass filtering: suppresses tiny landmark jitter while
    // allowing faster hand movements to move the pointer more responsively.
    private var filteredX = Float.NaN
    private var filteredY = Float.NaN

    // Gesture hysteresis and short temporal confirmation prevent one-frame
    // landmark noise from generating clicks or switching modes.
    private var pinching = false
    private var pinchFrames = 0
    private var pinchReleaseFrames = 0
    private var scrolling = false
    private var scrollFrames = 0
    private var scrollReleaseFrames = 0
    private var backGesture = false
    private var backFrames = 0
    private var backReleaseFrames = 0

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
                    Log.e(TAG, "MediaPipe error: " + error.message, error)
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
                    stopSelf()
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (error: Exception) {
            Log.e(TAG, "Could not initialize hand tracker", error)
            stopSelf()
        }
    }

    private fun processHandResult(result: HandLandmarkerResult) {
        val hand = result.landmarks().firstOrNull() ?: return
        if (hand.size <= 20) return

        val thumb = hand[4]
        val index = hand[8]
        val dx = thumb.x() - index.x()
        val dy = thumb.y() - index.y()
        val pinchDistance = sqrt(dx * dx + dy * dy)

        // Normalize pinch distance against palm length so the pinch works at
        // different camera distances and with different hand sizes.
        val wrist = hand[0]
        val middleMcp = hand[9]
        val palmX = wrist.x() - middleMcp.x()
        val palmY = wrist.y() - middleMcp.y()
        val palmScale = sqrt(palmX * palmX + palmY * palmY).coerceAtLeast(0.04f)
        val pinchRatio = pinchDistance / palmScale

        fun extended(tip: Int, pip: Int): Boolean =
            hand[tip].y() < hand[pip].y() - 0.015f

        fun folded(tip: Int, pip: Int): Boolean =
            hand[tip].y() > hand[pip].y() + 0.005f

        val rawPinch = if (pinching) pinchRatio < PINCH_RELEASE_RATIO
                       else pinchRatio < PINCH_START_RATIO

        val rawScroll = extended(8, 6) && extended(12, 10) &&
            folded(16, 14) && folded(20, 18) && !rawPinch

        val rawBack = folded(8, 6) && folded(12, 10) &&
            folded(16, 14) && folded(20, 18) &&
            pinchRatio > BACK_PINCH_MIN_RATIO

        // Require two consecutive frames to enter a gesture and two to release.
        if (rawPinch) {
            pinchFrames++
            pinchReleaseFrames = 0
            if (pinchFrames >= GESTURE_CONFIRM_FRAMES) pinching = true
        } else {
            pinchReleaseFrames++
            pinchFrames = 0
            if (pinchReleaseFrames >= GESTURE_CONFIRM_FRAMES) pinching = false
        }

        if (rawScroll && !pinching) {
            scrollFrames++
            scrollReleaseFrames = 0
            if (scrollFrames >= GESTURE_CONFIRM_FRAMES) scrolling = true
        } else {
            scrollReleaseFrames++
            scrollFrames = 0
            if (scrollReleaseFrames >= GESTURE_CONFIRM_FRAMES) scrolling = false
        }

        if (rawBack && !pinching && !scrolling) {
            backFrames++
            backReleaseFrames = 0
            if (backFrames >= GESTURE_CONFIRM_FRAMES) backGesture = true
        } else {
            backReleaseFrames++
            backFrames = 0
            if (backReleaseFrames >= GESTURE_CONFIRM_FRAMES) backGesture = false
        }

        // Mirror selfie-camera X, then apply adaptive smoothing and a tiny
        // dead zone to stop the cursor trembling when the hand is held still.
        val rawX = 1f - index.x()
        val rawY = index.y()
        if (filteredX.isNaN() || filteredY.isNaN()) {
            filteredX = rawX
            filteredY = rawY
        } else {
            val moveX = rawX - filteredX
            val moveY = rawY - filteredY
            val movement = sqrt(moveX * moveX + moveY * moveY)
            if (movement >= POINTER_DEAD_ZONE) {
                val alpha = (BASE_SMOOTHING + movement * SPEED_RESPONSE)
                    .coerceIn(BASE_SMOOTHING, MAX_SMOOTHING)
                filteredX += moveX * alpha
                filteredY += moveY * alpha
            }
        }

        AirMouseAccessibilityService.updateFromHand(
            filteredX.coerceIn(0f, 1f),
            filteredY.coerceIn(0f, 1f),
            pinching,
            backGesture,
            scrolling
        )
    }

    override fun onDestroy() {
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
        private const val PINCH_START_RATIO = 0.32f
        private const val PINCH_RELEASE_RATIO = 0.47f
        private const val BACK_PINCH_MIN_RATIO = 0.52f
        private const val GESTURE_CONFIRM_FRAMES = 2
        private const val POINTER_DEAD_ZONE = 0.0025f
        private const val BASE_SMOOTHING = 0.18f
        private const val MAX_SMOOTHING = 0.58f
        private const val SPEED_RESPONSE = 2.0f
    }
}
