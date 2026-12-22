package com.dangerfield.drop2048.features.game.impl.reel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dangerfield.drop2048.features.game.impl.BoardFocusKey
import com.dangerfield.drop2048.features.game.impl.GameEffect
import com.dangerfield.drop2048.features.game.impl.GamePhase
import com.dangerfield.drop2048.features.game.impl.GameScreen
import com.dangerfield.drop2048.features.game.impl.GameUiState
import com.dangerfield.drop2048.features.game.impl.GameViewModel
import com.dangerfield.drop2048.features.game.impl.lerp
import com.dangerfield.drop2048.libraries.flowroutines.ObserveEvents
import com.dangerfield.drop2048.libraries.ui.components.game.ControlDirection
import com.dangerfield.drop2048.libraries.ui.components.game.LocalControlInteractions
import com.dangerfield.drop2048.libraries.ui.components.game.WellPadding
import com.dangerfield.drop2048.libraries.ui.system.Cue
import com.dangerfield.drop2048.libraries.ui.system.FocusRegistry
import com.dangerfield.drop2048.libraries.ui.system.LocalCues
import com.dangerfield.drop2048.libraries.ui.system.LocalFocusRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The preview's scenes, one after another, with a green card between them.
 *
 * The green is what the edit cuts on: the frame it disappears is exactly
 * [HandleMillis] before the scene's own start, in any recording at any frame
 * rate. Two scenes also play unseen first, so every effect has been drawn once
 * before the camera sees it.
 */
@Composable
internal fun ReelScreen(games: ReelGames) {
    var take by remember { mutableIntStateOf(0) }
    var shot by remember { mutableIntStateOf(NotStarted) }
    val shots = remember { listOf(ReelScenes[2], ReelScenes[3]) + ReelScenes }

    LaunchedEffect(Unit) { games.begin() }
    Box(Modifier.fillMaxSize().background(CardColor)) {
        if (shot in shots.indices) {
            key(take, shot) {
                val scene = shots[shot]
                val rehearsal = shot < shots.size - ReelScenes.size
                ReelShot(
                    scene = scene,
                    game = viewModel(key = "reel-$take-$shot") { games.gameFor(scene) },
                    rehearsal = rehearsal,
                    onDone = { shot++ },
                )
            }
        } else {
            BasicText(
                text = "Start screen recording, then tap anywhere. Don't touch the screen until this comes back.",
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        take++
                        shot = 0
                    }
                    .padding(48.dp),
                style = TextStyle(color = Color.Black, fontSize = 22.sp),
            )
        }
    }
}

@Composable
private fun ReelShot(scene: ReelScene, game: GameViewModel, rehearsal: Boolean, onDone: () -> Unit) {
    val state by game.stateFlow.collectAsStateWithLifecycle()
    val cues = LocalCues.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRegistry() }
    val arrows = remember { ControlDirection.entries.associateWith { MutableInteractionSource() } }
    var covered by remember { mutableStateOf(true) }
    var time by remember { mutableFloatStateOf(0f) }

    game.ObserveEvents { effect ->
        if (effect is GameEffect.Play && effect.cue != Cue.UiTap && !rehearsal) cues.play(effect.cue)
    }

    LaunchedEffect(scene) {
        delay(CardMillis)
        val from = scene.startsAt - maxOf(HandleMillis, scene.startsAt - scene.playsAt)
        val cameraFrom = scene.startsAt - HandleMillis
        val until = scene.endsAt + HandleMillis
        val start = withFrameNanos { it }
        launch {
            while (true) withFrameNanos {
                time = from + (it - start) / NanosPerMilli
                covered = rehearsal || time < cameraFrom || time >= until
            }
        }
        scene.perform(
            from = from,
            until = until,
            act = game::takeAction,
            press = { button ->
                scope.launch {
                    val press = PressInteraction.Press(Offset.Zero)
                    arrows.getValue(button).emit(press)
                    delay(PressMillis)
                    arrows.getValue(button).emit(PressInteraction.Release(press))
                }
            },
        )
        onDone()
    }

    CompositionLocalProvider(
        LocalFocusRegistry provides focus,
        LocalControlInteractions provides arrows,
    ) {
        GameScreen(state = state.withoutMenus(), onAction = {})
    }
    Box(
        Modifier.fillMaxSize().drawBehind {
            val board = focus.boundsOf(BoardFocusKey)
            if (board != null) scene.touch?.let { drawTouch(it, time, board, state.board.cols) }
            if (covered) drawRect(CardColor)
        },
    )
}

/** The board before its first block, rather than the start screen over it. */
private fun GameUiState.withoutMenus(): GameUiState =
    if (phase == GamePhase.Ready || phase == GamePhase.Paused) {
        copy(phase = GamePhase.Playing, falling = null, ghost = null)
    } else {
        this
    }

private fun DrawScope.drawTouch(touch: ReelTouch, time: Float, board: Rect, cols: Int) {
    val first = touch.points.first()
    val last = touch.points.last()
    val alpha = ((time - first.at + TouchLeadMillis) / 90f).coerceIn(0f, 1f) *
        (1f - (time - last.at) / 140f).coerceIn(0f, 1f)
    if (alpha <= 0f) return

    val at = time.coerceIn(first.at.toFloat(), last.at.toFloat())
    val (from, to) = touch.points.zipWithNext().first { (_, next) -> at <= next.at }
    val u = (at - from.at) / (to.at - from.at)
    val pitch = (board.width - WellPadding.toPx() * 2) / cols
    val centre = Offset(
        x = board.left + WellPadding.toPx() + (lerp(from.x, to.x, u) + 0.5f) * pitch,
        y = board.top + WellPadding.toPx() + (lerp(from.y, to.y, u) + 0.5f) * pitch,
    )
    val settle = ((time - first.at + TouchLeadMillis) / 110f).coerceIn(0f, 1f)
    val radius = TouchRadius.toPx() * (1.35f - 0.35f * settle)
    drawCircle(Color.White.copy(alpha = 0.26f * alpha), radius, centre)
    drawCircle(Color.White.copy(alpha = 0.8f * alpha), radius, centre, style = Stroke(2.2f.dp.toPx()))
}

private const val NotStarted = -1
private const val HandleMillis = 200
private const val CardMillis = 700L
private const val PressMillis = 110L
private const val NanosPerMilli = 1_000_000f
private const val TouchLeadMillis = 60f
private val TouchRadius = 21.dp
private val CardColor = Color(0xFF00FF00)
