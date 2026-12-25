package com.dangerfield.drop2048.libraries.leaderboards.impl

import com.dangerfield.drop2048.libraries.flowroutines.AppCoroutineScope
import com.dangerfield.drop2048.libraries.flowroutines.testing.CoroutineTest
import com.dangerfield.drop2048.libraries.leaderboards.GameServicesStatus
import com.dangerfield.drop2048.libraries.leaderboards.Leaderboard
import com.dangerfield.drop2048.libraries.leaderboards.SubmitResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Android binding's decisions, over a fake SDK.
 *
 * Most tests run the real `RealLeaderboards` on top, because the claims worth
 * making are about what a finished run does to the platform: nothing at all
 * while the ids are blank, and exactly one score once they are not.
 *
 * NOT covered: the SDK itself, the manifest entries, and whether a real Play
 * Console project accepts the ids. Those need a device and a configured project.
 */
class PlayGamesServicesTest : CoroutineTest() {

    private val client = FakePlayGamesClient()

    private fun services(ids: PlayGamesIds = Configured) =
        PlayGamesServices(ids, client, AppCoroutineScope(dispatchers))

    private fun leaderboards(services: PlayGamesServices, enabled: Boolean = true) = RealLeaderboards(
        services = services,
        appScope = AppCoroutineScope(dispatchers),
        featureEnabled = leaderboardsEnabled(enabled),
    )

    @Test
    fun blankIdsAreInert() = runUnitTest {
        listOf(
            Ids(projectId = "", leaderboardId = ""),
            Ids(projectId = "123456789012", leaderboardId = " "),
            Ids(projectId = "", leaderboardId = "CgkIabcEAIQAQ"),
        ).forEach { ids ->
            val services = services(ids)
            val leaderboards = leaderboards(services)

            leaderboards.submit(Leaderboard.AllTimeScore, 4_200L)
            leaderboards.submit(Leaderboard.WeeklyScore, 4_200L)
            leaderboards.reportUnlocked(setOf("FirstMerge"))
            leaderboards.openDashboard(Leaderboard.WeeklyScore)

            assertEquals(GameServicesStatus.Unavailable, services.status.value)
            assertFalse(leaderboards.isOfferable.value)
            assertEquals(SubmitResult.NotAuthenticated, services.submit(Leaderboard.WeeklyScore, 100L))
        }
        assertEquals(emptyList(), client.calls)
    }

    @Test
    fun aFinishedRunSendsOneScoreToTheOneBoard() = runUnitTest {
        val services = services()
        val leaderboards = leaderboards(services)
        client.foreground()

        leaderboards.submit(Leaderboard.AllTimeScore, 4_200L)
        leaderboards.submit(Leaderboard.WeeklyScore, 4_200L)

        assertEquals(listOf("CgkIabcEAIQAQ" to 4_200L), client.scores)
    }

    @Test
    fun everyRunIsSentBecauseTheWeeklyViewResets() = runUnitTest {
        val leaderboards = leaderboards(services())
        client.foreground()

        listOf(4_200L, 900L).forEach { score ->
            leaderboards.submit(Leaderboard.AllTimeScore, score)
            leaderboards.submit(Leaderboard.WeeklyScore, score)
        }

        assertEquals(listOf(4_200L, 900L), client.scores.map { it.second })
    }

    @Test
    fun aScoreEarnedBeforeSignInResolvesIsSentOnceItDoes() = runUnitTest {
        val leaderboards = leaderboards(services())

        leaderboards.submit(Leaderboard.WeeklyScore, 4_200L)
        assertTrue(client.scores.isEmpty())

        client.foreground()

        assertEquals(listOf(4_200L), client.scores.map { it.second })
    }

    @Test
    fun signedOutIsOfferedAndSendsNothing() = runUnitTest {
        client.authenticated = false
        val services = services()
        val leaderboards = leaderboards(services)
        client.foreground()

        leaderboards.submit(Leaderboard.WeeklyScore, 4_200L)

        assertEquals(GameServicesStatus.SignInRequired, services.status.value)
        assertTrue(leaderboards.isOfferable.value)
        assertTrue(client.scores.isEmpty())
    }

    @Test
    fun openingTheWeeklyBoardShowsTheWeeklyView() = runUnitTest {
        val leaderboards = leaderboards(services())
        client.foreground()

        leaderboards.openDashboard(Leaderboard.WeeklyScore)
        leaderboards.openDashboard(Leaderboard.AllTimeScore)
        leaderboards.openDashboard()

        assertEquals(listOf("weekly", "all-time", "all-boards"), client.shown)
        assertEquals(0, client.signIns)
    }

