package com.dangerfield.drop2048.features.game.impl

import com.dangerfield.drop2048.libraries.cascade.Cell
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The bits that fly off a cell. Seeded, so the same drop throws the same ones every time. */
internal class Sparks(private val cell: Cell, seed: Int) {

    private val random = Random(seed * 31 + cell.row * 7 + cell.col)

    fun merge(loudness: Int, terminal: Boolean): List<Particle> =
        if (terminal) scatter(26, 9f, 900) else scatter(7 + loudness, 4.6f + 0.3f * loudness, 480)

    fun knocked(): List<Particle> = scatter(9, 6.5f, 620)

    fun bomb(): List<Particle> = scatter(14, 9f, 560, sizes = 0.04f..0.10f)

    fun burst(): List<Particle> = scatter(20, 9.5f, 900, sizes = 0.05f..0.16f)

    /** Kicked up from under a hard drop, so all of it goes upward. */
    fun dust(): List<Particle> = List(6) {
        spark(
            angle = between(-PI.toFloat() * 0.95f, -PI.toFloat() * 0.05f),
            speed = 3.2f,
            millis = 320,
            lift = 1f,
            sizes = 0.03f..0.07f,
            drop = 0.35f,
        )
    }

    private fun scatter(
        count: Int,
        speed: Float,
        millis: Int,
        sizes: ClosedFloatingPointRange<Float> = 0.05f..0.12f,
    ): List<Particle> = List(count) { index ->
        val angle = 2f * PI.toFloat() * (index + random.nextFloat() * 0.8f) / count
        spark(angle, speed, millis, lift = 0.6f, sizes = sizes)
    }

    private fun spark(
        angle: Float,
        speed: Float,
        millis: Int,
        lift: Float,
        sizes: ClosedFloatingPointRange<Float>,
        drop: Float = 0f,
    ): Particle {
        val own = speed * between(0.45f, 1.15f)
        return Particle(
            x = cell.col + cos(angle) * FromCentre,
            y = cell.row + drop + sin(angle) * FromCentre,
            vx = cos(angle) * own,
            vy = sin(angle) * own - lift * speed * 0.5f,
            size = between(sizes.start, sizes.endInclusive),
            spin = between(-9f, 9f),
            millis = (millis * between(0.65f, 1.1f)).toInt(),
        )
    }

    private fun between(from: Float, to: Float): Float = from + (to - from) * random.nextFloat()

    private companion object {
        /** Just inside the block's edge, so they come out from under it. */
        const val FromCentre = 0.52f
    }
}
