package com.dangerfield.drop2048.features.game.impl

import com.dangerfield.drop2048.features.game.impl.GameScenario.Companion.playing
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.flowroutines.testing.CoroutineTest
import com.dangerfield.drop2048.libraries.leaderboards.Leaderboard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * D34's "Weekly leaderboard" option on the stacked-out sheet.
 *
 * Every test ends a real run through the view model, because the rule is about
 * which runs may offer the board and that is decided in `endRun`, next to the
 * guard that decides which runs may post a score.
 *
 * NOT covered here: how the option is drawn (the `game-stacked-out-leaderboard*`
 * goldens) and what the platform does when it opens (`RealLeaderboardsTest`,
 * `PlayGamesServicesTest`).
 */
class WeeklyLeaderboardOnResultsTest : CoroutineTest() {

    private fun GameScenario.stackOut() {
        land()
        waitOutResolution()
        declineContinue()
        assertEquals(GamePhase.StackedOut, state.phase)
    }

    private fun noCard() = FakePaywallCoordinator(cardAvailable = false)

    @Test
    fun hiddenWhenThePlatformHasNoBoardToOffer() = runUnitTest {
        playing(picture = StackedOutBoard, fallingAt = Cell(2, 0), paywall = noCard()) {
            stackOut()

            assertFalse(state.leaderboardOffered)
            assertFalse(state.leaderboardExplainer)
            assertFalse(cache.snapshot.leaderboardExplained, "the one-time line was spent on a sheet that never drew it")
        }
    }

    @Test
    fun shownWhenThePlatformCanOfferIt() = runUnitTest {
        playing(picture = StackedOutBoard, fallingAt = Cell(2, 0), paywall = noCard()) {
            leaderboards.isOfferable.value = true
            stackOut()

            assertTrue(state.leaderboardOffered)
        }
    }

    @Test
    fun theExplainerIsShownOnceAndRemembered() = runUnitTest {
        playing(picture = StackedOutBoard, fallingAt = Cell(2, 0), paywall = noCard()) {
            leaderboards.isOfferable.value = true
            stackOut()

            assertTrue(state.leaderboardExplainer)
            assertTrue(cache.snapshot.leaderboardExplained)

            act(GameAction.Restart)
            stackOut()

            assertTrue(state.leaderboardOffered, "the option itself is not a one-time thing")
            assertFalse(state.leaderboardExplainer, "the line came back on the second run")
        }
    }

    @Test
    fun theSheetWithTheProCardCarriesNeitherTheOptionNorTheLine() = runUnitTest {
        playing(picture = StackedOutBoard, fallingAt = Cell(2, 0)) {
            leaderboards.isOfferable.value = true
            stackOut()

            assertTrue(state.showUpsell)
            assertFalse(state.leaderboardOffered)
            assertFalse(state.leaderboardExplainer)
            assertFalse(cache.snapshot.leaderboardExplained, "the line was marked shown without being shown")
        }
    }

    @Test
    fun tappingItOpensTheWeeklyBoardAndRecordsTheTap() = runUnitTest {
        recordingEvents { events ->
            playing(picture = StackedOutBoard, fallingAt = Cell(2, 0), paywall = noCard()) {
                leaderboards.isOfferable.value = true
                stackOut()

                act(GameAction.OpenLeaderboard)

                assertEquals(listOf<Leaderboard?>(Leaderboard.WeeklyScore), leaderboards.dashboards)
                assertEquals(listOf(mapOf<String, Any?>("surface" to "stacked_out")), events.named("leaderboard.opened"))
            }
        }
    }

    /**
     * Opening the platform's screen pauses the Activity on Android, and the
     * `ON_PAUSE` observer in `GameFeatureEntryPoint` answers every pause with
     * [GameAction.Pause]. The sheet has to be exactly as it was on the way back.
     */
    @Test
    fun theSheetSurvivesThePauseThatOpeningTheBoardCauses() = runUnitTest {
        playing(picture = StackedOutBoard, fallingAt = Cell(2, 0), paywall = noCard()) {
            leaderboards.isOfferable.value = true
            stackOut()
            val sheet = state

            act(GameAction.OpenLeaderboard, GameAction.Pause)
            lifecycle.background()

            assertEquals(sheet, state)
        }
    }

    @Test
    fun aDebugRunPostsNothingAndSoOffersNothing() = runUnitTest {
        playing(
            picture = StackedOutBoard,
            fallingAt = Cell(2, 0),
            debug = FakeDebugController(),
            paywall = noCard(),
        ) {
            leaderboards.isOfferable.value = true
            stackOut()

            assertTrue(leaderboards.submissions.isEmpty())
            assertFalse(state.leaderboardOffered)
            assertFalse(state.leaderboardExplainer)
            assertFalse(cache.snapshot.leaderboardExplained)
        }
    }

    @Test
    fun theTutorialNeverOffersIt() = runUnitTest {
        playing(teach = true, pressPlay = false) {
            leaderboards.isOfferable.value = true

            assertFalse(state.leaderboardOffered)
            assertFalse(state.leaderboardExplainer)
        }
    }

    private companion object {
        /** The same picture `RunEndReportingTest` uses: one block short of the top. */
        val StackedOutBoard = """
            .  .  4  .  .
            .  .  8  .  .
            .  .  16 .  .
            .  .  32 .  .
            .  .  64 .  .
            .  .  128 . .
            .  .  256 . .
        """
    }
}
