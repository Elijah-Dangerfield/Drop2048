package com.dangerfield.drop2048.libraries.cascade

import kotlinx.serialization.Serializable

/**
 * Every tunable number the engine reads, in one value.
 *
 * These are exactly the keys SPEC 10 marks remote-configurable — the spawn
 * table, the cap divisor, the speed curve, the special rates, `board.rows` and
 * `level.blocksPerLevel`. They are carried **inside** [GameState] rather than
 * passed alongside it, because a replayed seed only reproduces a run if the
 * numbers it was played under travel with it. A run recorded under one spawn
 * table and replayed under another is a different run, and a bug report that
 * silently changes shape when a remote value moves is worse than no bug report.
 *
 * The merge priority order, the resolution algorithm, the burst rule and the
 * scoring formulas are deliberately *not* here. SPEC 10 forbids changing them
 * mid-flight because doing so invalidates every high score on the board.
 */
@Serializable
data class EngineConfig(
    val cols: Int = DEFAULT_COLS,
    val rows: Int = DEFAULT_ROWS,
    val blocksPerLevel: Int = DEFAULT_BLOCKS_PER_LEVEL,
    val spawnCapDivisor: Int = DEFAULT_CAP_DIVISOR,
    val spawnCapFloor: Int = DEFAULT_CAP_FLOOR,
    val specialSuppressedDraws: Int = DEFAULT_SUPPRESSED_DRAWS,
    val continueRowsCleared: Int = DEFAULT_CONTINUE_ROWS,
    val cascadeStepCap: Int = DEFAULT_STEP_CAP,
    val cascadeMultiplierCap: Int = DEFAULT_MULTIPLIER_CAP,
    val spawnTable: SpawnTable = SpawnTable.Default,
    val specialRates: List<SpecialRate> = SpecialRate.Default,
    val speed: SpeedCurve = SpeedCurve.Default,
    val scoring: Scoring = Scoring(),
) {
    init {
        require(blocksPerLevel > 0) { "blocksPerLevel must be positive" }
        require(spawnCapDivisor > 0) { "spawnCapDivisor must be positive" }
        require(cascadeStepCap > 0) { "cascadeStepCap must be positive" }
    }

    /**
     * The middle column, for the things that script a board rather than play one.
     *
     * This used to be `spawnColumn` and used to be exactly that: every block
     * entered here. The owner's 2026-09-20 ruling made the entry column a
     * uniform draw off the run's own RNG, so the engine no longer reads this at
     * all — see [Spawn].
     *
     * It survives under a name that says what it is because three callers want a
     * *fixed* column and always did: the tutorial's scripted drops, the debug
     * menu's forced boards, and the autoplay policies' fallback for a state with
     * no falling block. Each of those wants "the middle" and would have to
     * recompute `cols / 2` locally otherwise, which is the same constant in four
     * places waiting to disagree about a remote `board.cols`.
     */
    val centreColumn: Int get() = cols / 2

    companion object {
        const val DEFAULT_COLS = 5
        const val DEFAULT_ROWS = 8
        /**
         * SPEC 5.5's clock. **20 until 2026-09-20**, when the owner ruled the
         * game does not get hard quickly enough and `tools/balance` measured
         * this as the only one of the three candidate levers that moves the
         * opening.
         *
         * 15 rather than 12 because 12 takes the Random policy's median level to
         * 6, and SPEC 4.4 reads "Random reaches level 6" as the game being too
         * easy. It would be reading an inflated number rather than an easier
         * game — a cheaper level is not a lower difficulty — but a tripwire that
         * has to be explained away every time it fires is a tripwire nobody
         * reads. 15 keeps Random's median at 5, which is where it was at 20.
         */
        const val DEFAULT_BLOCKS_PER_LEVEL = 15
        const val DEFAULT_CAP_DIVISOR = 16
        const val DEFAULT_CAP_FLOOR = 4
        const val DEFAULT_SUPPRESSED_DRAWS = 3
        const val DEFAULT_STEP_CAP = 100
        const val DEFAULT_MULTIPLIER_CAP = 10
        const val DEFAULT_CONTINUE_ROWS = 3

        val Default = EngineConfig()
    }
}

