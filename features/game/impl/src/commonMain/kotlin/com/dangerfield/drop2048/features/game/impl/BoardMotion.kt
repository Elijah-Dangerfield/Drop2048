package com.dangerfield.drop2048.features.game.impl

import com.dangerfield.drop2048.libraries.cascade.Block
import com.dangerfield.drop2048.libraries.cascade.Board
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.cascade.NumberBlock
import com.dangerfield.drop2048.libraries.cascade.Pace
import com.dangerfield.drop2048.libraries.cascade.ResolutionStep
import com.dangerfield.drop2048.libraries.cascade.Transcript
import kotlin.math.abs
import kotlin.math.min

/**
 * Everything one resolution does to the board, worked out in full before the
 * first frame of it is drawn.
 *
 * Every time in here is milliseconds after the lock. Nothing is started or left
 * running: the board is drawn by asking each [TileTrack] and [BoardEffect] what
 * it looks like at one instant, so blocks that move together stay together
 * whatever the frame rate does, and a paused game is a clock that stopped.
 */
class BoardMotion internal constructor(
    val tiles: List<TileTrack>,
    val effects: List<BoardEffect>,
    private val boards: Set<Board>,
    /** The board once everything has landed, and which tile is in each cell of it. */
    val after: Board,
    internal val resting: Map<Cell, Int>,
    internal val nextId: Int,
) {
    val endMillis: Int = maxOf(
        tiles.maxOfOrNull { it.endMillis } ?: 0,
        effects.maxOfOrNull { it.at + it.millis } ?: 0,
    )

    /** Whether [board] is one this motion passes through, so it can be the one to draw it. */
    fun shows(board: Board): Boolean = board in boards

    companion object {

        /**
         * A board that is just there. Blocks [from] did not already have in the
         * same cell grow in; with no [from] the board is simply drawn.
         */
        fun still(board: Board, from: BoardMotion? = null): BoardMotion {
            var id = from?.nextId ?: 0
            val resting = mutableMapOf<Cell, Int>()
            val tiles = board.occupiedCells.map { cell ->
                val block = board.blockAt(cell)
                val kept = from?.resting?.get(cell)?.takeIf { from.after[cell] == block }
                resting[cell] = kept ?: id++
                val beats = if (from == null || kept != null) emptyList() else listOf(TileBeat.SpawnIn(0))
                TileTrack(resting.getValue(cell), block, cell, beats = beats)
            }
            return BoardMotion(tiles, emptyList(), setOf(board), board, resting, id)
        }

        /**
         * @param before the board with the dropped block already in [landed].
         * @param hard whether the player dropped it, which lands harder.
         * @param previous what was on screen, so blocks that have not moved keep
         *   their identity from one drop to the next.
         */
        fun of(
            before: Board,
            transcript: Transcript,
            landed: Cell? = null,
            hard: Boolean = false,
            previous: BoardMotion? = null,
        ): BoardMotion = MotionScript(before, landed, previous)
            .apply {
                landed?.let { land(it, hard) }
                transcript.steps.zip(Pace.schedule(transcript).at)
                    .sortedBy { (_, at) -> at }
                    .forEach { (step, at) -> play(step, at) }
            }
            .finish(framesFor(before, 0, transcript).map { it.board })
    }
}

/**
 * A [motion] being played, from [fromMillis] into it.
 *
 * @param speed above 1 for a player who asked for less motion.
 * @param nonce changes whenever the clock should start again, which a resume does.
 */
data class MotionPlay(val motion: BoardMotion, val fromMillis: Int, val speed: Float, val nonce: Int)

