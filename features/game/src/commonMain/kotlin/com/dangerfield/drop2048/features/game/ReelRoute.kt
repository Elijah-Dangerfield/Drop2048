package com.dangerfield.drop2048.features.game

import com.dangerfield.drop2048.libraries.core.BuildInfo
import com.dangerfield.drop2048.libraries.navigation.Route
import kotlinx.serialization.Serializable

/** Plays the store preview's four scenes so a phone can record its own screen. */
@Serializable
class ReelRoute : Route()

/**
 * Whether this build has [ReelRoute] at all. The build players get does not: the
 * menu row is hidden and the destination is never registered.
 */
fun hasReel(releaseChannel: String = BuildInfo.releaseChannel): Boolean = releaseChannel != "store"
