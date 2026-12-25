package com.dangerfield.drop2048.libraries.leaderboards.impl

import android.content.Context
import android.content.pm.PackageManager
import com.dangerfield.drop2048.libraries.core.Catching
import com.dangerfield.drop2048.libraries.core.logOnFailure
import me.tatarka.inject.annotations.Inject
import software.amazon.lastmile.kotlin.inject.anvil.AppScope
import software.amazon.lastmile.kotlin.inject.anvil.ContributesBinding
import software.amazon.lastmile.kotlin.inject.anvil.SingleIn

/**
 * The two values the Play Console mints for this game. Either one blank means
 * Play Games is not set up, and [PlayGamesServices] treats that as the feature
 * not existing.
 */
interface PlayGamesIds {

    /** The numeric Play Games Services project id. */
    val projectId: String

    /** The id of the one score leaderboard. */
    val leaderboardId: String
}

/**
 * Reads both ids out of the merged manifest's `<meta-data>`.
 *
 * The values themselves are string resources in
 * `apps/compose/src/androidMain/res/values/play_games_ids.xml`, which is the one
 * place to edit. They are read through the manifest rather than through `R`
 * because the SDK needs the project id as manifest meta-data anyway, and this
 * module has no resources of its own to hang an `R` class on.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
class ManifestPlayGamesIds(context: Context) : PlayGamesIds {

    private val metaData = Catching {
        context.packageManager
            .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            .metaData
    }.logOnFailure { "Could not read the Play Games ids" }.getOrNull()

    override val projectId: String = read(ProjectIdKey)

    override val leaderboardId: String = read(LeaderboardIdKey)

    @Suppress("DEPRECATION")
    private fun read(key: String): String = metaData?.get(key)?.toString()?.trim().orEmpty()

    private companion object {
        const val ProjectIdKey = "com.google.android.gms.games.APP_ID"
        const val LeaderboardIdKey = "com.dangerfield.drop2048.PLAY_GAMES_LEADERBOARD_ID"
    }
}