/** One block, from the moment it appears to the moment it is gone. */
class TileTrack(
    val id: Int,
    val block: Block,
    val start: Cell,
    val bornAt: Int = 0,
    val goneAt: Int = Forever,
    val moves: List<TileMove> = emptyList(),
    val beats: List<TileBeat> = emptyList(),
) {
    /** Whether anything ever happens to it. Most of the board never moves in a given drop. */
    val isAnimated: Boolean = bornAt > 0 || goneAt != Forever || moves.isNotEmpty() || beats.isNotEmpty()

    val endMillis: Int = maxOf(
        bornAt,
        if (goneAt == Forever) 0 else goneAt,
        moves.maxOfOrNull { it.at + it.millis } ?: 0,
        beats.maxOfOrNull { it.at + it.millis } ?: 0,
    )

    /** Resting blocks, then new ones, then moving ones, then the 2048 and the pair that makes it. */
    val layer: TileLayer = when {
        beats.any { it is TileBeat.Tremble || it is TileBeat.Pop && it.terminal } -> TileLayer.Spotlight
        moves.isNotEmpty() -> TileLayer.Moving
        bornAt > 0 -> TileLayer.New
        else -> TileLayer.Resting
    }

    companion object {
        const val Forever: Int = Int.MAX_VALUE
    }
}

enum class TileLayer { Resting, New, Moving, Spotlight }

/** A block crossing from one cell to another. */
data class TileMove(val at: Int, val millis: Int, val from: Cell, val to: Cell, val falls: Boolean)

/** Something that happens to a block's shape while it is where it is. */
sealed interface TileBeat {
    val at: Int
    val millis: Int

    data class SpawnIn(override val at: Int) : TileBeat {
        override val millis: Int get() = 180
    }

    /** A block meeting what is under it. A block gravity put there lands softer. */
    data class Land(override val at: Int, val soft: Boolean) : TileBeat {
        override val millis: Int get() = 240
    }

    /** The partner filling out just before contact. */
    data class Swell(override val at: Int) : TileBeat {
        override val millis: Int get() = SwellMillis
    }

    data class Pop(override val at: Int, val peak: Float, val terminal: Boolean) : TileBeat {
        override val millis: Int get() = if (terminal) 420 else 260
    }

    /** Pushed away by an impact next door, and back. */
    data class Nudge(override val at: Int, val dx: Int, val dy: Int) : TileBeat {
        override val millis: Int get() = 220
    }

    data class Fuse(override val at: Int) : TileBeat {
        override val millis: Int get() = FuseMillis
    }

    /** The two 1024s, before they touch. */
    data class Tremble(override val at: Int, override val millis: Int) : TileBeat

    /** Thrown outward by a bomb. */
    data class Knock(override val at: Int, val dx: Int, val dy: Int) : TileBeat {
        override val millis: Int get() = KnockMillis
    }

    /** Taken by a row bust. */
    data class Shatter(override val at: Int) : TileBeat {
        override val millis: Int get() = ShatterMillis
    }
}

/** Something drawn over or under the board that is not a block. */
sealed interface BoardEffect {
    val at: Int
    val millis: Int

    data class Ring(override val at: Int, val cell: Cell, val block: Block, val scaleTo: Float, val terminal: Boolean) :
        BoardEffect {
        override val millis: Int get() = if (terminal) 600 else 340
    }

    /** Light under a merge. From a third step on it also spills out behind the board. */
    data class Glow(override val at: Int, val cell: Cell, val block: Block, val step: Int, val terminal: Boolean) :
        BoardEffect {
        override val millis: Int get() = if (terminal) 1_100 else 520
    }

    data class Blast(override val at: Int, val cell: Cell, val arms: List<Cell>) : BoardEffect {
        override val millis: Int get() = 420
    }

    data class Beam(override val at: Int, val cell: Cell) : BoardEffect {
        override val millis: Int get() = 420
    }

    /** The rest of the board going dark around the two 1024s. */
    data class Dim(override val at: Int, val hold: Int) : BoardEffect {
        override val millis: Int get() = hold + hold * 35 / 100
    }

    /** [strength] is in points at the board's design width. */
    data class Shake(override val at: Int, val strength: Float, override val millis: Int = 260) : BoardEffect

