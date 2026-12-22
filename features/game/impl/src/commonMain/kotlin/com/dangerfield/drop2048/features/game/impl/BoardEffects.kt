package com.dangerfield.drop2048.features.game.impl

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import com.dangerfield.drop2048.libraries.cascade.Block
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.cascade.NumberBlock
import com.dangerfield.drop2048.libraries.cascade.Special
import com.dangerfield.drop2048.libraries.cascade.SpecialBlock
import com.dangerfield.drop2048.libraries.ui.components.game.TileRadiusPercent
import com.dangerfield.drop2048.libraries.ui.system.color.BlockPalette
import com.dangerfield.drop2048.libraries.ui.system.color.BlockStyle
import com.dangerfield.drop2048.libraries.ui.system.color.GameColors
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Where the cells are, in pixels, for whatever is being drawn on. */
internal class BoardGeometry(val origin: Float, val pitch: Float, val cell: Float, val cols: Int, val rows: Int) {
    val width: Float get() = pitch * cols
    fun centre(x: Float, y: Float) = Offset(origin + (x + 0.5f) * pitch, origin + (y + 0.5f) * pitch)
    fun centre(cell: Cell) = centre(cell.col.toFloat(), cell.row.toFloat())
}

/** The colours effects borrow from the blocks that caused them, and the brushes made from those. */
internal class EffectPaint(private val palette: BlockPalette) {
    private val glows = mutableMapOf<Color, Brush>()

    /** What a bomb throws and flashes. The palette's own 4, which is the orange in all of them. */
    val fire: Color = palette[FireValue].face

    fun of(block: Block): BlockStyle = when (block) {
        is NumberBlock -> palette[block.value.points]
        is SpecialBlock -> palette[block.special.face]
    }

    /** One pixel across. It is scaled up to size, so a brush is made once per colour and not once per frame. */
    fun glow(color: Color): Brush = glows.getOrPut(color) {
        Brush.radialGradient(
            colorStops = Array(GlowStops + 1) { index ->
                val t = index / GlowStops.toFloat()
                t to color.copy(alpha = (1f - t) * (1f - t) * (1f + 2f * t) * 0.9f)
            },
            center = Offset.Zero,
            radius = 1f,
        )
    }

    private companion object {
        const val GlowStops = 8
        const val FireValue = 4
    }
}

/** How far the board is thrown off its place, in points at the design's width. */
internal fun Performance.shake(): Offset {
    var dx = 0f
    var dy = 0f
    motion.effects.forEach { effect ->
        if (effect !is BoardEffect.Shake) return@forEach
        val u = progressOf(effect)
        if (u !in 0f..1f) return@forEach
        val force = effect.strength * exp(-6f * u)
        dy += force * cos(5f * Pi * u)
        dx += 0.4f * force * sin(7f * Pi * u)
    }
    return Offset(dx, dy)
}

/** How dark the board is around the two 1024s, 0 to 1. */
internal fun Performance.dim(): Float = motion.effects.maxOfOrNull { effect ->
    if (effect !is BoardEffect.Dim) return@maxOfOrNull 0f
    val u = (time - effect.at) / effect.hold
    when {
        u < 0f || u >= 1.35f -> 0f
        u < 1f -> DimAlpha * min(1f, u / 0.3f)
        else -> DimAlpha * (1f - (u - 1f) / 0.35f)
    }
} ?: 0f

private fun Performance.progressOf(effect: BoardEffect): Float = (time - effect.at) / effect.millis

/** Light behind the whole board, from the merges that are deep enough into a chain to deserve it. */
internal fun DrawScope.drawSpill(performance: Performance, at: BoardGeometry, paint: EffectPaint) {
    performance.motion.effects.forEach { effect ->
        if (effect !is BoardEffect.Glow || !(effect.terminal || effect.step >= SpillFromStep)) return@forEach
        val u = performance.progressOf(effect)
        if (u !in 0f..1f) return@forEach
        val step = min(effect.step, 9)
        drawGlow(
            brush = paint.glow(paint.of(effect.block).face),
            centre = at.centre(effect.cell),
            radius = at.pitch * if (effect.terminal) 5.5f else 2.2f + 0.22f * step,
            alpha = (if (effect.terminal) 0.55f else 0.16f + 0.02f * step) * (1f - u).pow(1.6f),
        )
    }
}

