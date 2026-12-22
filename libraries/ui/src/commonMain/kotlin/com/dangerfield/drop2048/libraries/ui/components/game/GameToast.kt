package com.dangerfield.drop2048.libraries.ui.components.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.dangerfield.drop2048.libraries.ui.system.LocalReduceMotion
import com.dangerfield.drop2048.libraries.ui.system.Motion
import com.dangerfield.drop2048.libraries.ui.system.color.GameColors
import com.dangerfield.drop2048.libraries.ui.system.reduced
import com.dangerfield.drop2048.system.typography.FredokaFontFamily
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * `CHAIN ×3`, `ROW BUST!`, `LEVEL 4` — one line of oversized type that rises out
 * of the board and fades.
 *
 * It draws over the board rather than in a HUD slot, and that is the design
 * decision worth keeping: the player is looking at the cascade when it fires, so
 * anything that appears anywhere else is not read at all. The cost is that it
 * briefly covers cells, which is why it is 900ms and gone.
 *
 * It overshoots, settles, drifts up and fades, all off one clock so the four can
 * never come apart. In a chain the line is already up when the next number
 * arrives, so it stays where it is and swells once instead of starting again.
 *
 * Nothing is read during composition. Under `LocalInspectionMode` the clock is
 * parked at the overshoot, which is both the most useful frame for a preview and
 * the one a screenshot test wants; without that a golden would sample whatever
 * phase the capture happened to catch.
 *
 * @param text the line to show. Supplied by the feature — this module has no copy.
 * @param key what identifies *this* toast. The animation restarts when it
 *   changes, so two consecutive `CHAIN ×2`s need two different keys or the
 *   second one silently does not play.
 * @param emphasis how much bigger than usual to draw it.
 * @param continues whether this replaces a line that is still up.
 */
@Composable
fun GameToast(
    text: String,
    modifier: Modifier = Modifier,
    key: Any = text,
    scale: BoardScale = LocalBoardScale.current,
    emphasis: Float = 1f,
    continues: Boolean = false,
) {
    val inspecting = LocalInspectionMode.current
    val reduceMotion = LocalReduceMotion.current
    val clock = remember { Animatable(if (inspecting) SettledFraction else 0f) }
    val swap = remember { Animatable(1f) }

    LaunchedEffect(key, inspecting) {
        if (inspecting) return@LaunchedEffect
        val joins = continues && clock.value > 0f && clock.value < 1f
        clock.snapTo(if (joins) SettledFraction else 0f)
        swap.snapTo(if (joins) 0f else 1f)
        launch { swap.animateTo(1f, tween(reduced(Motion.ToastSwapMillis, reduceMotion), easing = LinearEasing)) }
        clock.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = (reduced(Motion.ToastMillis, reduceMotion) * (1f - clock.value)).roundToInt(),
                easing = LinearEasing,
            ),
        )
    }

    val style = TextStyle(
        fontFamily = FredokaFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = scale.toast.value.sp,
        color = GameColors.Ink,
        textAlign = TextAlign.Center,
    )
    val outline = with(LocalDensity.current) { (scale.toast * OutlineShare).toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.graphicsLayer {
            val t = clock.value
            alpha = toastAlpha(t)
            val size = toastScale(t) * emphasis * (1f + SwapPunch * sin(PI.toFloat() * swap.value))
            scaleX = size
            scaleY = size
            translationY = -(t - SettledFraction) * Drift * scale.cell.toPx()
        },
    ) {
        BasicText(
            text = text,
            style = style.copy(
                color = GameColors.BoardWell.copy(alpha = OutlineAlpha),
                drawStyle = Stroke(width = outline, join = StrokeJoin.Round),
            ),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics {},
        )
        BasicText(
            text = text,
            style = style.copy(
                shadow = Shadow(
                    color = GameColors.ToastShadow,
                    offset = Offset(x = 0f, y = ShadowDropEm * scale.em.value),
                    blurRadius = 0f,
                ),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** `.6 → 1.12 → 1`, then held. */
private fun toastScale(t: Float): Float = when {
    t <= PeakFraction -> lerp(FromScale, PeakScale, FastOutSlowInEasing.transform(t / PeakFraction))
    t <= SettledFraction ->
        lerp(PeakScale, 1f, FastOutSlowInEasing.transform((t - PeakFraction) / (SettledFraction - PeakFraction)))
    else -> 1f
}

private fun toastAlpha(t: Float): Float = when {
    t <= InFraction -> t / InFraction
    t <= HoldFraction -> 1f
    else -> 1f - (t - HoldFraction) / (1f - HoldFraction)
}

private fun lerp(from: Float, to: Float, fraction: Float) =
    from + (to - from) * fraction.coerceIn(0f, 1f)

private const val FromScale = 0.6f
private const val PeakScale = 1.12f
private const val PeakFraction = 0.18f
private const val SettledFraction = 0.34f
private const val InFraction = 0.12f
private const val HoldFraction = 0.80f
private const val SwapPunch = 0.18f

/** How far up it drifts in a full run, in cells. */
private const val Drift = 0.12f

/** A dark edge, so the line reads over any colour of block. */
private const val OutlineShare = 0.34f
private const val OutlineAlpha = 0.72f

/**
 * The design's `text-shadow: 0 .12em 0 #3a2a5c`, hard rather than blurred, which
 * is the same rule every other surface in the game follows. The soft white halo
 * it pairs with in CSS is dropped: Compose allows one shadow per `TextStyle`,
 * and of the two the hard one is the one carrying the shape.
 */
private const val ShadowDropEm = 0.12f
