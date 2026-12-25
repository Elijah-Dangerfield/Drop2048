package com.dangerfield.drop2048.features.game.impl

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalInspectionMode
import com.dangerfield.drop2048.libraries.cascade.Block
import com.dangerfield.drop2048.libraries.cascade.Board
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.cascade.Direction
import com.dangerfield.drop2048.libraries.ui.system.LocalReduceMotion
import kotlinx.coroutines.flow.first
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The one clock the board is drawn from.
 *
 * Every moving thing on the board advances in the same frame callback by the same
 * amount. Separate animations each start on whichever frame they were launched
 * from, and on a board where a block's landing sets off three others that shows
 * as a stutter nobody can point at.
 */
@Stable
internal class BoardStage(val calm: Boolean, private val still: Boolean) {

    /** Resolutions with something left to draw. The last drop's sparks can still be in the air. */
    val performances = mutableStateListOf<Performance>()

    val falling = FallingBody(calm)

    val streaks = mutableStateListOf<Streak>()

    private var awake by mutableStateOf(false)

    fun perform(performance: Performance) {
        if (still || performance.isOver || performance in performances) return
        performances += performance
        awake = true
    }

    fun steer(state: GameUiState) {
        val block = state.falling
        if (block == null) {
            falling.leave()
            return
        }
        val aim = Aim(
            drop = state.dropIndex,
            cell = block.cell,
            lanes = state.board.lanes(block.cell.row, state.tutorial?.columns),
            fallMillis = state.fallMillis.takeUnless { still },
            dropping = state.hardDropping,
        )
        val launched = falling.follow(aim, animate = !still)
        if (launched && !calm && !still) streaks += Streak(block.block, falling.launch)
        if (falling.isMoving) awake = true
    }

    fun grab(fingerX: Float, cellWidth: Float) {
        falling.grab(fingerX, cellWidth)
        awake = true
    }

    /** Returns the column to send the engine, when the finger has crossed into a new one. */
    fun dragTo(fingerX: Float): Int? {
        awake = true
        return falling.dragTo(fingerX)
    }

    fun release() {
        falling.release()
        awake = true
    }

    suspend fun run() {
        if (still) return
        while (true) {
            snapshotFlow { awake }.first { it }
            var last = withFrameNanos { it }
            val step = { now: Long ->
                advance(((now - last) / NanosPerMilli).coerceAtMost(LongestFrameMillis))
                last = now
            }
            while (awake) {
                if (performances.isEmpty() && streaks.isEmpty()) {
                    withInfiniteAnimationFrameNanos(step)
                } else {
                    withFrameNanos(step)
                }
            }
        }
    }

    private fun advance(millis: Float) {
        performances.forEach { it.advance(millis) }
        performances.removeAll { it.isOver }
        streaks.forEach { it.advance(millis) }
        streaks.removeAll { it.isOver }
        falling.advance(millis)
        awake = performances.isNotEmpty() || streaks.isNotEmpty() || falling.isMoving
    }

    private companion object {
        const val NanosPerMilli = 1_000_000f

        /** A hitch longer than this is the app coming back, not a slow frame. */
        const val LongestFrameMillis = 250f
    }
}

/** A [MotionPlay] and how far into it the board has got. */
@Stable
internal class Performance(val motion: BoardMotion, from: Float, private val speed: Float = 1f) {
    var time: Float by mutableFloatStateOf(from)
        private set

    val isOver: Boolean get() = time >= motion.endMillis

    fun advance(millis: Float) {
        time += millis * speed
    }
}

/** Where the falling block is and what is under it, as the last published state had it. */
internal data class Aim(
    val drop: Int,
    val cell: Cell,
    val lanes: Lanes,
    val fallMillis: Int?,
    val dropping: Boolean,
) {
    val room: Int get() = lanes.rooms[cell.col].coerceAtLeast(0)
}

/**
 * The space around the falling block: how many empty cells are under [row] in
 * each column, or [Shut] where the engine would refuse the block, and the columns
 * a guided drop keeps it to.
 *
 * A block drawn between two columns is over both, so the questions here are
 * asked of a position and not of a cell.
 */
