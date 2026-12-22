package com.dangerfield.drop2048.libraries.cascade

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The contact times come from the store preview's choreography, one lock at a time. */
class ResolutionScheduleTest {

    @Test
    fun singleMerges_landOnTheBeat() {
        val transcript = lock(
            """
            .  .   4  .  .
            .  .   8  .  .
            2  8  16  2  4
            8  2  32 64 16
            """,
            block = value(4),
            at = Cell(2, 1),
        )

        assertEquals(listOf(250, 500, 750, 1000, 1250), transcript.contacts())
        assertEquals(1620, Pace.schedule(transcript).settleMillis)
    }

    @Test
    fun aBlockFallingElsewhere_doesNotHoldTheChainUp() {
        val transcript = lock(
            """
            4   .   .   .   .
            8   .   .   .   .
            16  8   4   .  64
            32 64 128 256 512
            """,
            block = value(4),
            at = Cell(0, 1),
            lastDirection = Direction.LEFT,
        )

        assertEquals(
            listOf(250, 500, 750, 1000, 1250, 1500, 1540, 1750, 1790, 2000),
            transcript.contacts(),
        )
        assertEquals(2370, Pace.schedule(transcript).settleMillis)
    }

    @Test
    fun severalMergesAtOnce_getTwoBeats() {
        val transcript = lock(
            """
            4   .   .   .  .
            16  8   .   .  .
            8   4   8   .  8
            32  8  64   . 16
            8  16   8  64  8
            16 32  64 128 16
            8   4 128  64 32
            """,
            block = SpecialBlock(Special.BOMB),
            at = Cell(3, 4),
            lastDirection = Direction.RIGHT,
        )

        assertEquals(
            listOf(
                250, 290, 750, 775, 1250, 1275, 1750, 1775, 1815, 2250, 2275, 2300, 2325, 2365,
                2750, 2775, 2800, 2825, 2865, 3250, 3275, 3300, 3325, 3365,
            ),
            transcript.contacts(),
        )
        assertEquals(3695, Pace.schedule(transcript).settleMillis)
    }

    @Test
    fun a2048_isHeldBeforeAndAfterItIsMade() {
        val transcript = lock(
            """
            .   32   .   .   64
            128 256  64  8  128
            64  128  8  16  256
            32  64   16  8  512
            64  8    64 32 1024
            32  64  256  8   32
            """,
            block = value(64),
            at = Cell(4, 0),
            lastDirection = Direction.RIGHT,
        )

        assertEquals(
            listOf(
                250, 500, 750, 1000, 1750, 2250, 2690, 3000, 3025, 3050, 3090, 3500, 3525, 3550, 3575, 3615,
                4000, 4025, 4050, 4075, 4115, 4500, 4590, 4550, 4640,
            ),
            transcript.contacts(),
        )
        assertEquals(5010, Pace.schedule(transcript).settleMillis)
    }

    @Test
    fun aPlainLanding_handsTheNextBlockOverQuickly() {
        val transcript = lock("", block = value(4), at = Cell(2, 0))

        assertTrue(transcript.contacts().isEmpty())
        assertEquals(Pace.LandingRestMillis, Pace.schedule(transcript).settleMillis)
    }

    private fun lock(picture: String, block: Block, at: Cell, lastDirection: Direction? = null): Transcript =
        Cascade.apply(
            stateOf(boardOf(picture), FallingBlock(block, at, lastDirection), level = 6),
            Input.Lock,
        ).transcript

    private fun Transcript.contacts(): List<Int> = steps.zip(Pace.schedule(this).at)
        .filter { (step, _) ->
            step is ResolutionStep.Merge || step is ResolutionStep.Detonation ||
                step is ResolutionStep.Burst || step is ResolutionStep.Gravity
        }
        .map { it.second }
}
