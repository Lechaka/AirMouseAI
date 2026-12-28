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
    private val coordinateMapper = CursorCoordinateMapper()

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
            val width = view.width
            val height = view.height
            if (width <= 0 || height <= 0) return@post

            val x = normalizedX.coerceIn(0f, 1f)
            val y = normalizedY.coerceIn(0f, 1f)
            val cursorPoint = coordinateMapper.map(x, y, width, height)
            view.setPointer(cursorPoint.x, cursorPoint.y)

            val actions = gestureStateMachine.process(
                x,
                y,
                pinching,
                fist,
                System.currentTimeMillis()
            )
            val screenOffset = IntArray(2)
            view.getLocationOnScreen(screenOffset)

            actions.forEach { action ->
                when (action) {
                    is GestureStateMachine.Action.Tap -> performTap(
                        cursorPoint.x + screenOffset[0],
                        cursorPoint.y + screenOffset[1]
                    )
                    is GestureStateMachine.Action.Swipe -> {
                        val start = coordinateMapper.mapNormalized(
                            action.startX, action.startY, width, height
                        )
                        val end = coordinateMapper.mapNormalized(
                            action.endX, action.endY, width, height
                        )
                        performSwipe(
                            start.x + screenOffset[0],
                            start.y + screenOffset[1],
                            end.x + screenOffset[0],
                            end.y + screenOffset[1],
                            screenOffset[0],
                            screenOffset[1],
                            width,
                            height
                        )
                    }
                    GestureStateMachine.Action.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
                }
            }
        }
    }

    fun onHandLost() {
        mainHandler.post {
            gestureStateMachine.onHandLost()
            coordinateMapper.reset()
            pointerView?.hidePointer()
        }
    }

    private fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 70L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun performSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        overlayLeft: Int,
        overlayTop: Int,
        overlayWidth: Int,
        overlayHeight: Int
    ) {
        val minX = (overlayLeft + 2).toFloat()
        val minY = (overlayTop + 2).toFloat()
        val maxX = (overlayLeft + overlayWidth - 3).coerceAtLeast(overlayLeft + 2).toFloat()
        val maxY = (overlayTop + overlayHeight - 3).coerceAtLeast(overlayTop + 2).toFloat()
        val path = Path().apply {
            moveTo(startX.coerceIn(minX, maxX), startY.coerceIn(minY, maxY))
            lineTo(endX.coerceIn(minX, maxX), endY.coerceIn(minY, maxY))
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
            coordinateMapper.reset()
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

        fun hidePointer() {
            pointerX = -100f
            pointerY = -100f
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
