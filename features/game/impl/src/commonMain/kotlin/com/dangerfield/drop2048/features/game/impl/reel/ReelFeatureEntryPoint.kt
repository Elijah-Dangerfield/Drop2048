package com.dangerfield.drop2048.features.game.impl.reel

import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import com.dangerfield.drop2048.features.game.ReelRoute
import com.dangerfield.drop2048.features.game.hasReel
import com.dangerfield.drop2048.libraries.navigation.FeatureEntryPoint
import com.dangerfield.drop2048.libraries.navigation.Router
import com.dangerfield.drop2048.libraries.navigation.routeDeepLink
import com.dangerfield.drop2048.libraries.navigation.screen
import me.tatarka.inject.annotations.Inject
import software.amazon.lastmile.kotlin.inject.anvil.AppScope
import software.amazon.lastmile.kotlin.inject.anvil.ContributesBinding
import software.amazon.lastmile.kotlin.inject.anvil.SingleIn

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, multibinding = true)
@Inject
class ReelFeatureEntryPoint(private val games: () -> ReelGames) : FeatureEntryPoint {
    override fun NavGraphBuilder.buildNavGraph(router: Router) {
        if (!hasReel()) return
        screen<ReelRoute>(
            deepLinks = listOf(routeDeepLink<ReelRoute>(basePath = "drop2048://reel")),
        ) { ReelScreen(remember { games() }) }
    }
}