    data class Particles(override val at: Int, val block: Block, val items: List<Particle>) : BoardEffect {
        override val millis: Int = items.maxOf { it.millis }
    }
}

/** Positions and sizes are in cells, velocities in cells a second, spin in radians a second. */
class Particle(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val size: Float,
    val spin: Float,
    val millis: Int,
)

private fun Board.blockAt(cell: Cell): Block = requireNotNull(this[cell])

private const val TravelMillis = 100
private const val TerminalTravelMillis = 160
private const val DependentTravelMillis = 80
private const val SwellMillis = 70
private const val FuseMillis = 250
private const val KnockMillis = 200
private const val ShatterMillis = 160
private const val ShatterStaggerMillis = 45

/** The deepest step anything still grows with. */
private const val LoudestStep = 9

/** Builds a [BoardMotion] one step at a time, keeping track of which block is where. */
private class MotionScript(before: Board, landed: Cell?, previous: BoardMotion?) {

    private class Draft(val id: Int, val block: Block, val start: Cell, val bornAt: Int) {
        var goneAt = TileTrack.Forever
        val moves = mutableListOf<TileMove>()
        val beats = mutableListOf<TileBeat>()

        fun build() = TileTrack(id, block, start, bornAt, goneAt, moves.toList(), beats.toList())
    }

    private val first = before
    private var nextId = previous?.nextId ?: 0
    private val drafts = mutableListOf<Draft>()
    private val grid = mutableMapOf<Cell, Draft>()
    private val effects = mutableListOf<BoardEffect>()
    private val madeAt = mutableMapOf<Cell, Int>()

    init {
        before.occupiedCells.forEach { cell ->
            val block = before.blockAt(cell)
            val kept = previous?.resting?.get(cell)?.takeIf { cell != landed && previous.after[cell] == block }
            add(kept ?: nextId++, block, cell, bornAt = 0)
        }
    }

    private fun add(id: Int, block: Block, cell: Cell, bornAt: Int): Draft =
        Draft(id, block, cell, bornAt).also {
            drafts += it
            grid[cell] = it
        }

    fun land(cell: Cell, hard: Boolean) {
        val tile = grid[cell] ?: return
        tile.beats += TileBeat.Land(at = 0, soft = false)
        nudgeAround(cell, at = 0)
        effects += BoardEffect.Shake(0, if (hard) 3f else 1.2f)
        if (hard) effects += BoardEffect.Particles(0, tile.block, Sparks(cell, seed = 0).dust())
    }

    fun play(step: ResolutionStep, at: Int) {
        when (step) {
            is ResolutionStep.Merge -> merge(step, at)
            is ResolutionStep.Detonation -> detonate(step, at)
            is ResolutionStep.Burst -> burst(step, at)
            is ResolutionStep.Gravity -> settle(step, at)
            is ResolutionStep.HardDropBonus,
            is ResolutionStep.Survival,
            is ResolutionStep.LevelUp,
            is ResolutionStep.BoardCleared,
            -> Unit
        }
    }

