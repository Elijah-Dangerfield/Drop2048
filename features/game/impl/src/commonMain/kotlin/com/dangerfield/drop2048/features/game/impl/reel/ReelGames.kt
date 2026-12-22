package com.dangerfield.drop2048.features.game.impl.reel

import com.dangerfield.drop2048.features.debug.DebugController
import com.dangerfield.drop2048.features.debug.NoDebugController
import com.dangerfield.drop2048.features.debug.NoDiagnostics
import com.dangerfield.drop2048.features.game.impl.GameViewModel
import com.dangerfield.drop2048.features.game.impl.RunFactory
import com.dangerfield.drop2048.features.game.impl.SavedRun
import com.dangerfield.drop2048.features.game.impl.SavedRunStore
import com.dangerfield.drop2048.features.game.impl.StartedRun
import com.dangerfield.drop2048.features.settings.ControlScheme
import com.dangerfield.drop2048.libraries.drop2048.AppCache
import com.dangerfield.drop2048.libraries.drop2048.AppData
import com.dangerfield.drop2048.libraries.drop2048.AppLifecycle
import com.dangerfield.drop2048.libraries.achievements.Achievement
import com.dangerfield.drop2048.libraries.achievements.AchievementState
import com.dangerfield.drop2048.libraries.achievements.AchievementsRepository
import com.dangerfield.drop2048.libraries.achievements.RunOutcome
import com.dangerfield.drop2048.libraries.ads.InMemoryRunActivity
import com.dangerfield.drop2048.libraries.ads.NoBannerAds
import com.dangerfield.drop2048.libraries.ads.NoInterstitials
import com.dangerfield.drop2048.libraries.ads.UnservedAdGate
import com.dangerfield.drop2048.libraries.billing.Entitlements
import com.dangerfield.drop2048.libraries.billing.PaywallCoordinator
import com.dangerfield.drop2048.libraries.billing.PaywallRequest
import com.dangerfield.drop2048.libraries.billing.PaywallTrigger
import com.dangerfield.drop2048.libraries.billing.PurchaseOutcome
import com.dangerfield.drop2048.libraries.billing.RestoreOutcome
import com.dangerfield.drop2048.libraries.gameconfig.RewardedContinuesPerRun
import com.dangerfield.drop2048.libraries.leaderboards.NoLeaderboards
import com.dangerfield.drop2048.libraries.progress.ProgressRepository
import com.dangerfield.drop2048.libraries.progress.RunRecord
import com.dangerfield.drop2048.libraries.progress.RunStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import me.tatarka.inject.annotations.Inject
import kotlin.time.Clock

/**
 * The game players play, wired to nothing that remembers.
 *
 * The preview has to be the real game, so this is the real [GameViewModel]. What
 * it is handed instead of the player's saved run, history, achievements,
 * leaderboards, ads and purchases is below, and none of it keeps anything.
 */
@Inject
class ReelGames(
    private val clock: Clock,
    private val appLifecycle: AppLifecycle,
    private val continuesPerRun: RewardedContinuesPerRun,
    private val debug: DebugController,
) {
    /** Keeps whatever the game reports about itself out of the real numbers. */
    internal fun begin() = debug.markDebugSession()

    internal fun gameFor(scene: ReelScene): GameViewModel = GameViewModel(
        runFactory = object : RunFactory {
            override fun newRun(): StartedRun = scene.run()
        },
        appCache = ReelSettings(),
        savedRunStore = NoSavedRuns,
        progress = NoHistory,
        achievements = NoAchievements,
        leaderboards = NoLeaderboards(),
        clock = clock,
        appLifecycle = appLifecycle,
        debug = NoDebugController,
        diagnostics = NoDiagnostics,
        adGate = UnservedAdGate(),
        interstitials = NoInterstitials(),
        runActivity = InMemoryRunActivity(),
        paywall = NoPaywall,
        banners = NoBannerAds(),
        continuesPerRun = continuesPerRun,
        entitlements = NoStore,
    )
}

/** A player who knows the game and has the arrows on, whatever this phone is set to. */
private class ReelSettings : AppCache {
    private val defaults = AppData(hasUserOnboarded = true, controlScheme = ControlScheme.Both.name)
    private val data = MutableStateFlow(defaults)
    override val updates: Flow<AppData> = data
    override suspend fun get(): AppData = data.value
    override suspend fun set(value: AppData) {
        data.value = value
    }

    override suspend fun clear() {
        data.value = defaults
    }
}

private object NoSavedRuns : SavedRunStore {
    override suspend fun load(): SavedRun? = null
    override suspend fun save(run: SavedRun) = Unit
    override suspend fun clear() = Unit
}

private object NoHistory : ProgressRepository {
    private const val BestScore = 130_450L
    override suspend fun record(run: RunRecord) = Unit
    override fun observeStats(): Flow<RunStats> = emptyFlow()
    override suspend fun bestScore(): Long = BestScore
}

private object NoAchievements : AchievementsRepository {
    override fun observe(): Flow<AchievementState> = emptyFlow()
    override suspend fun state(): AchievementState = AchievementState.Empty
    override suspend fun record(outcome: RunOutcome): List<Achievement> = emptyList()
    override suspend fun reset() = Unit
}

private object NoPaywall : PaywallCoordinator {
    override val requests: Flow<PaywallRequest> = emptyFlow()
    override fun requestOffer(trigger: PaywallTrigger): Boolean = false
    override fun mayOffer(trigger: PaywallTrigger): Boolean = false
    override suspend fun claimStackedOutCard(): Boolean = false
}

private object NoStore : Entitlements {
    override val isPro: StateFlow<Boolean> = MutableStateFlow(true)
    override suspend fun purchasePro(trigger: String?): PurchaseOutcome = PurchaseOutcome.Unavailable
    override suspend fun restore(): RestoreOutcome = RestoreOutcome.Unavailable
}