    @Test
    fun aSignedOutTapAsksToSignInAndThenShowsTheBoard() = runUnitTest {
        client.authenticated = false
        val services = services()
        val leaderboards = leaderboards(services)
        client.foreground()

        client.signInSucceeds = false
        leaderboards.openDashboard(Leaderboard.WeeklyScore)
        assertEquals(emptyList(), client.shown)
        assertEquals(GameServicesStatus.SignInRequired, services.status.value)

        client.signInSucceeds = true
        leaderboards.openDashboard(Leaderboard.WeeklyScore)
        assertEquals(listOf("weekly"), client.shown)
        assertEquals(GameServicesStatus.Authenticated, services.status.value)
        assertEquals(2, client.signIns)
    }

    @Test
    fun achievementsAreDroppedRatherThanHeld() = runUnitTest {
        val services = services()
        val leaderboards = leaderboards(services)
        client.foreground()

        leaderboards.reportUnlocked(setOf("FirstMerge", "Reach2048"))
        client.foreground()

        assertFalse(services.reportsAchievements)
        assertEquals(listOf("initialize", "isAuthenticated", "isAuthenticated"), client.calls)
    }

    @Test
    fun theKillSwitchStopsScoresAndTheEntryPoint() = runUnitTest {
        val leaderboards = leaderboards(services(), enabled = false)
        client.foreground()

        leaderboards.submit(Leaderboard.WeeklyScore, 4_200L)
        leaderboards.openDashboard(Leaderboard.WeeklyScore)

        assertFalse(leaderboards.isOfferable.value)
        assertTrue(client.scores.isEmpty())
        assertTrue(client.shown.isEmpty())
    }

    @Test
    fun anSdkThatThrowsNeverEscapes() = runUnitTest {
        val services = services()
        val leaderboards = leaderboards(services)
        client.foreground()
        client.explode = true

        leaderboards.submit(Leaderboard.WeeklyScore, 4_200L)
        leaderboards.openDashboard(Leaderboard.WeeklyScore)
        assertEquals(SubmitResult.Failed, services.submit(Leaderboard.WeeklyScore, 100L))

        client.foreground()
        assertEquals(GameServicesStatus.Unavailable, services.status.value)
        assertFalse(leaderboards.isOfferable.value)
    }

    @Test
    fun anSdkThatCannotInitialiseLeavesTheFeatureOff() = runUnitTest {
        client.explode = true
        val services = services()
        val leaderboards = leaderboards(services)

        leaderboards.openDashboard(Leaderboard.WeeklyScore)

        assertEquals(GameServicesStatus.Unavailable, services.status.value)
        assertEquals(listOf("initialize"), client.calls)
    }

    @Test
    fun initialisationHappensOnce() = runUnitTest {
        val services = services()
        services.startAuthentication()
        services.startAuthentication()

        assertEquals(listOf("initialize"), client.calls)
    }

    private data class Ids(
        override val projectId: String,
        override val leaderboardId: String,
    ) : PlayGamesIds

    private companion object {
        val Configured = Ids(projectId = "123456789012", leaderboardId = "CgkIabcEAIQAQ")
    }
}

/** Records every call that reached the SDK, which for most of these tests should be none or one. */
private class FakePlayGamesClient : PlayGamesClient {

    val calls = mutableListOf<String>()
    val scores = mutableListOf<Pair<String, Long>>()
    val shown = mutableListOf<String>()
    var signIns = 0
        private set

    var authenticated = true
    var signInSucceeds = true
    var explode = false

    private var onForeground: (() -> Unit)? = null

    /** An Activity was resumed. Does nothing until the SDK has been initialised, like the real one. */
    fun foreground() {
        onForeground?.invoke()
    }

    override fun initialize(onForeground: () -> Unit) {
        calls += "initialize"
        if (explode) error("Play services missing")
        this.onForeground = onForeground
    }

    override suspend fun isAuthenticated(): Boolean {
        calls += "isAuthenticated"
        if (explode) error("Play services missing")
        return authenticated
    }

    override suspend fun signIn(): Boolean {
        calls += "signIn"
        signIns++
        return signInSucceeds
    }

    override suspend fun submitScore(leaderboardId: String, value: Long): Boolean {
        calls += "submitScore"
        if (explode) error("Play services missing")
        scores += leaderboardId to value
        return true
    }

    override suspend fun showLeaderboard(leaderboardId: String, weekly: Boolean) {
        calls += "showLeaderboard"
        if (explode) error("Play services missing")
        shown += if (weekly) "weekly" else "all-time"
    }

    override suspend fun showAllLeaderboards() {
        calls += "showAllLeaderboards"
        shown += "all-boards"
    }
}
