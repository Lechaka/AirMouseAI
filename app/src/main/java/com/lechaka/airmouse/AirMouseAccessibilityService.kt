package com.lechaka.airmouse

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.abs

/**
 * System-wide hand pointer and gesture actions.
 * Pinch = tap; dominant hand movement = scroll; held fist = Android Back.
 */
class AirMouseAccessibilityService : AccessibilityService() {
    private lateinit var windowManager: WindowManager
    private var pointerView: PointerView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastPinching = false
    private var lastClickAt = 0L
    private var lastScrollAt = 0L
    private var scrollAnchorX = Float.NaN
    private var scrollAnchorY = Float.NaN
    private var fistStartedAt = 0L
    private var backTriggeredForFist = false
    private var lastBackAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        if (pointerView == null) {
            pointerView = PointerView()
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            windowManager.addView(pointerView, params)
        }
    }

    fun updatePointer(normalizedX: Float, normalizedY: Float, pinching: Boolean, backGesture: Boolean) {
        mainHandler.post {
            val view = pointerView ?: return@post
            val metrics = resources.displayMetrics
            val x = normalizedX.coerceIn(0f, 1f) * metrics.widthPixels
            val y = normalizedY.coerceIn(0f, 1f) * metrics.heightPixels
            view.setPointer(x, y)
            val now = System.currentTimeMillis()

            // A closed fist held steadily invokes Android's system Back action once.
            if (backGesture) {
                if (fistStartedAt == 0L) fistStartedAt = now
                scrollAnchorX = Float.NaN
                scrollAnchorY = Float.NaN
                if (!backTriggeredForFist && now - fistStartedAt >= BACK_HOLD_MS &&
                    now - lastBackAt >= BACK_COOLDOWN_MS
                ) {
                    backTriggeredForFist = true
                    lastBackAt = now
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                lastPinching = false
                return@post
            } else {
                fistStartedAt = 0L
                backTriggeredForFist = false
            }

            if (pinching && !lastPinching && now - lastClickAt > CLICK_COOLDOWN_MS) {
                lastClickAt = now
                performTap(x, y)
                resetScrollAnchor(x, y)
            } else if (!pinching && !lastPinching) {
                if (scrollAnchorX.isNaN() || scrollAnchorY.isNaN()) {
                    resetScrollAnchor(x, y)
                } else if (now - lastScrollAt >= SCROLL_COOLDOWN_MS) {
                    val dx = x - scrollAnchorX
                    val dy = y - scrollAnchorY
                    val horizontal = abs(dx) >= metrics.widthPixels * SCROLL_THRESHOLD &&
                        abs(dx) > abs(dy) * AXIS_DOMINANCE
                    val vertical = abs(dy) >= metrics.heightPixels * SCROLL_THRESHOLD &&
                        abs(dy) > abs(dx) * AXIS_DOMINANCE
                    if (horizontal || vertical) {
                        lastScrollAt = now
                        performSwipe(scrollAnchorX, scrollAnchorY, x, y)
                        resetScrollAnchor(x, y)
                    }
                }
            } else if (pinching) {
                resetScrollAnchor(x, y)
            }
            lastPinching = pinching
        }
    }

    private fun resetScrollAnchor(x: Float, y: Float) {
        scrollAnchorX = x
        scrollAnchorY = y
    }

    private fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 70L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun performSwipe(startX: Float, startY: Float, endX: Float, endY: Float) {
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        val path = Path().apply {
            moveTo(startX.coerceIn(2f, width - 2f), startY.coerceIn(2f, height - 2f))
            lineTo(endX.coerceIn(2f, width - 2f), endY.coerceIn(2f, height - 2f))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 420L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        mainHandler.post {
            pointerView?.let { view ->
                try { windowManager.removeView(view) } catch (_: Exception) { }
            }
            pointerView = null
        }
        if (instance === this) instance = null
        super.onDestroy()
    }

    private inner class PointerView : View(this@AirMouseAccessibilityService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 210, 255)
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        @Volatile private var pointerX = -100f
        @Volatile private var pointerY = -100f

        fun setPointer(x: Float, y: Float) {
            pointerX = x
            pointerY = y
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (pointerX < 0f || pointerY < 0f) return
            canvas.drawCircle(pointerX, pointerY, 22f, paint)
            canvas.drawLine(pointerX - 30f, pointerY, pointerX + 30f, pointerY, paint)
            canvas.drawLine(pointerX, pointerY - 30f, pointerX, pointerY + 30f, paint)
        }
    }

    companion object {
        private const val CLICK_COOLDOWN_MS = 350L
        private const val SCROLL_COOLDOWN_MS = 650L
        private const val BACK_HOLD_MS = 900L
        private const val BACK_COOLDOWN_MS = 1400L
        private const val SCROLL_THRESHOLD = 0.10f
        private const val AXIS_DOMINANCE = 1.30f

        @Volatile private var instance: AirMouseAccessibilityService? = null
        fun updateFromHand(x: Float, y: Float, pinching: Boolean, backGesture: Boolean) {
            instance?.updatePointer(x, y, pinching, backGesture)
        }
        fun isRunning(): Boolean = instance != null
    }
}
