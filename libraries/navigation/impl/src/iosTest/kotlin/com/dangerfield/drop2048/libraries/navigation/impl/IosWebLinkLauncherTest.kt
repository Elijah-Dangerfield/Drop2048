package com.dangerfield.drop2048.libraries.navigation.impl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IosWebLinkLauncherTest {

    @Test
    fun opensLegalLinksDirectly() {
        val opened = mutableListOf<String>()
        val launcher = IosWebLinkLauncher { opened += requireNotNull(it.absoluteString) }
        val links = listOf(
            "https://nightjarlabs.llc/doublestack/privacy",
            "https://nightjarlabs.llc/doublestack/terms",
        )

        links.forEach { launcher.open(it).getOrThrow() }

        assertEquals(links, opened)
    }

    @Test
    fun rejectsInvalidWebLinks() {
        var calls = 0
        val launcher = IosWebLinkLauncher { calls++ }

        for (url in listOf("/relative", "https://", "file:///private/test")) {
            assertTrue(launcher.open(url).isFailure, url)
        }
        assertEquals(0, calls)
    }
}
