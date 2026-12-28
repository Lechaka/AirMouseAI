package com.lechaka.airmouse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureStateMachineTest {
    @Test
    fun stableHandMustDwellBeforeWaveIsRecognized() {
        val machine = GestureStateMachine()
        assertTrue(machine.process(0.5f, 0.5f, false, false, 1_000L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, false, false, 1_499L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, false, false, 1_500L).isEmpty())
        assertEquals(GestureStateMachine.State.ARMED, machine.state)

        val actions = machine.process(0.5f, 0.65f, false, false, 1_510L)
        assertEquals(1, actions.size)
        assertTrue(actions.single() is GestureStateMachine.Action.Swipe)
    }

    @Test
    fun movementDuringDwellRestartsTheDwellTimer() {
        val machine = GestureStateMachine()
        machine.process(0.5f, 0.5f, false, false, 1_000L)
        machine.process(0.54f, 0.5f, false, false, 1_100L)
        machine.process(0.54f, 0.5f, false, false, 1_599L)
        assertEquals(GestureStateMachine.State.DWELL, machine.state)
        machine.process(0.54f, 0.5f, false, false, 1_600L)
        assertEquals(GestureStateMachine.State.ARMED, machine.state)
    }

    @Test
    fun pinchRequiresTwoFramesAndFiresOnlyOnceUntilReleased() {
        val machine = GestureStateMachine()
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_000L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_016L).single() is GestureStateMachine.Action.Tap)
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_032L).isEmpty())
    }

    @Test
    fun heldPinchDuringClickCooldownDoesNotClickLaterWithoutRelease() {
        val machine = GestureStateMachine()
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_000L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_016L).single() is GestureStateMachine.Action.Tap)

        assertTrue(machine.process(0.5f, 0.5f, false, false, 1_100L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_200L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_216L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_500L).isEmpty())
    }

    @Test
    fun fistMustBeHeldForConfiguredDuration() {
        val machine = GestureStateMachine()
        assertTrue(machine.process(0.5f, 0.5f, false, true, 1_000L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, false, true, 1_899L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, false, true, 1_900L).single() is GestureStateMachine.Action.Back)
    }

    @Test
    fun backRemainsAvailableDuringScrollCooldown() {
        val machine = GestureStateMachine()
        machine.process(0.5f, 0.5f, false, false, 1_000L)
        machine.process(0.5f, 0.5f, false, false, 1_500L)
        assertTrue(machine.process(0.5f, 0.65f, false, false, 1_510L).single() is GestureStateMachine.Action.Swipe)

        assertTrue(machine.process(0.5f, 0.5f, false, true, 1_520L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, false, true, 2_419L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, false, true, 2_420L).single() is GestureStateMachine.Action.Back)
    }

    @Test
    fun pinchRemainsAvailableDuringScrollCooldown() {
        val machine = GestureStateMachine()
        machine.process(0.5f, 0.5f, false, false, 1_000L)
        machine.process(0.5f, 0.5f, false, false, 1_500L)
        assertTrue(machine.process(0.5f, 0.65f, false, false, 1_510L).single() is GestureStateMachine.Action.Swipe)

        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_520L).isEmpty())
        assertTrue(machine.process(0.5f, 0.5f, true, false, 1_536L).single() is GestureStateMachine.Action.Tap)
    }

    @Test
    fun losingHandResetsDwellAndArmedState() {
        val machine = GestureStateMachine()
        machine.process(0.5f, 0.5f, false, false, 1_000L)
        machine.process(0.5f, 0.5f, false, false, 1_500L)
        assertEquals(GestureStateMachine.State.ARMED, machine.state)
        machine.onHandLost()
        assertEquals(GestureStateMachine.State.IDLE, machine.state)
        machine.process(0.5f, 0.5f, false, false, 2_000L)
        assertEquals(GestureStateMachine.State.DWELL, machine.state)
    }
}
