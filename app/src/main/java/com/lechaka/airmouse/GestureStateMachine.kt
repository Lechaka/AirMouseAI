package com.lechaka.airmouse

import kotlin.math.abs

/**
 * Converts noisy per-frame hand observations into deliberate, one-shot actions.
 * This class has no Android dependencies so its transitions can be unit-tested.
 */
internal class GestureStateMachine(
    private val pinchConfirmFrames: Int = 2,
    private val backHoldMs: Long = 900L,
    private val clickCooldownMs: Long = 350L,
    private val scrollCooldownMs: Long = 650L,
    private val backCooldownMs: Long = 1400L,
    private val scrollThreshold: Float = 0.10f,
    private val axisDominance: Float = 1.30f
) {
    enum class State { IDLE, TRACKING, PINCH_CANDIDATE, FIST_DWELL, COOLDOWN }

    sealed class Action {
        data class Tap(val x: Float, val y: Float) : Action()
        data class Swipe(val startX: Float, val startY: Float, val endX: Float, val endY: Float) : Action()
        object Back : Action()
    }

    var state: State = State.IDLE
        private set

    private var pinchFrames = 0
    private var pinchFired = false
    private var fistStartedAt = 0L
    private var backFired = false
    private var lastClickAt = 0L
    private var lastScrollAt = 0L
    private var lastBackAt = 0L
    private var lastActionAt = 0L
    private var anchorX = Float.NaN
    private var anchorY = Float.NaN

    fun process(x: Float, y: Float, pinching: Boolean, fist: Boolean, now: Long): List<Action> {
        if (state == State.IDLE) state = State.TRACKING

        if (state == State.COOLDOWN) {
            if (now - lastActionAt < scrollCooldownMs) return emptyList()
            state = State.TRACKING
            setAnchor(x, y)
        }

        // Fist has priority over pinch and movement. Back fires once per hold.
        if (fist) {
            if (state != State.FIST_DWELL) {
                state = State.FIST_DWELL
                fistStartedAt = now
                backFired = false
            }
            anchorX = Float.NaN
            anchorY = Float.NaN
            if (!backFired && now - fistStartedAt >= backHoldMs &&
                now - lastBackAt >= backCooldownMs
            ) {
                backFired = true
                lastBackAt = now
                lastActionAt = now
                return listOf(Action.Back)
            }
            return emptyList()
        } else if (state == State.FIST_DWELL) {
            state = State.TRACKING
            fistStartedAt = 0L
            backFired = false
            setAnchor(x, y)
        }

        if (pinching) {
            if (state != State.PINCH_CANDIDATE) {
                state = State.PINCH_CANDIDATE
                pinchFrames = 1
                pinchFired = false
            } else {
                pinchFrames++
            }
            anchorX = Float.NaN
            anchorY = Float.NaN
            if (!pinchFired && pinchFrames >= pinchConfirmFrames &&
                now - lastClickAt >= clickCooldownMs
            ) {
                pinchFired = true
                lastClickAt = now
                lastActionAt = now
                return listOf(Action.Tap(x, y))
            }
            return emptyList()
        } else if (state == State.PINCH_CANDIDATE) {
            state = State.TRACKING
            pinchFrames = 0
            pinchFired = false
            setAnchor(x, y)
            return emptyList()
        }

        if (anchorX.isNaN() || anchorY.isNaN()) {
            setAnchor(x, y)
            return emptyList()
        }

        if (now - lastScrollAt < scrollCooldownMs) return emptyList()

        val dx = x - anchorX
        val dy = y - anchorY
        val horizontal = abs(dx) >= scrollThreshold && abs(dx) > abs(dy) * axisDominance
        val vertical = abs(dy) >= scrollThreshold && abs(dy) > abs(dx) * axisDominance
        if (horizontal || vertical) {
            val action = Action.Swipe(anchorX, anchorY, x, y)
            lastScrollAt = now
            lastActionAt = now
            state = State.COOLDOWN
            setAnchor(x, y)
            return listOf(action)
        }

        state = State.TRACKING
        return emptyList()
    }

    /** Clear temporal state when tracking loses the hand, preventing stale gestures. */
    fun onHandLost() {
        state = State.IDLE
        pinchFrames = 0
        pinchFired = false
        fistStartedAt = 0L
        backFired = false
        anchorX = Float.NaN
        anchorY = Float.NaN
    }

    private fun setAnchor(x: Float, y: Float) {
        anchorX = x
        anchorY = y
    }
}
