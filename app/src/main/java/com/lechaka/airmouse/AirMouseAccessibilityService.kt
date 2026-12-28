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
 * System-wide hand pointer and gesture actions.
 * GestureStateMachine debounces pinch, deliberate fist holds and directional swipes.
 */
class AirMouseAccessibilityService : AccessibilityService() {
    private lateinit var windowManager: WindowManager
    private var pointerView: PointerView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gestureStateMachine = GestureStateMachine()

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

    fun updatePointer(normalizedX: Float, normalizedY: Float, pinching: Boolean, fist: Boolean) {
        mainHandler.post {
            val view = pointerView ?: return@post
            val metrics = resources.displayMetrics
            val x = normalizedX.coerceIn(0f, 1f) * metrics.widthPixels
            val y = normalizedY.coerceIn(0f, 1f) * metrics.heightPixels
            view.setPointer(x, y)

            gestureStateMachine.process(
                normalizedX.coerceIn(0f, 1f),
                normalizedY.coerceIn(0f, 1f),
                pinching,
                fist,
                System.currentTimeMillis()
            ).forEach { action ->
                when (action) {
                    is GestureStateMachine.Action.Tap -> performTap(
                        action.x * metrics.widthPixels,
                        action.y * metrics.heightPixels
                    )
                    is GestureStateMachine.Action.Swipe -> performSwipe(
                        action.startX * metrics.widthPixels,
                        action.startY * metrics.heightPixels,
                        action.endX * metrics.widthPixels,
                        action.endY * metrics.heightPixels
                    )
                    GestureStateMachine.Action.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
        }
    }

    fun onHandLost() {
        mainHandler.post { gestureStateMachine.onHandLost() }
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
            gestureStateMachine.onHandLost()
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

        fun updateFromHand(x: Float, y: Float, pinching: Boolean, fist: Boolean) {
            instance?.updatePointer(x, y, pinching, fist)
        }

        fun notifyHandLost() {
            instance?.onHandLost()
        }

        fun isRunning(): Boolean = instance != null
    }
}
