package com.dangerfield.drop2048.libraries.ui.system

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState.UIApplicationStateActive
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy
import platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleLight
import platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium
import platform.UIKit.UIImpactFeedbackStyle.UIImpactFeedbackStyleRigid

@Composable
actual fun rememberPlatformHapticEngine(): HapticEngine {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        val generators = mutableMapOf<UIImpactFeedbackStyle, UIImpactFeedbackGenerator>()
        IosHapticEngine(scope) { style, strength ->
            if (UIApplication.sharedApplication.applicationState == UIApplicationStateActive) {
                generators.getOrPut(style) { UIImpactFeedbackGenerator(style) }
                    .impactOccurredWithIntensity(strength.toDouble())
            }
        }
    }
}

internal class IosHapticEngine(
    private val scope: CoroutineScope,
    private val impact: (UIImpactFeedbackStyle, Float) -> Unit,
) : HapticEngine {
    private var pattern: Job? = null

    override fun play(intensity: HapticIntensity, strength: Float) {
        if (intensity == HapticIntensity.None || strength <= 0f) return
        pattern?.cancel()
        when (intensity) {
            HapticIntensity.None -> Unit
            HapticIntensity.Light -> impact(UIImpactFeedbackStyleLight, strength)
            HapticIntensity.Medium -> impact(UIImpactFeedbackStyleMedium, strength)
            HapticIntensity.Heavy -> impact(UIImpactFeedbackStyleHeavy, strength)
            HapticIntensity.Burst -> {
                impact(UIImpactFeedbackStyleHeavy, strength)
                pattern = scope.launch {
                    delay(100)
                    impact(UIImpactFeedbackStyleMedium, 0.75f * strength)
                    delay(130)
                    impact(UIImpactFeedbackStyleLight, 0.5f * strength)
                    delay(110)
                    impact(UIImpactFeedbackStyleLight, 0.3f * strength)
                }
            }
            HapticIntensity.DoubleSharp -> {
                impact(UIImpactFeedbackStyleRigid, strength)
                pattern = scope.launch {
                    delay(90)
                    impact(UIImpactFeedbackStyleRigid, strength)
                }
            }
        }
    }
}
