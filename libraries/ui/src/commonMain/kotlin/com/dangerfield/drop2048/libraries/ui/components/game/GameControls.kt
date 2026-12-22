package com.dangerfield.drop2048.libraries.ui.components.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dangerfield.drop2048.libraries.ui.system.DeepSurface
import com.dangerfield.drop2048.libraries.ui.system.color.GameColors
import com.dangerfield.drop2048.system.Radius
import com.dangerfield.drop2048.system.typography.FredokaFontFamily

/**
 * The three buttons under the board, and the one visual argument they make.
 *
 * ◀ and ▶ are the game. ▼ ends the drop, and the design paints it a step quieter
 * — a darker face, a muted glyph, a darker shadow — so the row reads as "two
 * things and a helper" rather than as three equal choices. **That recessiveness
 * is intentional and load-bearing.** C1c measured that a player who reaches for
 * the drop control reaches level 4 in 33 seconds against 289 for one who does
 * not, so a centre button that looked like the main verb would be teaching the
 * wrong game, and one that looks like a footnote is the design saying "steer
 * first".
 *
 * The strings are glyphs rather than copy, so they stay here rather than in
 * `:libraries:resources`. The content descriptions are not, which is why they are
 * parameters.
 *
 * The row had a `mirrored` flag for the left-handed setting until the owner
 * ruling of 2026-09-20 removed that setting. ◀ is on the left, always; there is
 * no second arrangement for the two to drift apart into.
 *
 * @param dropModifier hangs on the centre button alone, so the tutorial can
 *   spotlight it. It carries no gesture: since decision D21 ▼ is a plain click
 *   with no hold, no timeout and no mode, which is exactly what deleted the
 *   latched-soft-drop bug — there is no recogniser left to be torn down mid-press
 *   and no "on" state for it to strand.
 */
@Composable
fun GameControlRow(
    onLeft: () -> Unit,
    onDrop: () -> Unit,
    onRight: () -> Unit,
    leftDescription: String,
    dropDescription: String,
    rightDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dropModifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().widthIn(max = ControlRowMaxWidth),
        horizontalArrangement = Arrangement.spacedBy(ControlGap),
    ) {
        ControlButton(ControlDirection.Left, leftDescription, onLeft, enabled, ControlKind.Primary)
        ControlButton(
            direction = ControlDirection.Down,
            contentDescription = dropDescription,
            onClick = onDrop,
            enabled = enabled,
            kind = ControlKind.Quiet,
            modifier = dropModifier,
        )
        ControlButton(ControlDirection.Right, rightDescription, onRight, enabled, ControlKind.Primary)
    }
}

/**
 * Which way a control points.
 *
 * The three arrows were characters until 2026-10-02: ◀ ▶ ▼. The down one looked
 * right and the other two came out as emoji, because U+25C0 and U+25B6 carry an
 * emoji presentation and U+25BC does not, so iOS rendered two of the three in a
 * colour emoji font and one in Fredoka. One row, two typefaces.
 *
 * `Perk` in the paywall sheet already wrote down the rule this breaks: a glyph
 * is a bet that every font on every target carries that codepoint and renders
 * it the way you meant. Drawing the shape cannot lose that bet, and three
 * rotations of one path cannot drift apart from each other the way three
 * codepoints can.
 */
enum class ControlDirection { Left, Right, Down }

/**
 * One filled triangle, the same triangle three ways.
 *
 * Sized in dp rather than sp: it is a shape, not text, so it should not grow
 * with the reader's font scale while the 60dp button it sits in does not. The
 * contrast between the two arrows and the drop is carried by [color] alone,
 * which is what it was carrying before.
 */
@Composable
private fun Triangle(direction: ControlDirection, color: Color) {
    Canvas(modifier = Modifier.size(GlyphSize)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            when (direction) {
                ControlDirection.Left -> {
                    moveTo(0f, h / 2f); lineTo(w, 0f); lineTo(w, h)
                }
                ControlDirection.Right -> {
                    moveTo(w, h / 2f); lineTo(0f, 0f); lineTo(0f, h)
                }
                ControlDirection.Down -> {
                    moveTo(w / 2f, h); lineTo(0f, 0f); lineTo(w, 0f)
                }
            }
            close()
        }
        drawPath(path, color)
    }
}

