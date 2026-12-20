package com.dangerfield.drop2048.libraries.navigation.impl

import com.dangerfield.drop2048.libraries.core.Catching
import com.dangerfield.drop2048.libraries.core.logging.KLog
import com.dangerfield.drop2048.libraries.navigation.WebLinkLauncher
import me.tatarka.inject.annotations.Inject
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import software.amazon.lastmile.kotlin.inject.anvil.AppScope
import software.amazon.lastmile.kotlin.inject.anvil.ContributesBinding
import software.amazon.lastmile.kotlin.inject.anvil.SingleIn

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class IosWebLinkLauncher internal constructor(
    private val openUrl: (NSURL) -> Unit,
) : WebLinkLauncher {

    @Inject
    constructor() : this({ target ->
        UIApplication.sharedApplication.openURL(
            url = target,
            options = emptyMap<Any?, Any?>(),
            completionHandler = { opened ->
                if (!opened) KLog.w { "iOS could not open a link to ${target.host}" }
            },
        )
    })

    override fun open(url: String): Catching<Unit> = Catching {
        val target = requireNotNull(NSURL.URLWithString(url))
        require(target.scheme?.lowercase() in setOf("http", "https") && !target.host.isNullOrBlank()) {
            "Expected a web URL"
        }
        openUrl(target)
    }
}
