package com.dangerfield.drop2048.libraries.cascade

import kotlin.math.max

/**
 * When each step of a [Transcript] is seen, in milliseconds after the lock.
 *
 * The engine resolves a whole drop at once. The game shows it over time, and the
 * balance harness has to know how long that takes, so the timing lives here where
 * both can read it. Nothing in the rules depends on it.
 *
 * [at] runs parallel to `transcript.steps`. Merges that share a cascade step play
 * almost together, [Pace.StaggerMillis] apart. One that uses a block made earlier
 * in the same step waits [Pace.DependentMillis] for it.
 *
 * [settleMillis] is when the next block may appear. Effects can outlast it.
 */
data class ResolutionSchedule(val at: List<Int>, val settleMillis: Int)

object Pace {
    /** Lock to the first contact: the landing squash, then the slide into the match. */
    const val FirstContactMillis: Int = 250

    /**
     * Contact to contact in a chain, and the same when the eye needs longer.
     *
     * The long one is for a step with more than one merge in it, and for a step
     * that needs a block which has to fall first. A block falling somewhere else
     * on the board does not hold the chain up.
     */
    const val ChainStepMillis: Int = 250
    const val WideChainStepMillis: Int = 500

    const val StaggerMillis: Int = 25
    const val DependentMillis: Int = 90

    /** The last contact to the blocks above starting to fall. */
    const val GravityDelayMillis: Int = 40

    /** The two 1024s hold before they touch, and the 2048 holds before it takes its row. */
    const val TerminalHoldMillis: Int = 750
    const val TerminalRestMillis: Int = 500

    /** A row clearing, until whatever was above it may fall. */
    const val BurstClearMillis: Int = 440
    private const val BurstToContactMillis: Int = 310

    /** A slide has to fit between a block landing and its next contact. */
    private const val LandToContactMillis: Int = 120
    private const val SlideRoomMillis: Int = 130

    /** The rest after a payoff before the next block. A plain landing gets much less. */
    const val ChainRestMillis: Int = 370
    const val MergeRestMillis: Int = 160
    const val LandingRestMillis: Int = 120

    private const val ScoreMillis: Int = 60
    private const val AnnounceGapMillis: Int = 300
    private const val GravityRestMillis: Int = 100

    /** How long a block takes to fall [rows]. */
    fun fallMillis(rows: Int): Int = FirstRowMillis + ExtraRowMillis * (rows - 1)

    private const val FirstRowMillis = 120
    private const val ExtraRowMillis = 30

    fun schedule(transcript: Transcript): ResolutionSchedule {
        val steps = transcript.steps
        val at = IntArray(steps.size)
        var previous: Beat? = null
        var landed = 0
        var shouted = false

        steps.indices
            .filter { steps[it].moves }
            .groupBy { steps[it].step }
            .toList()
            .sortedBy { it.first }
            .forEach { (_, indices) ->
                val group = CascadeStep(indices.map { it to steps[it] })
                val base = group.baseAfter(previous)
                val end = group.placeContacts(base, at)
                shouted = shouted || group.shouts

                val cleared = if (group.bursts.isEmpty()) end else end + TerminalRestMillis
                group.bursts.forEach { at[it] = cleared }
                val fallFrom = if (group.bursts.isEmpty()) end + GravityDelayMillis else cleared + BurstClearMillis
                group.gravity?.let { (index, step) ->
                    at[index] = fallFrom
                    landed = fallFrom + fallMillis(step.longestFall)
                }
                previous = Beat(group, base, end, contact = cleared, fallFrom, landed)
            }

        val lastContact = previous?.contact ?: 0
        var settle = when {
            previous == null -> LandingRestMillis
            shouted -> lastContact + ChainRestMillis
            else -> lastContact + MergeRestMillis
        }
        if (landed > 0) settle = max(settle, landed + GravityRestMillis)

        var announceAt = lastContact + if (shouted) AnnounceGapMillis else ScoreMillis
        steps.forEachIndexed { index, step ->
            when (step) {
                is ResolutionStep.HardDropBonus -> at[index] = 0
                is ResolutionStep.Survival -> at[index] = lastContact + ScoreMillis
                is ResolutionStep.LevelUp, is ResolutionStep.BoardCleared -> {
                    at[index] = announceAt
                    settle = max(settle, announceAt + ScoreMillis)
                    announceAt += AnnounceGapMillis
                }
                else -> Unit
            }
        }
        return ResolutionSchedule(at.toList(), settle)
    }

