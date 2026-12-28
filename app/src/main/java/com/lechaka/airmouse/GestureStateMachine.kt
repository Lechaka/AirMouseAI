package com.lechaka.airmouse

import kotlin.math.abs

/**
 * Converts noisy per-frame hand observations into deliberate, one-shot actions.
 * This class has no Android dependencies so its transitions can be unit-tested.
 */
internal class GestureStateMachine(
    private val pinchConfirmFrames: Int = 2,
    private val backHoldMs: Long = 900L,
    private val dwellToArmMs: Long = 500L,
    private val dwellStabilityRadius: Float = 0.025f,
    private val clickCooldownMs: Long = 350L,
    private val scrollCooldownMs: Long = 650L,
    private val backCooldownMs: Long = 1400L,
    private val scrollThreshold: Float = 0.10f,
    private val axisDominance: Float = 1.30f
) {
    enum class State { IDLE, DWELL, ARMED, TRACKING, PINCH_CANDIDATE, FIST_DWELL, COOLDOWN }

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
    private var dwellStartedAt = 0L
    private var lastClickAt = 0L
    private var lastScrollAt = 0L
    private var lastBackAt = 0L
    private var lastActionAt = 0L
    private var anchorX = Float.NaN
    private var anchorY = Float.NaN

    fun process(x: Float, y: Float, pinching: Boolean, fist: Boolean, now: Long): List<Action> {
        if (state == State.IDLE) beginDwell(x, y, now)

        val scrollCoolingDown = state == State.COOLDOWN &&
            now - lastActionAt < scrollCooldownMs
        if (state == State.COOLDOWN && !scrollCoolingDown) {
            beginDwell(x, y, now)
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
            beginDwell(x, y, now)
            fistStartedAt = 0L
            backFired = false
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

            // Consume a confirmed pinch even during cooldown. Otherwise a held pinch
            // could unexpectedly click later when the cooldown expires.
            if (!pinchFired && pinchFrames >= pinchConfirmFrames) {
                pinchFired = true
                if (now - lastClickAt >= clickCooldownMs) {
                    lastClickAt = now
                    lastActionAt = now
                    return listOf(Action.Tap(x, y))
                }
            }
            return emptyList()
        } else if (state == State.PINCH_CANDIDATE) {
            pinchFrames = 0
            pinchFired = false
            beginDwell(x, y, now)
            return emptyList()
        }

        // A scroll cooldown suppresses only another wave; pinch and Back remain available.
        if (scrollCoolingDown) return emptyList()

        // A stable hand position must be held before directional movement is armed.
        if (state != State.ARMED) {
            if (anchorX.isNaN() || anchorY.isNaN()) {
                beginDwell(x, y, now)
                return emptyList()
            }
            val driftX = x - anchorX
            val driftY = y - anchorY
            if (abs(driftX) > dwellStabilityRadius || abs(driftY) > dwellStabilityRadius) {
                beginDwell(x, y, now)
                return emptyList()
            }
            if (now - dwellStartedAt >= dwellToArmMs) {
                state = State.ARMED
                setAnchor(x, y)
            }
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

        return emptyList()
    }

    /** Clear temporal gesture state when tracking loses the hand. */
    fun onHandLost() {
        state = State.IDLE
        pinchFrames = 0
        pinchFired = false
        fistStartedAt = 0L
        backFired = false
        dwellStartedAt = 0L
        anchorX = Float.NaN
        anchorY = Float.NaN
    }

    private fun beginDwell(x: Float, y: Float, now: Long) {
        state = State.DWELL
        dwellStartedAt = now
        setAnchor(x, y)
    }

    private fun setAnchor(x: Float, y: Float) {
        anchorX = x
        anchorY = y
    }
}
