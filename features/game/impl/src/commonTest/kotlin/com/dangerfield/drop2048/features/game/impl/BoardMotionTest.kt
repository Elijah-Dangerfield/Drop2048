package com.dangerfield.drop2048.features.game.impl

import com.dangerfield.drop2048.libraries.cascade.Block
import com.dangerfield.drop2048.libraries.cascade.BlockValue
import com.dangerfield.drop2048.libraries.cascade.Board
import com.dangerfield.drop2048.libraries.cascade.Cascade
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.cascade.Direction
import com.dangerfield.drop2048.libraries.cascade.EngineConfig
import com.dangerfield.drop2048.libraries.cascade.FallingBlock
import com.dangerfield.drop2048.libraries.cascade.GameState
import com.dangerfield.drop2048.libraries.cascade.Input
import com.dangerfield.drop2048.libraries.cascade.NumberBlock
import com.dangerfield.drop2048.libraries.cascade.Rng
import com.dangerfield.drop2048.libraries.cascade.Special
import com.dangerfield.drop2048.libraries.cascade.SpecialBlock
import com.dangerfield.drop2048.libraries.cascade.Transcript
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the player sees has to end where the engine did, and never jump on the way. */
class BoardMotionTest {

    private val pose = TilePose()

    @Test
    fun everyResolution_endsOnTheEnginesBoard() = randomDrops { drop ->
        val drawn = mutableMapOf<Cell, Block>()
        drop.motion.tiles.forEach { track ->
            track.poseAt(drop.motion.endMillis.toFloat(), pose)
            if (pose.alpha == 0f) return@forEach
            assertEquals(1f, pose.scaleX, 0.001f)
            assertEquals(0f, pose.flash)
            val cell = Cell(pose.x.toInt(), pose.y.toInt())
            assertEquals(cell.col.toFloat(), pose.x)
            assertEquals(cell.row.toFloat(), pose.y)
            assertTrue(drawn.put(cell, track.block) == null, "two blocks drawn in $cell")
        }

        assertEquals(drop.after.occupiedCells.associateWith { drop.after[it] }, drawn)
        assertTrue(drop.motion.shows(drop.after))
    }

    /** At 60 frames a second, the fastest thing on the board is a fall of the whole well. */
    @Test
    fun noBlockEverJumps() = randomDrops { drop ->
        drop.motion.tiles.filter { it.isAnimated }.forEach { track ->
            var last: Pair<Float, Float>? = null
            for (frame in 0..drop.motion.endMillis / FrameMillis) {
                track.poseAt((frame * FrameMillis).toFloat(), pose)
                if (pose.alpha == 0f) {
                    last = null
                    continue
                }
                last?.let { (x, y) ->
                    assertTrue(abs(pose.x - x) < 0.5f && abs(pose.y - y) < 0.7f, "jumped at frame $frame")
                }
                last = pose.x to pose.y
            }
        }
    }

    @Test
    fun aBlockThatDidNotMove_keepsItsIdentityIntoTheNextDrop() {
        val first = drop(boardOf("2 . . . 16", 5, 8), NumberBlock(BlockValue.V4), col = 2)
        val second = drop(first.after, NumberBlock(BlockValue.V8), col = 3, previous = first.motion)

        val before = first.motion.tiles.associate { it.start to it.id }
        val after = second.motion.tiles.associate { it.start to it.id }
        assertEquals(before[Cell(0, 7)], after[Cell(0, 7)])
        assertEquals(before[Cell(4, 7)], after[Cell(4, 7)])
        assertFalse(after[Cell(3, 7)] in before.values)
    }

    @Test
    fun aMergingBlock_reachesItsPartnerAsTheNewOneAppears() {
        val drop = drop(boardOf(". . 4 . .", 5, 8), NumberBlock(BlockValue.V4), col = 2)
        val made = drop.motion.tiles.single { it.bornAt > 0 }
        val moving = drop.motion.tiles.single { it.moves.isNotEmpty() }

        moving.poseAt(made.bornAt - 0.01f, pose)
        assertEquals(made.start.row.toFloat(), pose.y, 0.01f)
        assertEquals(moving.goneAt, made.bornAt)
        assertEquals(NumberBlock(BlockValue.V8), made.block)
    }

    @Test
    fun aBoardThatArrivesByOtherMeans_onlyGrowsTheNewBlocks() {
        val here = BoardMotion.still(boardOf("2 4 . . .", 5, 8))
        val next = BoardMotion.still(boardOf("2 4 8 . .", 5, 8), from = here)

        assertTrue(here.tiles.none { it.isAnimated })
        assertEquals(listOf(Cell(2, 7)), next.tiles.filter { it.isAnimated }.map { it.start })
    }

    private class Drop(val motion: BoardMotion, val after: Board)

    private fun drop(before: Board, block: Block, col: Int, previous: BoardMotion? = null): Drop {
        val row = before.landingRow(col)
        val landed = Cell(col, row)
        val transition = Cascade.apply(
            GameState(
                config = EngineConfig.Default,
                board = before,
                falling = FallingBlock(block, landed, Direction.LEFT),
                rng = Rng(col.toLong()),
                drawsMade = EngineConfig.DEFAULT_SUPPRESSED_DRAWS,
            ),
            Input.Lock,
        )
        val placed = before.with(landed, block)
        val transcript: Transcript = transition.transcript
        return Drop(BoardMotion.of(placed, transcript, landed, hard = true, previous), transition.state.board)
    }

    private fun Board.landingRow(col: Int): Int = (0 until rows).last { isEmpty(Cell(col, it)) }

    private fun randomDrops(check: (Drop) -> Unit) {
        repeat(Games) { seed ->
            val random = Random(seed)
            var board = boardOf("", 5, 8)
            var previous: BoardMotion? = null
            repeat(DropsPerGame) {
                val open = (0 until board.cols).filter { board.isEmpty(Cell(it, 1)) }
                if (open.isEmpty()) return@repeat
                val drop = drop(board, random.block(), open.random(random), previous)
                check(drop)
                board = drop.after
                previous = drop.motion
            }
        }
    }

    private fun Random.block(): Block = when (nextInt(12)) {
        0 -> SpecialBlock(Special.BOMB)
        1 -> SpecialBlock(Special.WILDCARD)
        2 -> NumberBlock(BlockValue.V1024)
        else -> NumberBlock(BlockValue.entries[nextInt(5)])
    }

    private companion object {
        const val Games = 40
        const val DropsPerGame = 60
        const val FrameMillis = 16
    }
}
