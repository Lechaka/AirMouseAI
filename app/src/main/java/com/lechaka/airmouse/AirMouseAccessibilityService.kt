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

/**
 * Draws a system-wide pointer and translates hand movement into system gestures.
 * Pinch = tap. A deliberate vertical finger movement = scroll swipe.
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

    fun updatePointer(normalizedX: Float, normalizedY: Float, pinching: Boolean) {
        mainHandler.post {
            val view = pointerView ?: return@post
            val metrics = resources.displayMetrics
            val x = normalizedX.coerceIn(0f, 1f) * metrics.widthPixels
            val y = normalizedY.coerceIn(0f, 1f) * metrics.heightPixels
            view.setPointer(x, y)

            val now = System.currentTimeMillis()
            if (pinching && !lastPinching && now - lastClickAt > 350L) {
                lastClickAt = now
                performTap(x, y)
                scrollAnchorX = Float.NaN
                scrollAnchorY = Float.NaN
            } else if (!pinching && !lastPinching) {
                if (scrollAnchorY.isNaN()) {
                    scrollAnchorX = x
                    scrollAnchorY = y
                } else if (now - lastScrollAt > 650L) {
                    val deltaY = y - scrollAnchorY
                    val deltaX = x - scrollAnchorX
                    // Accumulate movement from an anchor so normal camera frames can be small.
                    if (kotlin.math.abs(deltaY) > metrics.heightPixels * 0.12f &&
                        kotlin.math.abs(deltaY) > kotlin.math.abs(deltaX) * 1.35f
                    ) {
                        lastScrollAt = now
                        performSwipe(scrollAnchorX, scrollAnchorY, x, y)
                        scrollAnchorX = x
                        scrollAnchorY = y
                    }
                }
            } else if (pinching) {
                scrollAnchorX = x
                scrollAnchorY = y
            }
            lastPinching = pinching
        }
    }

    private fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 70L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun performSwipe(startX: Float, startY: Float, endX: Float, endY: Float) {
        val path = Path().apply {
            moveTo(startX.coerceIn(2f, resources.displayMetrics.widthPixels - 2f),
                startY.coerceIn(2f, resources.displayMetrics.heightPixels - 2f))
            lineTo(endX.coerceIn(2f, resources.displayMetrics.widthPixels - 2f),
                endY.coerceIn(2f, resources.displayMetrics.heightPixels - 2f))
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
        @Volatile private var instance: AirMouseAccessibilityService? = null
        fun updateFromHand(x: Float, y: Float, pinching: Boolean) {
            instance?.updatePointer(x, y, pinching)
        }
        fun isRunning(): Boolean = instance != null
    }
}
