package com.dangerfield.drop2048.features.game.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.dangerfield.drop2048.features.settings.ControlScheme
import com.dangerfield.drop2048.libraries.cascade.Block
import com.dangerfield.drop2048.libraries.cascade.Cell
import com.dangerfield.drop2048.libraries.cascade.Direction
import com.dangerfield.drop2048.libraries.cascade.NumberBlock
import com.dangerfield.drop2048.libraries.cascade.Special
import com.dangerfield.drop2048.libraries.cascade.SpecialBlock
import com.dangerfield.drop2048.libraries.ui.components.game.BoardScale
import com.dangerfield.drop2048.libraries.ui.components.game.BoardWell
import com.dangerfield.drop2048.libraries.ui.components.game.GameToast
import com.dangerfield.drop2048.libraries.ui.components.game.LandingGhost
import com.dangerfield.drop2048.libraries.ui.components.game.LocalBoardScale
import com.dangerfield.drop2048.libraries.ui.components.game.SpecialTile
import com.dangerfield.drop2048.libraries.ui.components.game.TargetCell
import com.dangerfield.drop2048.libraries.ui.components.game.Tile
import com.dangerfield.drop2048.libraries.ui.components.game.TileShape
import com.dangerfield.drop2048.libraries.ui.components.game.TileSlot
import com.dangerfield.drop2048.libraries.ui.components.game.WellPadding
import com.dangerfield.drop2048.libraries.ui.components.text.Text
import com.dangerfield.drop2048.libraries.ui.debug.LocalBoardDiagnostics
import com.dangerfield.drop2048.libraries.ui.system.color.BlockSpecial
import com.dangerfield.drop2048.libraries.ui.system.color.GameColors
import com.dangerfield.drop2048.libraries.ui.system.focusTarget
import com.dangerfield.drop2048.system.AppTheme
import com.dangerfield.drop2048.system.thenIf
import com.dangerfield.drop2048.system.thenIfNotNull
import kotlin.math.abs
import kotlin.math.round

/**
 * The well, the stack, the landing preview, the block in flight and the callout
 * over the top of it.
 *
 * Every visual here comes from `:libraries:ui`. What lives in this file is the
 * three things a design system cannot know: which cell holds what, where the
 * falling block is going, and what the finger is doing.
 *
 * **The board is square-celled and width-bound**, which is why the cell pitch is
 * derived from the width alone. At five columns a phone's width sets the cell
 * size and the extra rows cost gutter rather than pixels (L25), so a height-bound
 * board would only ever appear on a screen shaped nothing like a phone. The
 * caller is responsible for not handing this more height than `rows/cols` of its
 * width — see `GameScreen`, which is where that arithmetic is done and where the
 * design's hardcoded `max-width: 370px` is reconciled with 5x8.
 *
 * The board's `em` is derived from the measured pitch rather than fixed at the
 * design's 17px. That is [BoardScale]'s own argument taken to its conclusion: the
 * handoff writes every board dimension in `em` precisely so the whole thing
 * scales from one number, and pinning that number to a dp constant would give a
 * small phone small cells with a full-size gutter.
 *
 * ### The danger treatment stops at the end of the run
 *
 * `inDanger` is a warning, and a warning about a run that is over is the red
 * corners the owner reported seeing behind the stacked-out sheet (2026-09-20).
 * It was a real leak rather than a design choice. [BoardWell] draws the ring and
 * its glow **outside** its own bounds so the warning reaches peripheral vision,
 * and every overlay is clipped to the board's 24dp corner, so the one part of
 * the board treatment no scrim can ever cover is the alarm. It stayed at full
 * saturation around a dimmed, blurred board on the one screen where there is
 * nothing left to warn anybody about.
 *
 * `ContinueOffer` keeps it, and that is the distinction rather than an
 * exception: the run is still alive there, the board is deliberately left sharp
 * (SPEC 12.2) because it is the whole argument for taking the offer, and the
 * argument is precisely how close to the top the stack is.
 */
