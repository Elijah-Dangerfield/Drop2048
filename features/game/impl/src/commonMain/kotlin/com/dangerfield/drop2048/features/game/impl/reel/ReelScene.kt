package com.dangerfield.drop2048.features.game.impl.reel

import com.dangerfield.drop2048.features.game.impl.GameAction
import com.dangerfield.drop2048.features.game.impl.StartedRun
import com.dangerfield.drop2048.libraries.cascade.Block
import com.dangerfield.drop2048.libraries.cascade.BlockValue
import com.dangerfield.drop2048.libraries.cascade.Board
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.cascade.EngineConfig
import com.dangerfield.drop2048.libraries.cascade.FallingBlock
import com.dangerfield.drop2048.libraries.cascade.GameState
import com.dangerfield.drop2048.libraries.cascade.Rng
import com.dangerfield.drop2048.libraries.cascade.SpeedCurve
import com.dangerfield.drop2048.libraries.cascade.blockOf
import com.dangerfield.drop2048.libraries.ui.components.game.ControlDirection
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One shot of the store preview: a board, the block falling onto it, and what the
 * player does.
 *
 * Every time is milliseconds from the start of the finished video, so a number
 * here can be checked against the storyboard without converting it. Nothing says
 * what happens after an input. The engine works that out as it would for a
 * player, down to the blocks that spawn next, which come from [seed].
 */
internal class ReelScene(
    val name: String,
    val startsAt: Int,
    val endsAt: Int,
    /** When the first block appears. The clock runs from here. */
    val playsAt: Int,
    private val board: String,
    private val block: Block,
    private val col: Int,
    private val score: Long,
    private val level: Int,
    private val blocksDropped: Int,
    private val seed: Long,
    val inputs: List<ReelInput>,
    val touch: ReelTouch? = null,
) {
    /** Marked as a debug run, so the game itself also refuses to record it. */
    fun run(): StartedRun {
        val board = readBoard(board)
        return StartedRun(
            state = GameState(
                config = EngineConfig.Default.copy(speed = StoryboardSpeed),
                board = board,
                falling = FallingBlock(block, Cell(col, 0)),
                score = score,
                level = level,
                blocksDropped = blocksDropped,
                drawsMade = blocksDropped + 1,
                rng = Rng(seed),
                inDanger = board.isRowOccupied(1),
            ),
            seed = seed,
            debug = true,
        )
    }

    /**
     * Plays the scene from [from] to its end. Each input is timed from the same
     * start rather than from the one before, so lateness cannot add up.
     */
    suspend fun perform(from: Int, until: Int, act: (GameAction) -> Unit, press: (ControlDirection) -> Unit) {
        coroutineScope {
            fun at(time: Int, block: () -> Unit) = launch {
                delay((time - from).toLong())
                block()
            }
            at(playsAt) { act(GameAction.Start) }
            inputs.forEach { input ->
                at(input.at) { act(input.action) }
                input.button?.let { button -> at(input.at - PressLeadMillis) { press(button) } }
            }
            at(until) { act(GameAction.Pause) }
        }
    }

    private fun readBoard(picture: String): Board {
        val rows = picture.trim().lines().map { it.trim().split(Regex("\\s+")) }
        val empty = Board.empty(EngineConfig.DEFAULT_COLS, EngineConfig.DEFAULT_ROWS)
        return rows.foldIndexed(empty) { index, board, row ->
            row.foldIndexed(board) { col, filled, points ->
                val value = points.toIntOrNull()?.let(BlockValue::ofPoints) ?: return@foldIndexed filled
                filled.with(Cell(col, empty.rows - rows.size + index), blockOf(value))
            }
        }
    }

    private companion object {
        const val PressLeadMillis = 20
    }
}

/**
 * The fall speed every time below was worked out against, which is the one 0.4.0
 * shipped with. D33 made the game faster, and at that speed these blocks reach
 * the stack before their inputs do. The scenes need retiming before the reel can
 * be recorded at the speed players now get.
 */
private val StoryboardSpeed = SpeedCurve(
    msPerRow = listOf(
        500,
        470, 440, 410,
        380, 350, 325, 300,
        270, 245, 220, 200,
        185, 170, 158, 148,
        140, 133, 127, 122,
        118,
    ),
)

/** @param button the arrow that is seen going down, or null for a drag. */
internal data class ReelInput(val at: Int, val action: GameAction, val button: ControlDirection? = null)

/** A finger on the board. Positions are in cells, and it moves straight between [points]. */
internal class ReelTouch(val points: List<Point>) {
    data class Point(val at: Int, val x: Float, val y: Float)
}

