package com.dangerfield.drop2048.features.game.impl.reel

import com.dangerfield.drop2048.features.debug.NoDebugController
import com.dangerfield.drop2048.features.game.hasReel
import com.dangerfield.drop2048.features.game.impl.FakeAppLifecycle
import com.dangerfield.drop2048.features.game.impl.GameEffect
import com.dangerfield.drop2048.features.game.impl.GameViewModel
import com.dangerfield.drop2048.libraries.cascade.BlockValue
import com.dangerfield.drop2048.libraries.cascade.numberValue
import com.dangerfield.drop2048.libraries.config.AppConfigMap
import com.dangerfield.drop2048.libraries.flowroutines.testing.CoroutineTest
import com.dangerfield.drop2048.libraries.gameconfig.RewardedContinuesPerRun
import com.dangerfield.drop2048.libraries.ui.system.Cue
import com.dangerfield.drop2048.libraries.ui.system.Sound
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * Plays every scene through the whole game and checks it against the storyboard's
 * own timings. A change to the engine, the pacing or the speed curve that would
 * spoil the store preview fails here, not on camera.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReelSceneTest : CoroutineTest() {

    @Test
    fun snap_startsAFiveStepChainInTheFirstSecond() = runUnitTest {
        val take = film(scene = 0)

        assertEquals(listOf(250), take.locks)
        assertEquals(listOf(500, 750, 1_000, 1_250, 1_500), take.merges)
        assertEquals(7_336, take.score)
    }

    @Test
    fun steer_chainsToA1024() = runUnitTest {
        val take = film(scene = 1)

        assertEquals(listOf(3_500, 5_000), take.locks)
        assertEquals(
            listOf(3_750, 4_000, 5_250, 5_500, 5_750, 6_000, 6_250, 6_500, 6_750, 7_000),
            take.merges,
        )
        assertEquals(32_610, take.score)
    }

    @Test
    fun escape_bombsItsWayOutOfDanger() = runUnitTest {
        val take = film(scene = 2)

        assertEquals(listOf(8_780, 9_750), take.locks)
        assertEquals(listOf(10_000), take.timesOf(Sound.Bomb))
        assertEquals(listOf(10_500, 11_000, 11_500, 12_000, 12_500, 13_000), take.merges)
        assertEquals(41_760, take.score)
        assertFalse(take.game.state.inDanger)
    }

    @Test
    fun payoff_makesA2048AndBurstsItsRow() = runUnitTest {
        val take = film(scene = 3)

        assertEquals(listOf(14_500), take.locks)
        assertEquals(16_250, take.merges.first { it > 15_500 })
        assertEquals(listOf(16_750), take.timesOf(Sound.Burst))
        assertEquals(128_028, take.score)
        assertTrue(take.game.state.board.cells.none { it?.numberValue == BlockValue.V2048 })
    }

    @Test
    fun theBuildPlayersGet_hasNoReel() {
        assertFalse(hasReel(releaseChannel = "store"))
        assertTrue(hasReel(releaseChannel = "beta"))
    }

    private class Take(val game: GameViewModel, val cues: List<Pair<Int, Cue>>) {
        val score: Long get() = game.state.score
        val locks: List<Int> get() = timesOf(Sound.Lock)
        val merges: List<Int> get() = timesOf(Sound.Merge, Sound.MergeBig)
        fun timesOf(vararg sounds: Sound): List<Int> = cues.filter { it.second.sound in sounds }.map { it.first }
    }

    private suspend fun TestScope.film(scene: Int): Take {
        val shot = ReelScenes[scene]
        val from = minOf(shot.startsAt, shot.playsAt)
        val cues = mutableListOf<Pair<Int, Cue>>()
        val game = ReelGames(
            clock = Clock.System,
            appLifecycle = FakeAppLifecycle(),
            debug = NoDebugController,
            continuesPerRun = RewardedContinuesPerRun(
                object : AppConfigMap() {
                    override val map: Map<String, *> = emptyMap<String, Any>()
                },
            ),
        ).gameFor(shot)
        runCurrent()
        val began = currentTime
        backgroundScope.launch {
            game.eventFlow.collect { effect ->
                if (effect is GameEffect.Play) cues += (from + (currentTime - began).toInt()) to effect.cue
            }
        }
        shot.perform(from = from, until = shot.endsAt, act = game::takeAction, press = {})
        runCurrent()
        return Take(game, cues)
    }
}