/** One row of SPEC 5.3's level table: a level band and the weights inside it. */
@Serializable
data class SpawnBand(
    val fromLevel: Int,
    val weights: List<SpawnWeight>,
)

@Serializable
data class SpawnWeight(val value: BlockValue, val percent: Int)

/**
 * SPEC 5.3 constraint A. Bands are matched by the highest [SpawnBand.fromLevel]
 * that does not exceed the level, so the table is open-ended at the top.
 */
@Serializable
data class SpawnTable(val bands: List<SpawnBand>) {
    init {
        require(bands.isNotEmpty()) { "spawn table needs at least one band" }
        bands.forEach { band ->
            require(band.weights.sumOf { it.percent } == FULL) {
                "band from level ${band.fromLevel} sums to ${band.weights.sumOf { it.percent }}, not $FULL"
            }
        }
    }

    fun weightsFor(level: Int): List<SpawnWeight> =
        bands.lastOrNull { it.fromLevel <= level }?.weights ?: bands.first().weights

    companion object {
        const val FULL = 100

        val Default = SpawnTable(
            listOf(
                band(1, BlockValue.V2 to 65, BlockValue.V4 to 35),
                band(4, BlockValue.V2 to 35, BlockValue.V4 to 45, BlockValue.V8 to 20),
                band(7, BlockValue.V2 to 10, BlockValue.V4 to 45, BlockValue.V8 to 35, BlockValue.V16 to 10),
                band(10, BlockValue.V4 to 30, BlockValue.V8 to 40, BlockValue.V16 to 25, BlockValue.V32 to 5),
                band(13, BlockValue.V4 to 15, BlockValue.V8 to 35, BlockValue.V16 to 35, BlockValue.V32 to 15),
                band(16, BlockValue.V8 to 25, BlockValue.V16 to 35, BlockValue.V32 to 30, BlockValue.V64 to 10),
                band(19, BlockValue.V8 to 15, BlockValue.V16 to 30, BlockValue.V32 to 35, BlockValue.V64 to 20),
            )
        )

        private fun band(fromLevel: Int, vararg weights: Pair<BlockValue, Int>) =
            SpawnBand(fromLevel, weights.map { SpawnWeight(it.first, it.second) })
    }
}

/**
 * SPEC 5.2's rate table, in per-mille so the remote key can express a rate
 * finer than a whole percent without a schema change.
 *
 * Order is load-bearing: the single spawn roll is compared against the
 * cumulative rate of the *eligible* specials in this order, so the stream stays
 * stable as levels unlock more of them.
 */
@Serializable
data class SpecialRate(
    val special: Special,
    val fromLevel: Int,
    val perMille: Int,
) {
    companion object {
        val Default = listOf(
            SpecialRate(Special.WILDCARD, fromLevel = 5, perMille = 30),
            SpecialRate(Special.BOMB, fromLevel = 8, perMille = 30),
            SpecialRate(Special.STONE, fromLevel = 12, perMille = 50),
        )

        const val SCALE = 1000
    }
}

/**
 * SPEC 5.5. The engine stores the level and never sleeps; this is a lookup the
 * ViewModel reads to decide how long a row takes.
 *
 * The [floorMs] is load-bearing: past roughly level 20 speed stops being the
 * pressure and the rising spawn floor carries the difficulty. Without the floor
 * the game becomes a reflex test, which is a different and worse game.
 *
 * Levels 1-8 were re-cut in C1c, from `700, 620, 550, 490, 430, 380, 340, 300`.
 * The curve is a pacing dial, not a difficulty one: with the drop clock in the
 * balance harness the opening band never once placed a block the player had not
 * chosen, and every outcome distribution is identical across the old curve and
 * this one. What moved is the dead time — a player who does not use the drop
 * control waited 4.8s a drop at level 1 and now waits 3.5s. Everything from
 * level 9 on is untouched, because the complaint was about the opening.
 *
 * The whole curve was re-cut again in D33, after 0.4.0, on the owner's call that
 * blocks fall too slowly: level 1 went from 500 to 400 and the middle levels
 * arrive about two levels sooner. [floorMs] and [tailStepMs] did not move.
 */
