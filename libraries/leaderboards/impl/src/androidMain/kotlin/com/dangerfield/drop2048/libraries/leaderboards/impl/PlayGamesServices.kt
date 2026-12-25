package com.dangerfield.drop2048.libraries.leaderboards.impl

import com.dangerfield.drop2048.libraries.core.Catching
import com.dangerfield.drop2048.libraries.core.logging.KLog
import com.dangerfield.drop2048.libraries.flowroutines.AppCoroutineScope
import com.dangerfield.drop2048.libraries.leaderboards.GameServices
import com.dangerfield.drop2048.libraries.leaderboards.GameServicesStatus
import com.dangerfield.drop2048.libraries.leaderboards.Leaderboard
import com.dangerfield.drop2048.libraries.leaderboards.SubmitResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject
import software.amazon.lastmile.kotlin.inject.anvil.AppScope
import software.amazon.lastmile.kotlin.inject.anvil.ContributesBinding
import software.amazon.lastmile.kotlin.inject.anvil.SingleIn

/**
 * Google Play Games Services v2 behind the [GameServices] seam (D34).
 *
 * ## Blank ids mean the feature does not exist
 *
 * [PlayGamesIds] comes from `play_games_ids.xml` in the app module. While either
 * value is blank this reports [GameServicesStatus.Unavailable] from construction
 * and never touches [client], so the SDK is not initialised, no row is drawn and
 * no score goes anywhere. The app manifest removes the SDK's own init provider
 * for the same reason: left in, it would initialise Play Games on every launch
 * whether or not there was a project to talk to.
 *
 * ## One board, sent once
 *
 * A Play leaderboard already has daily, weekly and all-time views of the same
 * submissions. So [keeps] answers true for [Leaderboard.WeeklyScore] only: it is
 * the recurring board, which `RealLeaderboards` resends after every run, and
 * that is what a time-windowed view needs. [Leaderboard.AllTimeScore] is dropped
 * above this seam, because sending it too would post every score twice.
 *
 * ## Sign-in
 *
 * v2 signs the player in on its own at launch. The manifest sets
 * `SUPPRESS_GAME_PROFILE_CREATION`, so a player with no Play Games profile is
 * not asked to make one on the way into the game. They land on
 * [GameServicesStatus.SignInRequired] instead, and [presentDashboard] is the
 * only place `signIn()` is called: asking to see a leaderboard is the moment
 * the player has asked.
 *
 * The answer is read again each time an Activity comes to the foreground, which
 * covers the player who signs in from system settings and comes back.
 *
 * ## Achievements
 *
 * Out of scope on Android. [reportsAchievements] is false, so the layer above
 * drops badge reports rather than holding and retrying them.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
class PlayGamesServices(
    private val ids: PlayGamesIds,
    private val client: PlayGamesClient,
    private val appScope: AppCoroutineScope,
) : GameServices {

    private val logger = KLog.withTag("PlayGames")

    private val configured = ids.projectId.isNotBlank() && ids.leaderboardId.isNotBlank()

    private val state = MutableStateFlow(
        if (configured) GameServicesStatus.Unknown else GameServicesStatus.Unavailable,
    )

    override val status: StateFlow<GameServicesStatus> = state.asStateFlow()

    @Volatile
    private var started = false

    @Volatile
    private var ready = false

    override val reportsAchievements: Boolean = false

    override fun keeps(board: Leaderboard): Boolean = board == Leaderboard.WeeklyScore

    override fun startAuthentication() {
        if (!configured || started) return
        started = true
        Catching { client.initialize(onForeground = ::refresh) }
            .onSuccess { ready = true }
            .onFailure { error ->
                state.value = GameServicesStatus.Unavailable
                note("could not be initialised", error)
            }
    }

    override suspend fun submit(board: Leaderboard, value: Long): SubmitResult {
        if (!ready || state.value != GameServicesStatus.Authenticated) return SubmitResult.NotAuthenticated

        return Catching { client.submitScore(ids.leaderboardId, value) }
            .onFailure { error -> note("did not take the score", error) }
            .map { accepted -> if (accepted) SubmitResult.Submitted else SubmitResult.Failed }
            .getOrDefault(SubmitResult.Failed)
    }

    override suspend fun reportAchievement(achievementId: String): SubmitResult =
        SubmitResult.NotAuthenticated

    override suspend fun presentDashboard(board: Leaderboard?) {
        if (!ready) return
        Catching {
            if (!signedIn()) return
            if (board == null) {
                client.showAllLeaderboards()
            } else {
                client.showLeaderboard(ids.leaderboardId, weekly = board.recurring)
            }
        }.onFailure { error -> note("could not show the leaderboard", error) }
    }

    /**
     * True when the player is signed in, asking them to sign in first if that is
     * the state we are in. Any other state has no entry point drawn, so a call
     * that arrives in one is refused rather than acted on.
     */
    private suspend fun signedIn(): Boolean = when (state.value) {
        GameServicesStatus.Authenticated -> true
        GameServicesStatus.SignInRequired -> client.signIn().also { accepted ->
            if (accepted) state.value = GameServicesStatus.Authenticated
        }
        GameServicesStatus.Unknown, GameServicesStatus.Unavailable -> false
    }

    private fun refresh() {
        appScope.launch {
            Catching { client.isAuthenticated() }
                .onSuccess { authenticated ->
                    when (authenticated) {
                        true -> state.value = GameServicesStatus.Authenticated
                        false -> state.value = GameServicesStatus.SignInRequired
                        null -> Unit
                    }
                }
                .onFailure { error ->
                    state.value = GameServicesStatus.Unavailable
                    note("is unavailable", error)
                }
        }
    }

    /**
     * Offline, signed out and "no Play services on this device" all arrive here
     * as exceptions, and all of them are ordinary. So this is one info line with
     * the exception's type, not an error with the throwable attached: an error
     * per run for every offline player is noise, and the type is enough to tell
     * the cases apart without logging any text the SDK wrote.
     */
    private fun note(what: String, error: Throwable) {
        logger.i { "Play Games $what (${error::class.simpleName})" }
    }
}
