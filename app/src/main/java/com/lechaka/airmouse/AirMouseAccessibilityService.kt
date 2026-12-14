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
 * Draws a system-wide pointer and converts a thumb/index pinch into a tap.
 * Android requires the user to enable this service explicitly in Accessibility settings.
 */
class AirMouseAccessibilityService : AccessibilityService() {
    private lateinit var windowManager: WindowManager
    private var pointerView: PointerView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastPinching = false
    private var lastClickAt = 0L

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
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            windowManager.addView(pointerView, params)
        }
    }

    fun updatePointer(normalizedX: Float, normalizedY: Float, pinching: Boolean) {
        mainHandler.post {
            val view = pointerView ?: return@post
            val metrics = resources.displayMetrics
            val x = (normalizedX.coerceIn(0f, 1f) * metrics.widthPixels)
            val y = (normalizedY.coerceIn(0f, 1f) * metrics.heightPixels)
            view.setPointer(x, y)
            val now = System.currentTimeMillis()
            if (pinching && !lastPinching && now - lastClickAt > 350L) {
                lastClickAt = now
                performTap(x, y)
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
