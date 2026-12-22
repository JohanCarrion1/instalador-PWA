package com.johancarrion.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentBlockerTest {
    @Test
    fun matchesDomainsAndSubdomainsWithExceptions() {
        val rules = ContentBlocker.readRules(
            """
            0.0.0.0 ads.example.net tracking.example.net
            ||promo.example.org^
            @@||checkout.ads.example.net^
            ! comment
            ||ignored.example.org^${'$'}script
            """.trimIndent().byteInputStream()
        )
        val blocker = ContentBlocker(rules)
        assertTrue(blocker.blocks("s.ads.example.net"))
        assertTrue(blocker.blocks("tracking.example.net"))
        assertTrue(blocker.blocks("promo.example.org"))
        assertTrue(blocker.blocks("pagead2.googlesyndication.com"))
        assertFalse(blocker.blocks("checkout.ads.example.net"))
        assertFalse(blocker.blocks("notads.example.net"))
        assertFalse(blocker.blocks("ignored.example.org"))
    }
}