/** Light in the well, under the blocks. */
internal fun DrawScope.drawLight(performance: Performance, at: BoardGeometry, paint: EffectPaint) {
    performance.motion.effects.forEach { effect ->
        when (effect) {
            is BoardEffect.Glow -> {
                val u = (performance.time - effect.at) / MergeLightMillis
                if (u !in 0f..1f) return@forEach
                drawGlow(
                    brush = paint.glow(paint.of(effect.block).face),
                    centre = at.centre(effect.cell),
                    radius = at.pitch * (1.5f + 0.06f * min(effect.step, 9)),
                    alpha = 0.55f * (1f - u) * (1f - u),
                )
            }

            else -> Unit
        }
    }
}

/** Light around a block that is about to become the biggest one, or just has. */
internal fun DrawScope.drawHalo(brush: Brush, pitch: Float, heat: Float) {
    drawGlow(brush, center, radius = pitch * (1f + 0.5f * heat), alpha = 0.5f * heat)
}

internal fun DrawScope.drawStreak(streak: Streak, at: BoardGeometry, paint: EffectPaint) {
    val u = streak.progress
    if (u !in 0f..1f) return
    val top = at.centre(streak.launch.col.toFloat(), streak.launch.from).y - at.cell * 0.4f
    val bottom = at.centre(streak.launch.col.toFloat(), streak.reach)
    if (bottom.y <= top + at.cell * 0.4f) return
    val width = at.cell * 0.92f * (1f - 0.5f * u)
    val color = paint.of(streak.block).face
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(color.copy(alpha = 0f), color.copy(alpha = 0.62f * (1f - u))),
            startY = top,
            endY = bottom.y,
        ),
        topLeft = Offset(bottom.x - width / 2f, top),
        size = Size(width, bottom.y - top),
        cornerRadius = CornerRadius(width * RadiusShare),
    )
}

/** Everything thrown off the board, over the blocks and free to leave the well. */
internal fun DrawScope.drawEffects(performance: Performance, at: BoardGeometry, paint: EffectPaint) {
    performance.motion.effects.forEach { effect ->
        val u = performance.progressOf(effect)
        if (u !in 0f..1f) return@forEach
        when (effect) {
            is BoardEffect.Ring -> drawRing(effect, u, at, paint)
            is BoardEffect.Blast -> drawBlast(effect, u, at, paint)
            is BoardEffect.Beam -> drawBeam(effect, u, at, paint)
            is BoardEffect.Particles -> drawParticles(effect, performance.time - effect.at, at, paint)
            is BoardEffect.Glow, is BoardEffect.Dim, is BoardEffect.Shake -> Unit
        }
    }
}

private fun DrawScope.drawRing(ring: BoardEffect.Ring, u: Float, at: BoardGeometry, paint: EffectPaint) {
    val w = RingEasing.transform(u)
    val stroke = 0.09f * at.cell * (1f - w)
    if (stroke <= 0f) return
    drawBlockShape(
        color = lerp(paint.of(ring.block).face, Color.White, 0.25f).copy(alpha = 0.75f * (1f - u)),
        centre = at.centre(ring.cell),
        size = at.cell * (1f + (ring.scaleTo - 1f) * w),
        stroke = stroke,
    )
}

private fun DrawScope.drawBlast(blast: BoardEffect.Blast, u: Float, at: BoardGeometry, paint: EffectPaint) {
    val w = BurstEasing.transform(u)
    val reach = min(1f, w * 1.3f)
    val color = lerp(Color.White, paint.fire, min(1f, u * 2f)).copy(alpha = 0.9f * (1f - u).pow(1.8f))
    (blast.arms + blast.cell).forEach { arm ->
        drawBlockShape(
            color = color,
            centre = at.centre(
                x = blast.cell.col + (arm.col - blast.cell.col) * reach,
                y = blast.cell.row + (arm.row - blast.cell.row) * reach,
            ),
            size = at.cell * (1.02f + 0.12f * w),
        )
    }
    val centre = at.centre(blast.cell)
    drawGlow(paint.glow(paint.fire), centre, at.pitch * (1.6f + 2.2f * w), 0.9f * (1f - u).pow(1.5f))
    drawCircle(
        color = paint.of(SpecialBlock(Special.BOMB)).ink.copy(alpha = 0.8f * (1f - u)),
        radius = at.pitch * (0.4f + 1.7f * w),
        center = centre,
        style = Stroke(max(HairlinePx, 0.16f * at.cell * (1f - u))),
    )
}

