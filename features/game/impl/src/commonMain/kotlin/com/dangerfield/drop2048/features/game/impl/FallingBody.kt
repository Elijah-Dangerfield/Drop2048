package com.dangerfield.drop2048.features.game.impl

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.ui.system.Motion
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A hard drop's height over time: a small lift, then the fall. */
internal object HardDrop {
    const val LiftMillis: Float = Motion.HardDropLiftMillis.toFloat()
    private const val LiftRows = -0.08f
    private val LiftEasing: Easing = CubicBezierEasing(0.2f, 0f, 0.4f, 1f)
    private val FallEasing: Easing = CubicBezierEasing(0.55f, 0f, 1f, 0.7f)

    fun rowAt(launch: Launch, elapsed: Float): Float {
        if (elapsed < LiftMillis) return launch.from + LiftRows * LiftEasing.transform(elapsed / LiftMillis)
        val u = min(1f, (elapsed - LiftMillis) / Motion.HardDropFallMillis)
        return lerp(launch.from + LiftRows, launch.to.toFloat(), FallEasing.transform(u))
    }
}

/**
 * The block the player is steering, drawn between the cells the engine puts it in.
 *
 * The engine moves it a whole row at each tick. In between, it is drawn already
 * on its way to the next row, at the speed that gets it there as the next tick
 * does, and only when that row is empty. So the fall is one continuous movement
 * and the block is never shown somewhere the engine cannot take it.
 */
@Stable
internal class FallingBody(private val calm: Boolean) {

    private class Slide(val from: Float, val to: Float) {
        var elapsed = 0f
        val progress: Float get() = min(1f, elapsed / Motion.StepSideMillis)
        val value: Float get() = lerp(from, to, Motion.StepSideEasing.transform(progress))
    }

    /** Bumped once a frame. Reading it is what makes a layer follow the block. */
    private val frame = mutableIntStateOf(0)
    private val pose = TilePose()

    private var aim: Aim? = null
    private var x = 0f
    private var y = 0f
    private var age = 0f
    private var side: Slide? = null
    private var climb: Slide? = null
    private var untilTick = 0f
    private var speed = 0f
    private var floor = 0f
    private var dropElapsed = 0f

    var launch: Launch = Launch(0f, 0, 0)
        private set

    val isMoving: Boolean
        get() {
            val current = aim ?: return false
            return current.fallMillis != null || current.dropping || side != null || climb != null ||
                age < Motion.SpawnMillis
        }

    fun leave() {
        aim = null
    }

    /** Takes the latest state. Returns whether it just started a hard drop. */
    fun follow(next: Aim, animate: Boolean): Boolean {
        val last = aim
        if (next == last) return false
        aim = next
        val arrived = last == null || last.drop != next.drop
        if (arrived || !animate) {
            settleAt(next, age = if (animate) 0f else Motion.SpawnMillis.toFloat())
        }
        if (next.dropping) {
            val starts = arrived || !last.dropping
            if (starts) {
                launch = Launch(from = y, to = next.cell.row, col = next.cell.col)
                dropElapsed = 0f
            }
            frame.intValue++
            return starts
        }
        if (!arrived && last.cell.col != next.cell.col) side = Slide(x, next.cell.col.toFloat())
        if (arrived || last.cell.row != next.cell.row || last.fallMillis != next.fallMillis) {
            untilTick = next.fallMillis?.toFloat() ?: 0f
        }
        glideTowards(next)
        frame.intValue++
        return false
    }

    private fun settleAt(next: Aim, age: Float) {
        x = next.cell.col.toFloat()
        y = next.cell.row.toFloat()
        this.age = age
        side = null
        climb = null
        speed = 0f
        floor = y
    }

    private fun glideTowards(next: Aim) {
        val row = next.cell.row.toFloat()
        val rows = if (next.fallMillis == null) 0 else min(1, next.room)
        val goal = row + rows
        climb = null
        speed = 0f
        floor = goal
        when {
            goal < y - Epsilon -> climb = Slide(y, goal)
            goal > y -> {
                speed = (goal - y) / max(untilTick, Motion.StepSideMillis.toFloat())
                // A tick is always a little late. Carrying on at the same speed until
                // it comes is what stops the fall pausing for a frame on every row.
                if (next.room > 1) floor = goal + LateTickRows
            }
        }
    }

    fun advance(millis: Float) {
        val current = aim ?: return
        age += millis
        untilTick -= millis
        side?.let {
            it.elapsed += millis
            x = it.value
            if (it.progress >= 1f) side = null
        }
        if (current.dropping) {
            dropElapsed += millis
            y = HardDrop.rowAt(launch, dropElapsed)
        } else {
            climb?.let {
                it.elapsed += millis
                y = it.value
                if (it.progress >= 1f) climb = null
            }
            if (climb == null && y < floor) y = min(floor, y + speed * millis)
        }
        frame.intValue++
    }

    /** What to draw. Call it from a layer or a draw block, never from composition. */
    fun pose(): TilePose {
        frame.intValue
        pose.reset(x, y)
        pose.spawnIn(age)
        if (calm) return pose
        side?.let { step ->
            val w = sin(Pi * step.progress)
            pose.degrees = LeanDegrees * w * (if (step.to > step.from) 1f else -1f)
            pose.scale(1f + 0.06f * w, 1f - 0.04f * w)
        }
        if (aim?.dropping == true) pose.stretch(dropElapsed)
        return pose
    }

    /** How visible the landing outline is: gone once the block is on top of it, or on its way there. */
    fun ghostAlpha(landing: Cell, isLanding: Boolean): Float {
        frame.intValue
        val current = aim ?: return 1f
        val leaving = if (current.dropping) ((dropElapsed - HardDrop.LiftMillis) / 100f).coerceIn(0f, 1f) else 0f
        val near = if (isLanding) ((landing.row - y - 0.15f) / 0.5f).coerceIn(0f, 1f) else 1f
        return (1f - leaving) * near
    }

    private fun TilePose.stretch(elapsed: Float) {
        if (elapsed < HardDrop.LiftMillis) {
            val w = elapsed / HardDrop.LiftMillis
            scale(1f + 0.05f * w, 1f - 0.07f * w)
        } else {
            val w = sin(Pi / 2f * min(1f, (elapsed - HardDrop.LiftMillis) / 60f))
            scale(1f - 0.08f * w, 1f + 0.16f * w)
        }
    }

    private companion object {
        const val LeanDegrees = 5f
        const val LateTickRows = 0.25f
        const val Epsilon = 0.001f
    }
}