@Serializable
data class SpeedCurve(
    val msPerRow: List<Int> = DEFAULT_MS_PER_ROW,
    val tailStepMs: Int = DEFAULT_TAIL_STEP,
    val floorMs: Int = DEFAULT_FLOOR,
) {
    init {
        require(msPerRow.isNotEmpty()) { "speed curve needs at least one entry" }
        require(floorMs > 0) { "floorMs must be positive" }
    }

    fun msPerRow(level: Int): Int {
        val clamped = if (level < 1) 1 else level
        if (clamped <= msPerRow.size) return msPerRow[clamped - 1]
        val tail = msPerRow.last() - tailStepMs * (clamped - msPerRow.size)
        return if (tail < floorMs) floorMs else tail
    }

    companion object {
        val DEFAULT_MS_PER_ROW = listOf(
            400,
            370, 342, 316,
            292, 270, 250, 232,
            216, 201, 187, 175,
            164, 154, 145, 137,
            131, 126, 122, 118,
            115,
        )
        const val DEFAULT_TAIL_STEP = 2
        const val DEFAULT_FLOOR = 90

        val Default = SpeedCurve()
    }
}

/**
 * SPEC 7. Never remote — changing these silently invalidates every high score.
 *
 * ### The hard drop pays `2 x rowsSkipped`, and that is a decision twice over
 *
 * Decision D13 struck this line when D11 cut hard drop, on the argument that the
 * bonus paid for **commitment** and a two-tick nudge was not committing to
 * anything. D21 reinstated the input, and the same argument now runs the other
 * way: ▼ gives up the rest of the fall irrevocably, which is precisely what the
 * bonus was for.
 *
 * The objection D13 raised against paying the nudge does not transfer. A nudge
 * could be pressed again a moment later, so a per-row payout rewarded the tap;
 * a hard drop can be pressed **once per block**, so it rewards the decision. And
 * it cannot become a strategy: on a 5x8 board the ceiling is seven rows, so the
 * most a drop can earn is fourteen points against merges worth hundreds and a
 * burst worth five thousand. A player who hard-drops every block from row 0 for
 * a whole level earns less than one chained merge.
 *
 * What survives from D13 is the honesty note, and it is now explicit rather than
 * structural: this is the **only** row of SPEC 7 that pays for an input, every
 * other row pays for something that happened on the board, and
 * `noTouchOfTheBoardScoresAnything` in `ScoringTest` pins that so a future award
 * for pressing a button has to argue its way past a test.
 *
 * The invariant is untouched either way: `next.score == previous.score +
 * transcript.points`.
 */
@Serializable
data class Scoring(
    val hardDropPerRow: Int = HARD_DROP_PER_ROW,
    val burstBase: Int = BURST_BASE,
    val burstPerBlock: Int = BURST_PER_BLOCK,
    val bombPerBlock: Int = BOMB_PER_BLOCK,
    val levelUpPerLevel: Int = LEVEL_UP_PER_LEVEL,
    val survivalPerLevel: Int = SURVIVAL_PER_LEVEL,
    val boardCleared: Int = BOARD_CLEARED,
) {
    companion object {
        const val HARD_DROP_PER_ROW = 2
        const val BURST_BASE = 5000
        const val BURST_PER_BLOCK = 250
        const val BOMB_PER_BLOCK = 50
        const val LEVEL_UP_PER_LEVEL = 100
        const val SURVIVAL_PER_LEVEL = 10
        const val BOARD_CLEARED = 1000
    }
}
