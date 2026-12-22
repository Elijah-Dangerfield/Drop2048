package com.dangerfield.drop2048.features.game.impl

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import com.dangerfield.drop2048.libraries.ui.system.Motion
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What one block looks like at one instant. Reused from frame to frame, so drawing allocates nothing. */
class TilePose {
    /** In cells. A whole number is the middle of that column or row. */
    var x: Float = 0f
    var y: Float = 0f
    var scaleX: Float = 1f
    var scaleY: Float = 1f
    var degrees: Float = 0f
    var alpha: Float = 1f

    /** White laid over the block, 0 to 1. */
    var flash: Float = 0f

    /** Light in the block's own colour around it, 0 to 1. */
    var glow: Float = 0f

    /** Whether it squashes against its bottom edge rather than its middle. */
    var grounded: Boolean = false

    internal fun reset(x: Float, y: Float) {
        this.x = x
        this.y = y
        scaleX = 1f
        scaleY = 1f
        degrees = 0f
        alpha = 1f
        flash = 0f
        glow = 0f
        grounded = false
    }

    internal fun scale(by: Float) = scale(by, by)

    internal fun scale(x: Float, y: Float) {
        scaleX *= x
        scaleY *= y
    }
}

/**
 * Where [this] is and what shape it is [t] milliseconds after the lock.
 *
 * [calm] leaves out everything but the travel, the pop and the fade, for a player
 * who asked for less motion.
 */
fun TileTrack.poseAt(t: Float, into: TilePose, calm: Boolean = false) {
    into.reset(start.col.toFloat(), start.row.toFloat())
    if (t < bornAt || t >= goneAt) {
        into.alpha = 0f
        return
    }
    moves.forEach { move -> if (t >= move.at) into.follow(move, t) }
    beats.forEach { beat ->
        val u = (t - beat.at) / beat.millis
        if (u >= 0f && u < 1f && !(calm && beat.isExtra)) into.apply(beat, u, t)
    }
    val terminal = (beats.firstOrNull() as? TileBeat.Pop)?.terminal == true
    if (terminal && !calm) {
        into.scale(1f + 0.025f * sin(2f * Pi * (t - bornAt) / 250f))
        into.glow = max(into.glow, 0.3f)
    }
}

private fun TilePose.follow(move: TileMove, t: Float) {
    val u = ((t - move.at) / move.millis).coerceIn(0f, 1f)
    val w = (if (move.falls) GravityEasing else TravelEasing).transform(u)
    x = lerp(move.from.col.toFloat(), move.to.col.toFloat(), w)
    y = lerp(move.from.row.toFloat(), move.to.row.toFloat(), w)
}

private val TileBeat.isExtra: Boolean
    get() = when (this) {
        is TileBeat.Nudge, is TileBeat.Tremble, is TileBeat.Fuse, is TileBeat.Land, is TileBeat.Swell -> true
        is TileBeat.SpawnIn, is TileBeat.Pop, is TileBeat.Knock, is TileBeat.Shatter -> false
    }

private fun TilePose.apply(beat: TileBeat, u: Float, t: Float) {
    when (beat) {
        is TileBeat.SpawnIn -> spawnIn(u * beat.millis)
        is TileBeat.Land -> land(u, if (beat.soft) 0.45f else 1f)

        is TileBeat.Swell -> {
            scale(1f + 0.06f * u)
            whiten(0.25f * u)
        }

        is TileBeat.Pop -> {
            scale(popScale(u, beat.peak))
            whiten(0.7f * (1f - min(1f, u * beat.millis / FlashMillis)))
        }

        is TileBeat.Nudge -> {
            val push = 0.045f * 1.6f * sin(Pi * u) * (1f - u)
            x += beat.dx * push
            y += beat.dy * push
        }

        is TileBeat.Fuse -> {
            scale(1f + 0.16f * u)
            x += 0.03f * u * wave(t, hertz = 24f)
            whiten(0.5f * u * (0.5f + 0.5f * wave(t, hertz = 12f)))
        }

        is TileBeat.Tremble -> {
            scale(1f + 0.05f * u)
            x += 0.035f * u * wave(t, hertz = 22f)
            whiten(0.35f * u)
            glow = max(glow, u)
        }

        is TileBeat.Knock -> {
            val w = KnockEasing.transform(u)
            x += beat.dx * 0.35f * w
            y += beat.dy * 0.35f * w
            scale(1f - 0.6f * w)
            degrees += 28f * w * (if (beat.dx != 0) beat.dx.toFloat() else 0.4f)
            alpha *= 1f - u
            whiten(1f - 0.4f * u)
        }

        is TileBeat.Shatter -> {
            scale(1f + 0.18f * u)
            alpha *= 1f - u * u
            whiten(min(1f, u * 2.5f))
        }
    }
}

/** A new block growing into place. Also how the falling block arrives. */
internal fun TilePose.spawnIn(elapsedMillis: Float) {
    if (elapsedMillis >= Motion.SpawnMillis) return
    scale(lerp(0.6f, 1f, Motion.SpawnEasing.transform(elapsedMillis / Motion.SpawnMillis)))
    alpha *= min(1f, elapsedMillis / 90f)
}

private fun TilePose.land(u: Float, amount: Float) {
    val w = keyed(u, LandStops, LandWidths)
    val h = keyed(u, LandStops, LandHeights)
    scale(1f + (w - 1f) * amount, 1f + (h - 1f) * amount)
    grounded = true
}

private fun TilePose.whiten(by: Float) {
    flash = max(flash, by)
}

private fun popScale(u: Float, peak: Float): Float = when {
    u < 0.30f -> lerp(0.90f, peak, FastOutSlowInEasing.transform(u / 0.30f))
    u < 0.62f -> lerp(peak, 0.97f, FastOutSlowInEasing.transform((u - 0.30f) / 0.32f))
    else -> lerp(0.97f, 1f, FastOutSlowInEasing.transform((u - 0.62f) / 0.38f))
}

private fun keyed(u: Float, stops: FloatArray, values: FloatArray): Float {
    val next = stops.indexOfFirst { u < it }
    if (next <= 0) return values.last()
    val w = (u - stops[next - 1]) / (stops[next] - stops[next - 1])
    return lerp(values[next - 1], values[next], FastOutSlowInEasing.transform(w))
}

private fun wave(t: Float, hertz: Float): Float = sin(2f * Pi * hertz * t / 1000f)

internal fun lerp(from: Float, to: Float, fraction: Float): Float = from + (to - from) * fraction

internal const val Pi: Float = PI.toFloat()

private const val FlashMillis = 130f

private val TravelEasing: Easing = CubicBezierEasing(0.5f, 0f, 0.9f, 0.5f)
private val GravityEasing: Easing = CubicBezierEasing(0.55f, 0f, 1f, 0.8f)
private val KnockEasing: Easing = CubicBezierEasing(0.1f, 0.7f, 0.3f, 1f)

private val LandStops = floatArrayOf(0f, 0.35f, 0.68f, 1f)
private val LandWidths = floatArrayOf(1.12f, 0.96f, 1.015f, 1f)
private val LandHeights = floatArrayOf(0.84f, 1.05f, 0.985f, 1f)
