package com.dangerfield.drop2048.libraries.leaderboards.impl

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.dangerfield.drop2048.libraries.drop2048.ActivityProvider
import com.google.android.gms.games.PlayGames
import com.google.android.gms.games.PlayGamesSdk
import com.google.android.gms.games.leaderboard.LeaderboardVariant
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.tatarka.inject.annotations.Inject
import software.amazon.lastmile.kotlin.inject.anvil.AppScope
import software.amazon.lastmile.kotlin.inject.anvil.ContributesBinding
import software.amazon.lastmile.kotlin.inject.anvil.SingleIn
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The Play Games SDK, cut down to the calls [PlayGamesServices] makes.
 *
 * It exists so the decisions above it (blank ids, one submission per run, when
 * to ask for sign-in) can be tested on the JVM. Nothing here decides anything.
 * Every method may throw; the caller catches.
 */
interface PlayGamesClient {

    /**
     * Initialises the SDK and starts calling [onForeground] each time an
     * Activity is resumed. Must run inside `Application.onCreate`, which is
     * where the SDK hooks the Activity lifecycle to sign the player in.
     */
    fun initialize(onForeground: () -> Unit)

    /** Null when there is no Activity to ask from yet. */
    suspend fun isAuthenticated(): Boolean?

    /** Shows the platform's sign-in or profile prompt. True when it ends signed in. */
    suspend fun signIn(): Boolean

    /** True when the platform accepted the score. */
    suspend fun submitScore(leaderboardId: String, value: Long): Boolean

    suspend fun showLeaderboard(leaderboardId: String, weekly: Boolean)

    suspend fun showAllLeaderboards()
}

/**
 * The real one. Play Games builds every client from an Activity, so this keeps
 * the last one it saw for background work (the sign-in check, a submission) and
 * asks the app's [ActivityProvider] for the foreground one when it has to put
 * something on screen.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
class SdkPlayGamesClient(
    private val context: Context,
    private val activities: ActivityProvider,
) : PlayGamesClient {

    @Volatile
    private var lastSeen: WeakReference<Activity> = WeakReference(null)

    override fun initialize(onForeground: () -> Unit) {
        PlayGamesSdk.initialize(context)
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    lastSeen = WeakReference(activity)
                    onForeground()
                }

                override fun onActivityDestroyed(activity: Activity) {
                    if (lastSeen.get() === activity) lastSeen = WeakReference(null)
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            },
        )
    }

    override suspend fun isAuthenticated(): Boolean? {
        val activity = lastSeen.get() ?: return null
        return PlayGames.getGamesSignInClient(activity).isAuthenticated.await().isAuthenticated
    }

    override suspend fun signIn(): Boolean {
        val activity = activities.currentActivity() ?: return false
        return PlayGames.getGamesSignInClient(activity).signIn().await().isAuthenticated
    }

    override suspend fun submitScore(leaderboardId: String, value: Long): Boolean {
        val activity = lastSeen.get() ?: return false
        PlayGames.getLeaderboardsClient(activity).submitScoreImmediate(leaderboardId, value).await()
        return true
    }

    override suspend fun showLeaderboard(leaderboardId: String, weekly: Boolean) {
        val activity = activities.currentActivity() ?: return
        val timeSpan = if (weekly) LeaderboardVariant.TIME_SPAN_WEEKLY else LeaderboardVariant.TIME_SPAN_ALL_TIME
        val intent = PlayGames.getLeaderboardsClient(activity)
            .getLeaderboardIntent(leaderboardId, timeSpan, LeaderboardVariant.COLLECTION_PUBLIC)
            .await()
        withContext(Dispatchers.Main) { activity.startActivityForResult(intent, LeaderboardRequestCode) }
    }

    override suspend fun showAllLeaderboards() {
        val activity = activities.currentActivity() ?: return
        val intent = PlayGames.getLeaderboardsClient(activity).allLeaderboardsIntent.await()
        withContext(Dispatchers.Main) { activity.startActivityForResult(intent, LeaderboardRequestCode) }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (!continuation.isActive) return@addOnCompleteListener
            val error = task.exception
            when {
                error != null -> continuation.resumeWithException(error)
                task.isCanceled -> continuation.cancel()
                else -> continuation.resume(task.result)
            }
        }
    }

    private companion object {
        /** Play Games wants its screens started for a result. Nothing reads the result. */
        const val LeaderboardRequestCode = 9004
    }
}
