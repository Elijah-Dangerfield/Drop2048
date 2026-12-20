package com.dangerfield.drop2048.libraries.core

import me.tatarka.inject.annotations.Inject
import software.amazon.lastmile.kotlin.inject.anvil.AppScope
import software.amazon.lastmile.kotlin.inject.anvil.ContributesBinding
import software.amazon.lastmile.kotlin.inject.anvil.SingleIn

interface ShakeMessageProvider {
    fun getMessage(context: ShakeMessageContext): ShakeMessage
}

data class ShakeMessageContext(
    val shakeCount: Int = 0,
    val intensity: ShakeIntensity = ShakeIntensity.NORMAL,
    val isLateNight: Boolean = false,
    val isFirstSession: Boolean = false,
    val userName: String? = null,
)

data class ShakeMessage(
    val headline: String,
    val subtext: String? = null,
)

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ShakeMessageProviderImpl : ShakeMessageProvider {
    override fun getMessage(context: ShakeMessageContext) = ShakeMessage("Found a bug?")
}