    private val ResolutionStep.moves: Boolean
        get() = this is ResolutionStep.Merge ||
            this is ResolutionStep.Detonation ||
            this is ResolutionStep.Burst ||
            this is ResolutionStep.Gravity

    private val ResolutionStep.Gravity.longestFall: Int
        get() = moves.maxOf { it.to.row - it.from.row }

    private class Beat(
        val group: CascadeStep,
        val base: Int,
        val end: Int,
        val contact: Int,
        val fallFrom: Int,
        val landed: Int,
    )

    private class CascadeStep(private val entries: List<Pair<Int, ResolutionStep>>) {
        val bursts: List<Int> = entries.filter { it.second is ResolutionStep.Burst }.map { it.first }
        val gravity: Pair<Int, ResolutionStep.Gravity>? = entries.firstNotNullOfOrNull { (index, step) ->
            (step as? ResolutionStep.Gravity)?.let { index to it }
        }
        private val merges = entries.mapNotNull { it.second as? ResolutionStep.Merge }
        private val makesTerminal = merges.any { it.result.isTerminal }
        val shouts: Boolean = bursts.isNotEmpty() ||
            merges.any { it.step > 1 || it.kind == MergeKind.WILDCARD } ||
            entries.any { it.second is ResolutionStep.Detonation }

        private fun cellsOf(step: ResolutionStep): List<Cell> = when (step) {
            is ResolutionStep.Merge -> listOf(step.initiator, step.partner)
            is ResolutionStep.Detonation -> step.destroyed + step.bomb
            else -> emptyList()
        }

        fun baseAfter(previous: Beat?): Int {
            if (previous == null) return if (makesTerminal) TerminalHoldMillis else FirstContactMillis
            val next = when {
                previous.group.bursts.isNotEmpty() ->
                    max(previous.fallFrom + BurstToContactMillis, previous.landed + LandToContactMillis)

                waitsFor(previous.group) ->
                    max(previous.base + WideChainStepMillis, previous.landed + LandToContactMillis)

                previous.group.merges.size > 1 ->
                    max(previous.base + WideChainStepMillis, previous.landed)

                else -> maxOf(previous.base + ChainStepMillis, previous.end + SlideRoomMillis, previous.landed)
            }
            return if (makesTerminal) max(next, previous.contact + TerminalHoldMillis) else next
        }

        private fun waitsFor(earlier: CascadeStep): Boolean {
            val fell = earlier.gravity?.second?.moves.orEmpty().map { it.to }.toSet()
            return entries.any { (_, step) -> cellsOf(step).any { it in fell } }
        }

        /** Writes this step's contacts into [at] and returns the latest of them. */
        fun placeContacts(base: Int, at: IntArray): Int {
            val touched = mutableMapOf<Cell, Int>()
            var merged = 0
            var end = base
            entries.forEach { (index, step) ->
                val cells = cellsOf(step)
                if (cells.isEmpty()) return@forEach
                val turn = if (step is ResolutionStep.Merge) base + StaggerMillis * merged++ else base
                val ready = cells.mapNotNull { touched[it] }.maxOrNull()?.plus(DependentMillis) ?: 0
                at[index] = max(turn, ready)
                cells.forEach { touched[it] = at[index] }
                end = max(end, at[index])
            }
            return end
        }
    }
}
