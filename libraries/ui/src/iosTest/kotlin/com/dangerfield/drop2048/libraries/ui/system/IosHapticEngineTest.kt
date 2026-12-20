package com.dangerfield.drop2048.libraries.ui.system

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleRigid

@OptIn(ExperimentalCoroutinesApi::class)
class IosHapticEngineTest {

    @Test
    fun mutedCuesStaySilent() = runTest {
        val impacts = mutableListOf<Float>()
        val engine = IosHapticEngine(this) { _, strength -> impacts += strength }

        engine.play(HapticIntensity.None, 1f)
        engine.play(HapticIntensity.Burst, 0f)
        engine.play(HapticIntensity.DoubleSharp, 0f)
        advanceUntilIdle()

        assertTrue(impacts.isEmpty())
    }

    @Test
    fun lightBurstFades() = runTest {
        val impacts = mutableListOf<Pair<Long, Float>>()
        val engine = IosHapticEngine(this) { _, strength -> impacts += currentTime to strength }

        engine.play(HapticIntensity.Burst, 0.5f)
        advanceUntilIdle()

        assertEquals(
            listOf(0L to 0.5f, 100L to 0.375f, 230L to 0.25f, 340L to 0.15f),
            impacts,
        )
    }

    @Test
    fun stackingOutPreemptsBurst() = runTest {
        val impacts = mutableListOf<Long>()
        val engine = IosHapticEngine(this) { style, _ ->
            if (impacts.isNotEmpty()) assertEquals(UIImpactFeedbackStyleRigid, style)
            impacts += currentTime
        }

        engine.play(HapticIntensity.Burst, 1f)
        advanceTimeBy(50)
        engine.play(HapticIntensity.DoubleSharp, 1f)
        advanceUntilIdle()

        assertEquals(listOf(0L, 50L, 140L), impacts)
    }
}