/**
 * Where each arrow reports its presses. Empty in the game. The store preview's
 * recorder fills it in, because its inputs are scripted and the arrow has to be
 * seen going down.
 */
val LocalControlInteractions =
    staticCompositionLocalOf<Map<ControlDirection, MutableInteractionSource>> { emptyMap() }

/** Whether a control is one of the two steering verbs or the drop between them. */
enum class ControlKind { Primary, Quiet }

/**
 * One 60dp-tall chunky button.
 *
 * Public because the game screen will want an arrow on its own somewhere the row
 * does not fit, and because a second implementation of "the game's button" is
 * exactly the duplication `:libraries:ui` exists to prevent.
 */
@Composable
fun RowScope.ControlButton(
    direction: ControlDirection,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    kind: ControlKind = ControlKind.Primary,
    modifier: Modifier = Modifier,
) {
    val quiet = kind == ControlKind.Quiet
    DeepSurface(
        color = if (quiet) GameColors.ControlQuiet else GameColors.Control,
        shadow = if (quiet) GameColors.ControlQuietShadow else GameColors.ControlShadow,
        highlight = Color.Transparent,
        shape = Radius(CornerSize(ControlRadius)),
        depth = ControlDepth,
        pressedDepth = ControlPressedDepth,
        pressedTint = PressedTint,
        enabled = enabled,
        interactionSource = LocalControlInteractions.current[direction] ?: remember { MutableInteractionSource() },
        onClick = onClick,
        modifier = modifier
            .weight(1f)
            .height(ControlHeight)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Triangle(
            direction = direction,
            color = if (quiet) GameColors.InkMuted else GameColors.Ink,
        )
    }
}

/**
 * The 44dp pause button in the header.
 *
 * Its own composable rather than a small [ControlButton] because it is the one
 * control that is not part of the row: it has its own size, its own radius and
 * its own shadow depth, and squeezing it through the row's API would mean four
 * more parameters on the row's button that only this caller ever sets.
 */
@Composable
fun PauseButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    DeepSurface(
        color = GameColors.Control,
        shadow = GameColors.ControlShadow,
        highlight = Color.Transparent,
        shape = Radius(CornerSize(PauseRadius)),
        depth = PauseDepth,
        pressedDepth = PausePressedDepth,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
            .size(PauseSize)
            .semantics { this.contentDescription = contentDescription },
    ) {
        BasicText(
            text = PauseGlyph,
            style = TextStyle(
                fontFamily = FredokaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = PauseGlyphSize,
                color = GameColors.Ink,
            ),
        )
    }
}

/**
 * Text characters, not an icon set.
 *
 * The handoff's own note says to swap these for the platform icon set if that
 * reads better natively, and it may well on iOS. They stay as glyphs for now for
 * the reason `BlockFace` draws its marks as geometry: a codepoint is a bet that
 * every font on every target has it. These three are safe (they are in the
 * bundled Fredoka), and swapping them is a one-line change here rather than a
 * change at three call sites.
 */
private const val PauseGlyph = "II"

private val ControlRowMaxWidth: Dp = 370.dp
private val ControlGap: Dp = 10.dp
private val ControlHeight: Dp = 60.dp
private val ControlRadius: Dp = 20.dp
private val ControlDepth: Dp = 5.dp
private val PressedTint = GameColors.AccentViolet.copy(alpha = 0.28f)
private val ControlPressedDepth: Dp = 2.dp
/**
 * The arrow size, in dp because the arrows are drawn shapes rather than text.
 *
 * One value for all three. The two steering arrows and the drop used to be 22sp
 * and 20sp, a difference nobody could see next to the colour difference that
 * was already carrying the hierarchy.
 */
private val GlyphSize = 18.dp

private val PauseSize: Dp = 44.dp
private val PauseRadius: Dp = 14.dp
private val PauseDepth: Dp = 4.dp
private val PausePressedDepth: Dp = 1.dp
private val PauseGlyphSize = 15.sp
