package com.dangerfield.drop2048.features.gate

import com.dangerfield.drop2048.libraries.core.BuildInfo
import com.dangerfield.drop2048.libraries.core.Platform

/**
 * Where "Update" sends the player.
 *
 * **Not remote config**, unlike almost everything else the gates read. Changing
 * where the app is listed is a store operation, not a live-ops one, and a
 * force-update wall whose only button is driven by the same config that raised
 * the wall has one failure mode too many.
 */
object StoreListing {
    const val AppStoreId: String = "6814213924"

    fun url(): String = when (BuildInfo.platform) {
        Platform.Android -> "https://play.google.com/store/apps/details?id=${BuildInfo.applicationId}"
        Platform.iOS -> "https://apps.apple.com/app/id$AppStoreId"
    }
}
