package com.dangerfield.drop2048.libraries.leaderboards.impl

import com.dangerfield.drop2048.libraries.config.AppConfigMap
import com.dangerfield.drop2048.libraries.gameconfig.LeaderboardsEnabled
import com.dangerfield.drop2048.libraries.leaderboards.GameServices
import com.dangerfield.drop2048.libraries.leaderboards.GameServicesStatus
import com.dangerfield.drop2048.libraries.leaderboards.Leaderboard
import com.dangerfield.drop2048.libraries.leaderboards.SubmitResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The one double the leaderboard tests need, per `docs/practices/testing.md`.
 *
 * What it is built to record is *whether the platform was touched at all*.
 * Most of what `RealLeaderboards` does is decline to send things, so almost
 * every assertion is about the contents of [submissions] rather than about a
 * return value, and an implementation that submitted everything unconditionally
 * has to fail them.
 */
class FakeGameServices(
    initial: GameServicesStatus = GameServicesStatus.Authenticated,
) : GameServices {

    private val state = MutableStateFlow(initial)

    override val status: StateFlow<GameServicesStatus> = state

    /** Every (leaderboardId, value) pair that reached the platform, in order. */
    val submissions = mutableListOf<Pair<String, Long>>()

    /** Every dashboard request, including the nulls that mean "no focused board". */
    val dashboards = mutableListOf<String?>()

    /** Every achievement id that reached the platform, in order, duplicates included. */
    val reports = mutableListOf<String>()

    var startCalls = 0
        private set

    /** What [submit] answers. Flip it to model a rejection. */
    var result: SubmitResult = SubmitResult.Submitted

    /** What [reportAchievement] answers, separately from [result]. */
    var reportResult: SubmitResult = SubmitResult.Submitted

    /** Models a platform that throws rather than returning, which must not escape. */
    var throwOnSubmit: Boolean = false

    var throwOnReport: Boolean = false

    fun becomes(next: GameServicesStatus) {
        state.value = next
    }

    override fun startAuthentication() {
        startCalls++
    }

    override suspend fun submit(board: Leaderboard, value: Long): SubmitResult {
        submissions += board.id to value
        if (throwOnSubmit) error("Game Center exploded")
        return result
    }

    override suspend fun reportAchievement(achievementId: String): SubmitResult {
        reports += achievementId
        if (throwOnReport) error("Game Center exploded")
        return reportResult
    }

    override suspend fun presentDashboard(board: Leaderboard?) {
        dashboards += board?.id
    }
}

/**
 * `LeaderboardsEnabled` over a map that answers one key, for the kill-switch
 * tests. `AppConfigMap` is abstract rather than an interface and the only method
 * that matters here is the `Boolean` read, so this stubs the flag rather than
 * building a config layer the test does not otherwise use.
 */
fun leaderboardsEnabled(enabled: Boolean): LeaderboardsEnabled =
    LeaderboardsEnabled(
        object : AppConfigMap() {
            override val map: Map<String, *> = mapOf("feature" to mapOf("leaderboards" to enabled))
        },
    )
