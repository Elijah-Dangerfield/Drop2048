package com.dangerfield.drop2048.libraries.cascade

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * SPEC 5.5's table. The engine never reads this — it stores the level and the
 * ViewModel asks how long a row takes — but the numbers ship from here so there
 * is one copy of them, and the floor is asserted because SPEC 5.5 calls it
 * load-bearing: without it the game stops being a puzzle and becomes a reflex
 * test.
 *
 * Levels 1-8 were re-cut in C1c, on the balance harness's clocked measurement of
 * the opening, and the whole table again in D33. Because the curve lives here and
 * not in the run, neither change moved `DeterminismTest`'s pin — confirmed by
 * making it and re-running the suite, not by assuming. `blocksPerLevel` is the other half
 * of SPEC 5.5 and does not have that property: it feeds level advancement, so
 * moving it moves the digest and every recorded score with it.
 */
class SpeedCurveTest {

    private val curve = SpeedCurve.Default

    @Test
    fun theTableMatchesTheSpec() {
        assertEquals(400, curve.msPerRow(1))
        assertEquals(listOf(370, 342, 316), (2..4).map(curve::msPerRow))
        assertEquals(listOf(292, 270, 250, 232), (5..8).map(curve::msPerRow))
        assertEquals(listOf(216, 201, 187, 175), (9..12).map(curve::msPerRow))
        assertEquals(listOf(164, 154, 145, 137), (13..16).map(curve::msPerRow))
        assertEquals(listOf(131, 126, 122, 118), (17..20).map(curve::msPerRow))
        assertEquals(115, curve.msPerRow(21))
    }

    @Test
    fun pastLevelTwentyOneItDropsTwoPerLevelAndThenStops() {
        assertEquals(113, curve.msPerRow(22))
        assertEquals(97, curve.msPerRow(30))
        assertEquals(91, curve.msPerRow(33))
        assertEquals(90, curve.msPerRow(34))
        assertEquals(90, curve.msPerRow(200), "the floor is load-bearing")
    }

    @Test
    fun theCurveNeverGoesBackwards() {
        val readings = (1..300).map(curve::msPerRow)
        assertTrue(readings.zipWithNext().all { (a, b) -> b <= a })
    }
}