private fun DrawScope.drawBeam(beam: BoardEffect.Beam, u: Float, at: BoardGeometry, paint: EffectPaint) {
    val centre = at.centre(beam.cell)
    val reach = BurstEasing.transform(min(1f, u * 1.8f)) * at.width
    val left = max(at.origin, centre.x - reach)
    val right = min(at.origin + at.width, centre.x + reach)
    val height = at.cell * (1.15f * (1f - u).pow(1.5f) + 0.04f)
    drawRoundRect(
        color = lerp(Color.White, GameColors.AccentYellow, min(1f, u * 1.6f)).copy(alpha = 0.95f * (1f - u)),
        topLeft = Offset(left, centre.y - height / 2f),
        size = Size(right - left, height),
        cornerRadius = CornerRadius(height / 2f),
    )
    drawGlow(
        brush = paint.glow(GameColors.AccentYellow),
        centre = Offset(at.origin + at.width / 2f, centre.y),
        radius = at.width * 0.75f,
        alpha = 0.8f * (1f - u).pow(1.4f),
        flatten = 0.42f,
    )
}

private fun DrawScope.drawParticles(
    burst: BoardEffect.Particles,
    elapsed: Float,
    at: BoardGeometry,
    paint: EffectPaint,
) {
    val style = paint.of(burst.block)
    val seconds = elapsed / 1000f
    val travelled = (1f - exp(-Drag * seconds)) / Drag
    burst.items.forEachIndexed { index, item ->
        val u = elapsed / item.millis
        if (u >= 1f) return@forEachIndexed
        val centre = at.centre(
            x = item.x + item.vx * travelled,
            y = item.y + item.vy * travelled + Gravity / 2f * seconds * seconds,
        )
        val color = when (index % 3) {
            0 -> style.face
            1 -> style.edge
            else -> lerp(style.face, Color.White, 0.5f)
        }
        rotateRad(item.spin * seconds, centre) {
            drawBlockShape(
                color = color.copy(alpha = 1f - max(0f, u - 0.6f) / 0.4f),
                centre = centre,
                size = item.size * at.pitch * 2f * (1f - u * u * 0.7f),
            )
        }
    }
}

private fun DrawScope.drawBlockShape(color: Color, centre: Offset, size: Float, stroke: Float? = null) {
    drawRoundRect(
        color = color,
        topLeft = Offset(centre.x - size / 2f, centre.y - size / 2f),
        size = Size(size, size),
        cornerRadius = CornerRadius(size * RadiusShare),
        style = if (stroke == null) androidx.compose.ui.graphics.drawscope.Fill else Stroke(stroke),
    )
}

private fun DrawScope.drawGlow(brush: Brush, centre: Offset, radius: Float, alpha: Float, flatten: Float = 1f) {
    if (alpha <= FaintestGlow) return
    translate(centre.x, centre.y) {
        scale(radius, radius * flatten, pivot = Offset.Zero) {
            drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = min(1f, alpha), blendMode = BlendMode.Plus)
        }
    }
}

private const val DimAlpha = 0.55f
private const val SpillFromStep = 3
private const val MergeLightMillis = 380f
private const val RadiusShare = TileRadiusPercent / 100f
private const val HairlinePx = 0.5f
private const val FaintestGlow = 0.002f

/** What slows the sparks down, per second, and what pulls them back, in cells per second squared. */
private const val Drag = 3.2f
private const val Gravity = 9f

private val RingEasing: Easing = CubicBezierEasing(0.1f, 0.7f, 0.3f, 1f)
private val BurstEasing: Easing = CubicBezierEasing(0.1f, 0.8f, 0.2f, 1f)