    private fun merge(step: ResolutionStep.Merge, at: Int) {
        val moving = grid.remove(step.initiator) ?: return
        val waiting = grid.remove(step.partner) ?: return
        val terminal = step.result.isTerminal
        val loudness = min(step.step, LoudestStep)

        if (terminal) {
            val hold = min(Pace.TerminalHoldMillis, at)
            val tremble = TileBeat.Tremble(at - hold, hold)
            moving.beats += tremble
            waiting.beats += tremble
            effects += BoardEffect.Dim(at - hold, hold)
        }
        val travel = when {
            terminal -> TerminalTravelMillis
            (madeAt[step.initiator] ?: 0) > at - TravelMillis -> DependentTravelMillis
            else -> TravelMillis
        }
        moving.moves += TileMove(at - travel, travel, step.initiator, step.partner, falls = false)
        waiting.beats += TileBeat.Swell(at - SwellMillis)
        moving.goneAt = at
        waiting.goneAt = at

        val block = NumberBlock(step.result)
        val peak = if (terminal) 1.42f else 1.16f + 0.02f * loudness
        add(nextId++, block, step.into, bornAt = at).beats += TileBeat.Pop(at, peak, terminal)
        madeAt[step.into] = at
        nudgeAround(step.into, at)

        val ringTo = if (terminal) 3.2f else 1.7f + 0.08f * loudness
        effects += BoardEffect.Glow(at, step.into, block, step.step, terminal)
        effects += BoardEffect.Ring(at, step.into, block, ringTo, terminal)
        effects += BoardEffect.Shake(at, if (terminal) 5f else 0.8f + 0.35f * loudness)
        effects += BoardEffect.Particles(at, block, Sparks(step.into, seed = at).merge(loudness, terminal))
    }

    private fun detonate(step: ResolutionStep.Detonation, at: Int) {
        val bomb = grid.remove(step.bomb) ?: return
        bomb.beats += TileBeat.Fuse(at - FuseMillis)
        bomb.goneAt = at
        step.destroyed.forEach { cell ->
            val hit = grid.remove(cell) ?: return@forEach
            hit.beats += TileBeat.Knock(at, dx = cell.col - step.bomb.col, dy = cell.row - step.bomb.row)
            hit.goneAt = at + KnockMillis
            effects += BoardEffect.Particles(at, hit.block, Sparks(cell, seed = at).knocked())
        }
        effects += BoardEffect.Blast(at, step.bomb, step.destroyed)
        effects += BoardEffect.Particles(at, bomb.block, Sparks(step.bomb, seed = at).bomb())
        effects += BoardEffect.Shake(at, 7f, 460)
    }

    private fun burst(step: ResolutionStep.Burst, at: Int) {
        val centre = step.cleared.firstOrNull { (grid[it]?.block as? NumberBlock)?.value?.isTerminal == true }
            ?: step.cleared.first()
        effects += BoardEffect.Beam(at, centre)
        effects += BoardEffect.Shake(at, 11f, 620)
        step.cleared.forEach { cell ->
            val tile = grid.remove(cell) ?: return@forEach
            val turn = at + ShatterStaggerMillis * abs(cell.col - centre.col)
            tile.beats += TileBeat.Shatter(turn)
            tile.goneAt = turn + ShatterMillis
            effects += BoardEffect.Particles(turn, tile.block, Sparks(cell, seed = at).burst())
        }
    }

    private fun settle(step: ResolutionStep.Gravity, at: Int) {
        val lifted = step.moves.mapNotNull { move -> grid.remove(move.from)?.let { move to it } }
        lifted.forEach { (move, tile) ->
            val millis = Pace.fallMillis(move.to.row - move.from.row)
            tile.moves += TileMove(at, millis, move.from, move.to, falls = true)
            tile.beats += TileBeat.Land(at + millis, soft = true)
            grid[move.to] = tile
        }
        val landed = lifted.maxOfOrNull { (_, tile) -> tile.moves.last().let { it.at + it.millis } } ?: return
        effects += BoardEffect.Shake(landed, 1f + 0.25f * lifted.size, 220)
    }

    private fun nudgeAround(cell: Cell, at: Int) {
        listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0).forEach { (dx, dy) ->
            grid[Cell(cell.col + dx, cell.row + dy)]?.let { it.beats += TileBeat.Nudge(at, dx, dy) }
        }
    }

    fun finish(boards: List<Board>): BoardMotion = BoardMotion(
        tiles = drafts.map { it.build() },
        effects = effects.sortedBy { it.at },
        boards = boards.toSet() + first,
        after = boards.lastOrNull() ?: first,
        resting = grid.mapValues { it.value.id },
        nextId = nextId,
    )
}
