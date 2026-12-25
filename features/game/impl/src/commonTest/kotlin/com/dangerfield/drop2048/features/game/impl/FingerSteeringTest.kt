package com.dangerfield.drop2048.features.game.impl

import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.ui.system.Motion
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A finger on the board carries the falling block (D32).
 *
 * The block is drawn where the finger is and the engine stays on whole columns,
 * so there are two things to get wrong: where the block is drawn, and what the
 * engine is asked for. Both are plain arithmetic in [FallingBody], and these
 * drive it the way the board does, with a finger in pixels and a frame clock in
 * milliseconds.
 */
class FingerSteeringTest {

    private val body = FallingBody(calm = false)

    private val x: Float get() = body.pose().x
    private val y: Float get() = body.pose().y

    @Test
    fun theBlockIsDrawnWhereTheFingerIs() {
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)

        body.dragTo(GrabX + 30f)
        assertNear(2.3f, x)

        body.dragTo(GrabX - 30f)
        assertNear(1.7f, x)

        body.dragTo(GrabX)
        assertNear(2f, x, "out and back is where it started")
    }

    @Test
    fun itStopsAtTheEdgesOfTheBoard() {
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)

        body.dragTo(GrabX + 5_000f)
        assertNear(4f, x)

        body.dragTo(GrabX - 5_000f)
        assertNear(0f, x)
    }

    @Test
    fun itStopsAtTheColumnsAGuidedDropAllows() {
        body.follow(aim(col = 2, allowed = 2..3), animate = true)
        body.grab(GrabX, CellWidth)

        assertEquals(3, body.dragTo(GrabX + 5_000f))
        assertNear(3f, x)

        assertEquals(2, body.dragTo(GrabX - 5_000f))
        assertNear(2f, x)
    }

    @Test
    fun itStopsAgainstAPlacedBlock() {
        body.follow(aim(col = 2, rooms = listOf(5, 5, 5, Lanes.Shut, 5)), animate = true)
        body.grab(GrabX, CellWidth)

        assertNull(body.dragTo(GrabX + 250f), "the engine would refuse it, so it is not asked")
        assertNear(2f, x)
    }

    @Test
    fun itIsNeverDrawnOverAPlacedBlock() {
        val ledge = aim(col = 2, rooms = listOf(5, 5, 5, 0, 0), fallMillis = 400)
        body.follow(ledge, animate = true)
        body.advance(200f)
        assertTrue(y > ledge.cell.row, "it is already on its way to the next row")

        body.grab(GrabX, CellWidth)
        assertEquals(3, body.dragTo(GrabX + 80f), "the engine can take it there, so it is asked at once")
        assertNear(2f, x, "but the block waits until it has been lifted clear")

        repeat(60) {
            body.advance(FrameMillis)
            assertTrue(
                y <= ledge.lanes.floorBetween(x, x) + Tolerance,
                "at x=$x the block is drawn at row $y, inside a placed block",
            )
        }
        assertNear(2.8f, x)
        assertNear(2f, y)
    }

    @Test
    fun lettingGoSettlesAtOneSpeed() {
        val near = millisToSettle(offsetCells = 0.2f)
        val far = millisToSettle(offsetCells = 0.4f)

        assertNear(0.2f / FallingBody.SettleCellsPerMilli, near, tolerance = 1.5f)
        assertNear(0.4f / FallingBody.SettleCellsPerMilli, far, tolerance = 1.5f)
    }

    @Test
    fun aLongSettleIsCapped() {
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)
        body.dragTo(GrabX + 2f * CellWidth)
        body.release()

        val millis = millisUntil { x == 2f }

        assertTrue(millis <= FallingBody.SettleLongestMillis + 1f, "two columns took $millis ms")
    }

    @Test
    fun aColumnIsAskedForOnce() {
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)

        val asked = listOf(10f, 20f, 40f, 60f, 70f, 90f, 140f, 160f).map { body.dragTo(GrabX + it) }
        assertEquals(listOf(null, null, null, 3, null, null, null, 4), asked)

        body.follow(aim(col = 4), animate = true)
        assertNull(body.dragTo(GrabX + 170f), "the engine catching up is not a reason to ask again")
    }

    @Test
    fun aNewBlockIsHeldFromWhereItSpawned() {
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)
        body.dragTo(GrabX + 130f)
        assertNear(3.3f, x)

        body.follow(aim(col = 1, drop = 2), animate = true)
        assertNear(1f, x, "a held finger does not move the next block")
        assertNull(body.dragTo(GrabX + 130f))
        assertNear(1f, x)

        assertEquals(2, body.dragTo(GrabX + 190f))
        assertNear(1.6f, x)
    }

    @Test
    fun aBlockWithNowhereLeftToFallSitsInItsColumn() {
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)
        body.dragTo(GrabX + 40f)
        assertNear(2.4f, x)

        body.follow(aim(col = 2, row = 3, rooms = List(Cols) { 0 }), animate = true)
        body.advance(0.4f / FallingBody.SettleCellsPerMilli + 1f)
        assertNear(2f, x, "so that locking does not move it")

        assertEquals(3, body.dragTo(GrabX + 60f), "it can still be slid along the stack")
        assertNear(2f, x)
    }

    @Test
    fun aButtonStepKeepsItsLean() {
        body.follow(aim(col = 2), animate = true)
        body.follow(aim(col = 3), animate = true)

        body.advance(Motion.StepSideMillis / 2f)
        assertNotEquals(0f, body.pose().degrees)

        body.advance(Motion.StepSideMillis / 2f)
        assertNear(3f, x)
        assertEquals(0f, body.pose().degrees)
    }

    @Test
    fun aFlickAfterASlideFallsDownItsOwnColumn() {
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)
        body.dragTo(GrabX + 40f)
        body.release()

        body.follow(aim(col = 2, row = 7, dropping = true), animate = true)
        body.advance(HardDrop.LiftMillis)

        assertNear(2f, x, "it is in its column before it starts down")
    }

    private fun millisToSettle(offsetCells: Float): Float {
        val body = FallingBody(calm = false)
        body.follow(aim(col = 2), animate = true)
        body.grab(GrabX, CellWidth)
        body.dragTo(GrabX + offsetCells * CellWidth)
        body.release()
        var millis = 0f
        while (body.pose().x != 2f && millis < 1_000f) {
            body.advance(1f)
            millis += 1f
        }
        return millis
    }

    private fun millisUntil(done: () -> Boolean): Float {
        var millis = 0f
        while (!done() && millis < 1_000f) {
            body.advance(1f)
            millis += 1f
        }
        return millis
    }

    private fun aim(
        col: Int,
        row: Int = 2,
        drop: Int = 1,
        rooms: List<Int> = List(Cols) { 5 },
        allowed: IntRange = 0 until Cols,
        fallMillis: Int? = null,
        dropping: Boolean = false,
    ) = Aim(
        drop = drop,
        cell = Cell(col, row),
        lanes = Lanes(row, rooms, allowed),
        fallMillis = fallMillis,
        dropping = dropping,
    )

    private fun assertNear(expected: Float, actual: Float, message: String? = null, tolerance: Float = Tolerance) {
        assertTrue(abs(expected - actual) <= tolerance, "${message ?: "expected"} $expected, was $actual")
    }

    private companion object {
        const val Cols = 5
        const val CellWidth = 100f
        const val GrabX = 500f
        const val FrameMillis = 8f
        const val Tolerance = 0.001f
    }
}