internal val ReelScenes: List<ReelScene> = listOf(
    ReelScene(
        name = "Snap",
        startsAt = 0,
        endsAt = 2_000,
        playsAt = -450,
        board = """
            .  .   4  .  .
            .  .   8  .  .
            2  8  16  2  4
            8  2  32 64 16
        """,
        block = blockOf(BlockValue.V4),
        col = 2,
        score = 6_240,
        level = 6,
        blocksDropped = 82,
        seed = 1,
        inputs = listOf(ReelInput(120, GameAction.HardDrop, ControlDirection.Down)),
    ),
    ReelScene(
        name = "Steer",
        startsAt = 2_000,
        endsAt = 8_000,
        playsAt = 2_100,
        board = """
             4   .   .   .   .
             8   .   .   .   .
            16   8   4  16  32
            32  64 128 256 512
        """,
        block = blockOf(BlockValue.V16),
        col = 1,
        score = 17_920,
        level = 9,
        blocksDropped = 126,
        seed = 29,
        inputs = listOf(
            ReelInput(2_480, GameAction.MoveRight, ControlDirection.Right),
            ReelInput(2_860, GameAction.MoveRight, ControlDirection.Right),
            ReelInput(3_370, GameAction.HardDrop, ControlDirection.Down),
            ReelInput(4_500, GameAction.MoveLeft),
            ReelInput(4_560, GameAction.MoveLeft),
            ReelInput(4_620, GameAction.MoveLeft),
            ReelInput(4_690, GameAction.MoveLeft),
            ReelInput(4_870, GameAction.HardDrop),
            ReelInput(7_700, GameAction.MoveRight, ControlDirection.Right),
        ),
        touch = ReelTouch(
            listOf(
                ReelTouch.Point(4_400, 4f, 5.3f),
                ReelTouch.Point(4_500, 3.5f, 5.35f),
                ReelTouch.Point(4_560, 2.5f, 5.35f),
                ReelTouch.Point(4_620, 1.5f, 5.35f),
                ReelTouch.Point(4_690, 0.5f, 5.35f),
                ReelTouch.Point(4_780, 0f, 5.35f),
                ReelTouch.Point(4_870, 0f, 6.45f),
            ),
        ),
    ),
    ReelScene(
        name = "Escape",
        startsAt = 8_000,
        endsAt = 14_000,
        playsAt = 8_230,
        board = """
            16   8   .   .   .
             8   4   8   .   8
            32   8  64   .  16
             8  16   8  64   8
            16  32  64 128  16
             8   4 128  64  32
        """,
        block = blockOf(BlockValue.V4),
        col = 0,
        score = 31_480,
        level = 12,
        blocksDropped = 171,
        seed = 412,
        inputs = listOf(
            ReelInput(9_020, GameAction.MoveRight),
            ReelInput(9_240, GameAction.MoveRight),
            ReelInput(9_620, GameAction.HardDrop),
        ),
        touch = ReelTouch(
            listOf(
                ReelTouch.Point(8_930, 1f, 5.8f),
                ReelTouch.Point(9_020, 1.5f, 5.85f),
                ReelTouch.Point(9_240, 2.5f, 5.85f),
                ReelTouch.Point(9_330, 3f, 5.85f),
                ReelTouch.Point(9_530, 3f, 5.85f),
                ReelTouch.Point(9_620, 3f, 6.95f),
            ),
        ),
    ),
    ReelScene(
        name = "Payoff",
        startsAt = 14_000,
        endsAt = 20_000,
        playsAt = 14_070,
        board = """
              .  32   .   .   64
            128 256  64   8  128
             64 128   8  16  256
             32  64  16   8  512
             64   8  64  32 1024
             32  64 256   8   32
        """,
        block = blockOf(BlockValue.V64),
        col = 2,
        score = 78_360,
        level = 17,
        blocksDropped = 247,
        seed = 6,
        inputs = listOf(
            ReelInput(14_130, GameAction.MoveRight),
            ReelInput(14_195, GameAction.MoveRight),
        ),
        touch = ReelTouch(
            listOf(
                ReelTouch.Point(14_070, 2f, 5.8f),
                ReelTouch.Point(14_130, 2.5f, 5.85f),
                ReelTouch.Point(14_195, 3.5f, 5.85f),
                ReelTouch.Point(14_285, 4f, 5.85f),
                ReelTouch.Point(14_480, 4f, 5.85f),
            ),
        ),
    ),
)