@Composable
fun GameBoard(
    state: GameUiState,
    boardDescription: String,
    fallingDescription: String?,
    targetDescription: String?,
    calloutText: String?,
    onSteerTo: (Int) -> Unit,
    onFlickDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val steerable = state.phase == GamePhase.Playing &&
        state.controlScheme != ControlScheme.Buttons

    val stage = rememberBoardStage(paused = state.phase == GamePhase.Paused)
    val performance = stage.performanceOf(state)
    val palette = AppTheme.blocks
    val paint = remember(palette) { EffectPaint(palette) }
    val cols = state.board.cols
    val rows = state.board.rows

    Box(
        modifier = modifier.graphicsLayer {
            if (stage.calm) return@graphicsLayer
            val point = size.width / DesignBoardWidth
            stage.performances.forEach {
                val shake = it.shake()
                translationX += shake.x * point
                translationY += shake.y * point
            }
        },
    ) {
        BoardLayer(cols, rows) { at ->
            if (!stage.calm) stage.performances.forEach { drawSpill(it, at, paint) }
        }

        BoardWell(
            danger = state.inDanger && state.phase != GamePhase.StackedOut,
            contentDescription = boardDescription,
        ) {
            BoxWithConstraints(contentAlignment = Alignment.TopStart) {
                val pitch = maxWidth / cols
                val scale = boardScale(pitch)
                val pitchPx = with(LocalDensity.current) { pitch.toPx() }

                CompositionLocalProvider(LocalBoardScale provides scale) {
                    Box(
                        modifier = Modifier
                            .size(width = pitch * cols, height = pitch * rows)
                            .steering(
                                enabled = steerable,
                                stage = stage,
                                cellWidthPx = pitchPx,
                                onSteerTo = onSteerTo,
                                onFlickDown = onFlickDown,
                            ),
                    ) {
                        Slots(
                            cols = cols,
                            rows = rows,
                            activeCol = state.falling?.cell?.col,
                            scale = scale,
                            pitch = pitch,
                        )

                        // SPEC 19. Drawn under the blocks so a coordinate never hides
                        // the face it labels, and above the slots so it is legible on
                        // an empty cell.
                        if (LocalBoardDiagnostics.current.showCellCoordinates) {
                            CellCoordinates(cols = cols, rows = rows, scale = scale, pitch = pitch)
                        }

                        BoardLayer(cols, rows, padding = 0.dp) { at ->
                            if (stage.calm) return@BoardLayer
                            stage.streaks.forEach { drawStreak(it, at, paint) }
                            stage.performances.forEach { drawLight(it, at, paint) }
                        }

                        Blocks(performance, paint, scale, pitchPx, calm = stage.calm)

                        // Under the ghost and over the blocks. It is the quiet half
                        // of the pair — the ghost is what moves with the finger, and
                        // the moment the two coincide is the beat's own answer.
                        state.tutorial?.target?.let { target ->
                            TargetCell(
                                scale = scale,
                                modifier = Modifier
                                    .zIndex(TargetLayer)
                                    .offset(
                                        x = pitch * target.col + scale.gutter,
                                        y = pitch * target.row + scale.gutter,
                                    )
                                    .focusTarget(TargetFocusKey)
                                    .thenIfNotNull(targetDescription) { label ->
                                        semantics { contentDescription = label }
                                    },
                            )
                        }

                        state.ghost?.let { landing ->
                            state.falling?.let { falling ->
                                val preview = remember(state.board, falling.block, landing) {
                                    landingPreview(state.board, falling.block, landing)
                                }
                                preview.forEach { ghost ->
                                    key(ghost.cell) {
                                        Ghost(
                                            ghost = ghost,
                                            isLanding = ghost.cell == landing,
                                            body = stage.falling,
                                            scale = scale,
                                            pitch = pitch,
                                        )
                                    }
                                }
                            }
                        }

                        state.falling?.let { falling ->
                            key(state.dropIndex) {
                                FallingBlock(
                                    block = falling.block,
                                    body = stage.falling,
                                    scale = scale,
                                    pitchPx = pitchPx,
                                    description = fallingDescription,
                                )
                                if (LocalBoardDiagnostics.current.showMergeArrows) {
                                    MergePriority(
                                        at = falling.cell,
                                        lastDirection = falling.lastDirection,
                                        scale = scale,
                                        pitch = pitch,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        BoardLayer(cols, rows) { at ->
            if (!stage.calm) stage.performances.forEach { drawEffects(it, at, paint) }
        }

        if (calloutText != null) {
            BoxWithConstraints(modifier = Modifier.matchParentSize()) {
                val scale = boardScale((maxWidth - WellPadding * 2) / cols)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.matchParentSize().offset(y = -maxHeight * ToastRise),
                ) {
                    GameToast(
                        text = calloutText,
                        key = state.calloutNonce,
                        scale = scale,
                        emphasis = state.callout.emphasis,
                        continues = (state.callout as? GameCallout.Chain)?.let { it.step > 2 } == true,
                    )
                }
            }
        }
    }
}

/**
 * A canvas over the whole board. Not clipped, so what is drawn on it may leave
 * the well.
 */
@Composable
private fun BoxScope.BoardLayer(
    cols: Int,
    rows: Int,
    padding: Dp = WellPadding,
    draw: DrawScope.(BoardGeometry) -> Unit,
) {
    Box(
        modifier = Modifier.matchParentSize().drawBehind {
            val inset = padding.toPx()
            val pitch = (size.width - inset * 2f) / cols
            val gutter = pitch * EmPerCell * GutterEm
            draw(BoardGeometry(inset, pitch, pitch - gutter * 2f, cols, rows))
        },
    )
}

private fun boardScale(pitch: Dp): BoardScale {
    val em = pitch * EmPerCell
    return BoardScale(em = em, cell = pitch - BoardScale(em = em).gutter * 2)
}

/** How much louder than a two-step chain a callout is drawn. */
private val GameCallout?.emphasis: Float
    get() = when (this) {
        GameCallout.RowBust, GameCallout.BoardCleared -> 1.28f
        GameCallout.Detonation -> 1.2f
        is GameCallout.Chain -> 1f + 0.035f * (step - 2).coerceAtMost(8)
        GameCallout.Wildcard, is GameCallout.LevelUp, null -> 1f
    }

/**
 * Every block at rest and every block in the middle of a resolution.
 *
 * A resolution knows from the start which blocks it will make, so only the ones
 * on the board now, or about to be, are composed. The rest would be read out by a
 * screen reader before they exist.
 */
@Composable
private fun Blocks(
    performance: Performance,
    paint: EffectPaint,
    scale: BoardScale,
    pitchPx: Float,
    calm: Boolean,
) {
    val present by remember(performance) {
        derivedStateOf {
            performance.motion.tiles.filter {
                performance.time >= it.bornAt - ComposeAheadMillis && performance.time < it.goneAt
            }
        }
    }
    present.forEach { track ->
        key(track.id) {
            BoardBlock(track, performance, paint, scale, pitchPx, calm)
        }
    }
    if (!calm && performance.motion.effects.any { it is BoardEffect.Dim }) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(DimLayer)
                .graphicsLayer { alpha = performance.dim() }
                .background(GameColors.BoardWell),
        )
    }
}

/**
 * Drag-anywhere steering (decision D11) and the downward flick, on one gesture.
 *
 * **Absolute from the grab point**, which is the line the handoff singles out as
 * what makes the control feel locked to the finger: the pointer's x and the
 * block's column are recorded on the way down, and the block is drawn at
 * `startCol + dx / cellWidth` from then on. Nothing accumulates, so a drag out and
 * back returns the block exactly where it started.
 *
 * The finger goes straight to [BoardStage], which moves the drawn block in the
 * layer it is already drawn in. Nothing here is composed again for a move, and
 * [onSteerTo] is only called when the finger crosses into another column (D32).
 *
 * The whole gesture is watched in [PointerEventPass.Initial] and **never
 * consumed**. The board has no other gesture to compete with, and consuming would
 * take the pointer away from anything a later chunk puts on top of it — a coach
 * mark in C5, a debug overlay in C12.
 *
 * [enabled] is read through [rememberUpdatedState] rather than keyed into
 * `pointerInput`. It goes false for every landing, and keying on it would tear the
 * gesture detector down each time: a finger held across a landing would be
 * dropped, and nothing short of lifting it would steer the next block.
 *
 * ### The flick is measured from the turn, not from the touch
 *
 * The thresholds are the handoff's (`dy > 30px`, released within 450ms) and they
 * are defensible as a description of a flick. What was not defensible was
 * measuring them from the moment the finger landed, because it made the flick
 * conditional on everything the finger did *before* it: steer for a second and
 * the 450ms window had closed, steer three columns and `dy > abs(dx)` was
 * arithmetically unreachable. So the one gesture the game is built on — slide
 * it over, then send it down, without lifting — could not be performed at all,
 * and the tutorial's first drop is exactly that gesture.
 *
 * The origin is therefore the highest point the finger has reached, with the
 * time it got there, reset every time it climbs. For a straight downward flick
 * that is the touch itself and the numbers are unchanged; for a drag followed by
 * a flick it is the turn, which is the only place the two numbers were ever
 * describing. Nothing was loosened: 30dp in 450ms still has to happen.
 */
@Composable
private fun Modifier.steering(
    enabled: Boolean,
    stage: BoardStage,
    cellWidthPx: Float,
    onSteerTo: (Int) -> Unit,
    onFlickDown: () -> Unit,
): Modifier {
    val live = rememberUpdatedState(enabled)
    val steer = rememberUpdatedState(onSteerTo)
    val flick = rememberUpdatedState(onFlickDown)
    val flickDistance = with(LocalDensity.current) { FlickDistance.toPx() }

    return this.pointerInput(stage, cellWidthPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var last = down.position
            var lastAt = down.uptimeMillis
            var turn = down.position
            var turnAt = down.uptimeMillis
            var holding = false

            fun hold(wanted: Boolean) {
                if (wanted == holding) return
                holding = wanted
                if (wanted) stage.grab(last.x, cellWidthPx) else stage.release()
            }

            try {
                hold(live.value)
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                    last = pointer.position
                    lastAt = pointer.uptimeMillis
                    if (last.y <= turn.y) {
                        turn = last
                        turnAt = lastAt
                    }
                    if (!pointer.pressed) break
                    hold(live.value)
                    if (holding) stage.dragTo(last.x)?.let { steer.value(it) }
                }
            } finally {
                hold(false)
            }

            val dx = last.x - turn.x
            val dy = last.y - turn.y
            if (live.value && dy > flickDistance && dy > abs(dx) && lastAt - turnAt < FlickWindowMillis) flick.value()
        }
    }
}

@Composable
private fun Slots(cols: Int, rows: Int, activeCol: Int?, scale: BoardScale, pitch: Dp) {
    repeat(rows) { row ->
        repeat(cols) { col ->
            TileSlot(
                active = col == activeCol,
                scale = scale,
                modifier = Modifier.offset(
                    x = pitch * col + scale.gutter,
                    y = pitch * row + scale.gutter,
                ),
            )
        }
    }
}

/**
 * SPEC 19's cell coordinates: `col,row` on every cell, in the board's own
 * geometry rather than in a second grid laid over it.
 *
 * Positioned with the same `pitch * n + gutter` the slots use, so a coordinate
 * that drifts from its cell is evidence about the board's layout rather than
 * about this overlay.
 */
@Composable
private fun CellCoordinates(cols: Int, rows: Int, scale: BoardScale, pitch: Dp) {
    repeat(rows) { row ->
        repeat(cols) { col ->
            Text(
                text = "$col,$row",
                typography = AppTheme.typography.Body.B400,
                color = AppTheme.colors.textSecondary,
                modifier = Modifier.offset(
                    x = pitch * col + scale.gutter,
                    y = pitch * row + scale.gutter,
                ),
            )
        }
    }
}

/**
 * SPEC 4.3's priority order, on the block it applies to.
 *
 * Down, then the last direction the player pushed it this drop, then Left, then
 * Right — and the second slot is **skipped when the player has not moved it**,
 * which is the part of the rule that is invisible on the board and is exactly
 * what somebody staring at a merge that went the wrong way needs to see.
 * Derived from the falling block rather than typed out, so it cannot drift from
 * the engine.
 */
@Composable
private fun MergePriority(at: Cell, lastDirection: Direction?, scale: BoardScale, pitch: Dp) {
    val order = buildList {
        add(Direction.DOWN)
        lastDirection?.let { if (it != Direction.DOWN) add(it) }
        add(Direction.LEFT)
        add(Direction.RIGHT)
    }.distinct()
    Text(
        text = order.joinToString("") { it.mark },
        typography = AppTheme.typography.Body.B400,
        color = AppTheme.colors.accentPrimary,
        modifier = Modifier.offset(
            x = pitch * at.col + scale.gutter,
            y = pitch * at.row + scale.gutter,
        ),
    )
}

private val Direction.mark: String
    get() = when (this) {
        Direction.DOWN -> "v"
        Direction.LEFT -> "<"
        Direction.RIGHT -> ">"
    }

/**
 * One block, wherever its [track] has it.
 *
 * Position and shape are read inside the layer, so a frame moves the block without
 * composing, measuring or drawing it again. A block that does nothing this drop
 * never reads the clock at all.
 */
@Composable
private fun BoardBlock(
    track: TileTrack,
    performance: Performance,
    paint: EffectPaint,
    scale: BoardScale,
    pitchPx: Float,
    calm: Boolean,
) {
    val pose = remember(track) { TilePose() }
    Box(
        modifier = Modifier
            .zIndex(track.layer.ordinal.toFloat())
            .graphicsLayer {
                track.poseAt(if (track.isAnimated) performance.time else 0f, pose, calm)
                place(pose, pitchPx, scale)
            }
            .thenIf(!calm && track.layer == TileLayer.Spotlight) {
                drawBehind {
                    track.poseAt(performance.time, pose)
                    drawHalo(paint.glow(paint.of(track.block).face), pitchPx, pose.glow)
                }
            },
    ) {
        Face(block = track.block, scale = scale)
        if (!calm && track.isAnimated) {
            Box(
                modifier = Modifier
                    .size(scale.cell)
                    .graphicsLayer {
                        track.poseAt(performance.time, pose, calm)
                        alpha = pose.flash
                    }
                    .background(Color.White, TileShape),
            )
        }
    }
}

private fun GraphicsLayerScope.place(pose: TilePose, pitchPx: Float, scale: BoardScale) {
    val gutter = scale.gutter.toPx()
    translationX = snapped(pose.x, pitchPx, gutter)
    translationY = snapped(pose.y, pitchPx, gutter)
    scaleX = pose.scaleX
    scaleY = pose.scaleY
    rotationZ = pose.degrees
    alpha = pose.alpha
    transformOrigin = if (pose.grounded) Grounded else TransformOrigin.Center
}

/** On a whole pixel in its cell, so a resting block's edges are as sharp as the slot's under it. */
private fun snapped(cells: Float, pitchPx: Float, gutter: Float): Float {
    val at = cells * pitchPx + gutter
    return if (cells == round(cells)) round(at) else at
}

@Composable
private fun Face(block: Block, scale: BoardScale, modifier: Modifier = Modifier, lifted: Boolean = false) {
    when (block) {
        is NumberBlock -> Tile(value = block.value.points, scale = scale, lifted = lifted, modifier = modifier)
        is SpecialBlock -> SpecialTile(special = block.special.face, scale = scale, lifted = lifted, modifier = modifier)
    }
}

@Composable
private fun Ghost(ghost: GhostCell, isLanding: Boolean, body: FallingBody, scale: BoardScale, pitch: Dp) {
    LandingGhost(
        willMerge = ghost.bright,
        label = ghost.label,
        scale = scale,
        modifier = Modifier
            .zIndex(GhostLayer)
            .offset(x = pitch * ghost.cell.col + scale.gutter, y = pitch * ghost.cell.row + scale.gutter)
            .graphicsLayer { alpha = body.ghostAlpha(ghost.cell, isLanding) },
    )
}

/** The block in flight, drawn wherever [body] has it. */
@Composable
private fun FallingBlock(
    block: Block,
    body: FallingBody,
    scale: BoardScale,
    pitchPx: Float,
    description: String?,
) {
    Face(
        block = block,
        scale = scale,
        lifted = true,
        modifier = Modifier
            .zIndex(FallingLayer)
            .graphicsLayer { place(body.pose(), pitchPx, scale) }
            .thenIfNotNull(description) { label -> semantics { contentDescription = label } },
    )
}

val Special.face: BlockSpecial
    get() = when (this) {
        Special.WILDCARD -> BlockSpecial.Wildcard
        Special.BOMB -> BlockSpecial.Bomb
        Special.STONE -> BlockSpecial.Stone
    }

/**
 * The design's `font-size: 17px` against the cell pitch its 370px board produces
 * at five columns: `(370 - 16) / 5 = 70.8`, so `17 / 70.8`.
 *
 * Written as the ratio rather than as 17dp so the whole board scales from the one
 * measured number, which is what [BoardScale] exists to make possible.
 */
private const val EmPerCell = 0.24f

/** [BoardScale.gutter], for the canvases that draw between cells rather than in them. */
private const val GutterEm = 0.16f

/** The width the shake's points are written against. */
private const val DesignBoardWidth = 408f

/** Puts the callout a fifth of the way down the board, clear of the chain it is about. */
private const val ToastRise = 0.30f

/** Long enough to compose a block before the frame it appears on. */
private const val ComposeAheadMillis = 120

private val Grounded = TransformOrigin(0.5f, 1f)

/** Over every [TileLayer] but the spotlight's, which is what the dark is for. */
private val DimLayer = TileLayer.Spotlight.ordinal - 0.5f
private const val TargetLayer = 4f
private const val GhostLayer = 5f
private const val FallingLayer = 6f

/**
 * The design's `dy > 30px` flick threshold, in dp because 30 CSS pixels is 30dp.
 *
 * Kept as it is. On the 360dp frame the goldens use, a cell is 70dp, so 30dp is
 * a little under half a cell — far enough that a thumb rolling on the glass
 * during a sideways drag does not clear it, short enough that the gesture is one
 * decisive motion rather than a stroke. It is an unvalidated guess, but it is a
 * guess in the right band and there is nothing yet to correct it with.
 */
private val FlickDistance: Dp = 30.dp

/**
 * `released within 450ms`, now measured across the downward stroke rather than
 * the whole gesture (see [steering]).
 *
 * Also kept: it is roughly the slowest motion that still reads as a flick rather
 * than as a drag, and the window is what stops a player who has parked their
 * finger low on the board from dropping the block when they lift it.
 */
private const val FlickWindowMillis = 450L
