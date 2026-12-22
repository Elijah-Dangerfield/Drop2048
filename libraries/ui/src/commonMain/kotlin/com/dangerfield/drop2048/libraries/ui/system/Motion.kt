package com.dangerfield.drop2048.libraries.ui.system

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import kotlin.math.roundToInt

/**
 * The motion vocabulary. Call sites pick a named intent, not a damping ratio, so
 * two things that move in this game move the same way.
 *
 * **The design handoff supplies the timing table, and it overrides C2's.** C2
 * wrote these as springs on the argument that a linear tween on a game about
 * falling objects reads as cheap. The handoff disagrees in the one place that
 * matters and it is right: a tile's *descent* is linear and it has to be, because
 * any easing on a row makes a constant-rate fall read as a stutter. The block
 * glides from one tick to the next at the level's own speed. Everything the
 * design does want to feel springy it gets from an overshooting curve rather than
 * from a physical spring, so the overshoot is the same on every device.
 *
 * The springs C2 wrote are kept where the handoff has nothing to say: press
 * feedback that has no duration in the table, and the cascade pacing, which is a
 * gameplay decision rather than a visual one.
 *
 * What a resolution does to the board is not in here. Its timing is the engine's
 * `Pace`, and its shapes are in the game's `TileBeat`, because both have to be
 * evaluated at any instant rather than started and left to run.
 */
object Motion {

    /** A tile stepping one column sideways under the player's finger. Runs a little past and comes back. */
    const val StepSideMillis: Int = 110
    val StepSideEasing: Easing = CubicBezierEasing(0.2f, 1.35f, 0.4f, 1f)

    /** The block arriving at the top of the board. */
    const val SpawnMillis: Int = 180
    val SpawnEasing: Easing = CubicBezierEasing(0.2f, 1.4f, 0.4f, 1f)

    /** `CHAIN xN`, `ROW BUST!`, `LEVEL N`. In and out, once. */
    const val ToastMillis: Int = 900

    /** A callout that is already up taking its next number. */
    const val ToastSwapMillis: Int = 160

    /** The score swelling as points land. */
    const val ScorePunchMillis: Int = 200

    /** One full breath of the landing ghost. Loops for as long as a tile is falling. */
    const val GhostPulseMillis: Int = 1000

    /** The board ring going red and coming back. Slow on purpose; a fast swap reads as a glitch. */
    const val DangerMillis: Int = 300

    /** One breath of the danger glow, out and back. */
    const val DangerBreathMillis: Int = 1000

    /** The level progress bar growing. */
    const val ProgressMillis: Int = 300

    /** The active-column highlight following the falling tile. */
    const val ColumnHighlightMillis: Int = 150

    /** Press feedback and small state flips. Quick, barely overshoots. */
    val Tap: FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    /** Colour and alpha transitions, where a spring would look like a glitch. */
    fun <T> fade(): AnimationSpec<T> = tween(durationMillis = FadeMillis)

    /** A move into a wall, or a drop refused. Over before the player can dwell on it. */
    const val ShakeMillis: Int = 240

    /** Cell fills, ghosts appearing, anything cross-fading. */
    const val FadeMillis: Int = 160

    /**
     * A hard drop, however far it falls: a small lift, then the fall. Fixed, so
     * the block always lands the same beat after the press.
     */
    const val HardDropLiftMillis: Int = 40
    const val HardDropFallMillis: Int = 90
    const val HardDropMillis: Int = HardDropLiftMillis + HardDropFallMillis

    /** How far a pressed element scales down. Matches `bounceClick`'s default. */
    const val PressScale: Float = 0.90f
}

/**
 * The same duration, shortened when the player has asked for less motion.
 *
 * SPEC 16 is specific about what reduce motion means here: the transcript still
 * plays, it plays faster. Nothing about the game changes, only its rendering —
 * so this scales durations rather than skipping frames or dropping steps, and
 * the engine never sees it.
 *
 * Read from [LocalReduceMotion] inside the component that animates and nowhere
 * else. Threading it as a parameter is how Sodogku ended up with three
 * incompatible idioms for one setting in one repo.
 */
@Composable
@ReadOnlyComposable
fun reducible(millis: Int): Int = reduced(millis, LocalReduceMotion.current)

/**
 * The same scaling, for the one caller that cannot be a composable: the
 * transcript playback pace lives in the game's ViewModel, because the engine has
 * no clock and the frames are handed out over time rather than composed.
 *
 * The setting still comes from [LocalReduceMotion] — the screen reads it and
 * tells the ViewModel — so there is still exactly one place the value is
 * resolved. What this stops is a second `0.4f` written down somewhere the first
 * one cannot be found from.
 */
fun reduced(millis: Int, reduceMotion: Boolean): Int =
    if (reduceMotion) (millis * ReducedMotionScale).roundToInt() else millis

/**
 * Not zero. A cascade that resolves instantly is unreadable — a player who asked
 * for less motion still needs to see which merges happened and in what order.
 */
private const val ReducedMotionScale = 0.4f