internal data class Lanes(val row: Int, val rooms: List<Int>, val allowed: IntRange) {

    /** The columns the engine will take the block to from [col], one step at a time. */
    fun reach(col: Int): IntRange = around(col) { rooms[it] != Shut }

    /** The columns around [col] that are empty as far down as a block drawn at [y] reaches. */
    fun clear(col: Int, y: Float): IntRange {
        val bottom = ceil(y - Edge).toInt()
        return around(col) { floorOf(it) >= bottom }
    }

    /** The lowest row a block can be drawn in anywhere from [from] to [to] without overlapping a placed one. */
    fun floorBetween(from: Float, to: Float): Int {
        val first = floor(min(from, to) + Edge).toInt().coerceIn(rooms.indices)
        val last = ceil(max(from, to) - Edge).toInt().coerceIn(rooms.indices)
        return (first..last).minOf(::floorOf)
    }

    private fun floorOf(col: Int): Int = row + rooms[col]

    private inline fun around(col: Int, open: (Int) -> Boolean): IntRange {
        var first = col
        while (first - 1 in allowed && first > 0 && open(first - 1)) first--
        var last = col
        while (last + 1 in allowed && last < rooms.lastIndex && open(last + 1)) last++
        return first..last
    }

    companion object {
        const val Shut = -1

        /** A block this close to a column line is on it. */
        private const val Edge = 0.001f
    }
}

private fun Board.lanes(row: Int, allowed: IntRange?): Lanes = Lanes(
    row = row,
    rooms = List(cols) { col -> if (isEmpty(Cell(col, row))) roomBelow(Cell(col, row)) else Lanes.Shut },
    allowed = allowed ?: (0 until cols),
)

private fun Board.roomBelow(cell: Cell): Int {
    var room = 0
    var below = cell + Direction.DOWN
    while (contains(below) && isEmpty(below)) {
        room++
        below += Direction.DOWN
    }
    return room
}

/** The path one hard drop takes, from where the block was drawn when it was let go. */
internal class Launch(val from: Float, val to: Int, val col: Int)

/** The trail a hard drop leaves down its column. */
@Stable
internal class Streak(val block: Block, val launch: Launch) {
    private var elapsed by mutableFloatStateOf(0f)

    /** 0 to 1 once the block is falling, or below 0 while it is still lifting. */
    val progress: Float get() = (elapsed - HardDrop.LiftMillis) / TrailMillis
    val reach: Float get() = HardDrop.rowAt(launch, elapsed)
    val isOver: Boolean get() = progress >= 1f

    fun advance(millis: Float) {
        elapsed += millis
    }

    private companion object {
        const val TrailMillis = 260f
    }
}

@Composable
internal fun rememberBoardStage(paused: Boolean): BoardStage {
    val still = LocalInspectionMode.current
    val calm = LocalReduceMotion.current
    val stage = remember(still, calm) { BoardStage(calm, still) }
    LaunchedEffect(stage, paused) { if (!paused) stage.run() }
    return stage
}

/**
 * The resolution that draws [state]'s board.
 *
 * Usually the one the ViewModel handed over. When the board changed some other
 * way, by a continue, a new run or the tutorial setting up its next lesson, the
 * blocks that are new simply grow in.
 */
@Composable
internal fun BoardStage.performanceOf(state: GameUiState): Performance {
    val still = LocalInspectionMode.current
    val shown = remember { Shown() }
    val play = state.motion?.takeIf { it.motion.shows(state.board) }
    val performance = if (play != null) {
        remember(play.nonce) {
            Performance(play.motion, if (still) play.motion.endMillis.toFloat() else play.fromMillis.toFloat(), play.speed)
        }
    } else {
        remember(state.board) { Performance(BoardMotion.still(state.board, from = shown.motion), from = 0f) }
    }
    SideEffect {
        shown.motion = performance.motion
        perform(performance)
        steer(state)
    }
    return performance
}

private class Shown(var motion: BoardMotion? = null)
