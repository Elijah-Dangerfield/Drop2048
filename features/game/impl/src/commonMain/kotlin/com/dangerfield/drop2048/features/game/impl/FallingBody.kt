package com.dangerfield.drop2048.features.game.impl

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.ui.system.Motion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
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
 *
 * Sideways it has two ways of moving. A button press slides it one column in
 * [Motion.StepSideMillis]. A finger on the board carries it: the block is drawn
 * where the finger is, between columns, and the engine is asked for the nearest
 * column as the finger crosses into it. Whatever distance is left when the finger
 * lifts, or when something else moves where the block should be, closes at
 * [SettleCellsPerMilli].
 */
@Stable
internal class FallingBody(private val calm: Boolean) {

    private class Slide(val from: Float, val to: Float) {
        var elapsed = 0f
        val progress: Float get() = min(1f, elapsed / Motion.StepSideMillis)
        val value: Float get() = lerp(from, to, Motion.StepSideEasing.transform(progress))
    }

    /** A finger on the board: where it took hold, the column the block was in then, and where it is now. */
    private class Hold(var grabbedAt: Float, var column: Int, private val cellWidth: Float) {
        var at = grabbedAt
        val want: Float get() = column + (at - grabbedAt) / cellWidth

        fun anchor(column: Int) {
            grabbedAt = at
            this.column = column
        }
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

    private var hold: Hold? = null

    /** Where [x] is heading while no button slide is running: the finger, or the engine's column. */
    private var goal = 0f

    /** How far [x] still is from [goal]. It only ever closes. */
    private var slack = 0f
    private var pace = SettleCellsPerMilli
    private var asked = 0

    var launch: Launch = Launch(0f, 0, 0)
        private set

    val isMoving: Boolean
        get() {
            val current = aim ?: return false
            return current.fallMillis != null || current.dropping || side != null || climb != null ||
                isCarried || age < Motion.SpawnMillis
        }

    /** Whether a finger has the block, or it is still closing on where one left it. */
    private val isCarried: Boolean get() = hold != null || slack != 0f

    fun leave() {
        aim = null
    }

    /** A finger has come down at [fingerX], on a board whose cells are [cellWidth] wide. */
    fun grab(fingerX: Float, cellWidth: Float) {
        val current = aim
        val col = current?.cell?.col ?: 0
        hold = Hold(fingerX, col, cellWidth)
        asked = col
        if (side != null) {
            side = null
            goal = x
        }
        if (current != null) seek(current)
    }

    /**
     * The finger has moved to [fingerX]. Returns the column to ask the engine for,
     * or null when it is the one already asked for.
     */
    fun dragTo(fingerX: Float): Int? {
        val held = hold ?: return null
        held.at = fingerX
        val current = aim?.takeUnless { it.dropping } ?: return null
        track(current)
        frame.intValue++
        val target = fingered(current, held).roundToInt()
        if (target == asked) return null
        asked = target
        return target
    }

    fun release() {
        hold = null
        aim?.let { if (side == null) seek(it) }
        frame.intValue++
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
        if (arrived) {
            hold?.anchor(next.cell.col)
            asked = next.cell.col
        }
        val carried = isCarried
        if (next.dropping) {
            val starts = arrived || !last.dropping
            if (starts) {
                launch = Launch(from = y, to = next.cell.row, col = next.cell.col)
                dropElapsed = 0f
            }
            if (side == null) {
                seek(next)
                pace = max(pace, abs(slack) / HardDrop.LiftMillis)
            }
            frame.intValue++
            return starts
        }
        when {
            !animate -> track(next)
            carried -> seek(next)
            !arrived && last.cell.col != next.cell.col -> side = Slide(x, next.cell.col.toFloat())
        }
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
        goal = x
        slack = 0f
    }

    /** Where the finger is, in columns, as far as the engine will take the block. */
    private fun fingered(current: Aim, held: Hold): Float {
        val reach = current.lanes.reach(current.cell.col)
        return held.want.coerceIn(reach.first.toFloat(), reach.last.toFloat())
    }

    /**
     * Under the finger while one is down. Its own column otherwise, and also once
     * it has nowhere left to fall: it is about to lock, and a block that locks
     * between two columns jumps into one.
     */
    private fun wanted(current: Aim): Float {
        val held = hold
        if (held == null || current.dropping || current.room == 0) return current.cell.col.toFloat()
        return fingered(current, held)
    }

    /** As near to [wanted] as the block can be drawn at the height it is at now. */
    private fun within(current: Aim): Float {
        val clear = current.lanes.clear(current.cell.col, y)
        return wanted(current).coerceIn(clear.first.toFloat(), clear.last.toFloat())
    }

    /** The finger moved, so the block moves with it by the same amount. */
    private fun track(current: Aim) {
        val next = within(current)
        val moved = next - goal
        val closing = if (slack > 0f) max(0f, moved) else min(0f, moved)
        slack = if (abs(closing) >= abs(slack)) 0f else slack - closing
        goal = next
        x = goal + slack
    }

    /** Something other than the finger moved where the block should be, so it stays put and closes the distance. */
    private fun seek(current: Aim) {
        val next = within(current)
        if (next == goal) return
        goal = next
        slack = x - goal
        pace = max(SettleCellsPerMilli, abs(slack) / SettleLongestMillis)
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
        val slide = side
        val carried = slide == null && isCarried
        if (slide != null) {
            slide.elapsed += millis
            x = slide.value
            if (slide.progress >= 1f) {
                side = null
                goal = x
            }
        } else if (carried) {
            seek(current)
            slack = if (slack > 0f) max(0f, slack - pace * millis) else min(0f, slack + pace * millis)
            x = goal + slack
        }
        if (current.dropping) {
            dropElapsed += millis
            y = HardDrop.rowAt(launch, dropElapsed)
        } else {
            fall(current, millis, carried)
        }
        frame.intValue++
    }

    /**
     * A block that is carried is held above every column it is over or on its way
     * across, and lifted there first if it had already sunk past one. A button
     * slide is left alone, since it and the climb beside it take the same time.
     */
    private fun fall(current: Aim, millis: Float, carried: Boolean) {
        val limit = if (carried) current.lanes.floorBetween(x, wanted(current)).toFloat() else Float.MAX_VALUE
        if (y > limit) {
            climb = null
            y = max(limit, y - LiftRowsPerMilli * millis)
            return
        }
        climb?.let {
            it.elapsed += millis
            y = it.value
            if (it.progress >= 1f) climb = null
        }
        if (climb == null && y < floor) y = min(min(floor, limit), y + speed * millis)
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

    companion object {
        /** One speed whatever the distance, so a short settle and a long one look like the same movement. */
        const val SettleCellsPerMilli = 1f / 120f

        /** Unless that would take longer than this. Then it is the time that holds. */
        const val SettleLongestMillis = 140f

        private const val LiftRowsPerMilli = 1f / 60f
        private const val LeanDegrees = 5f
        private const val LateTickRows = 0.25f
        private const val Epsilon = 0.001f
    }
}
