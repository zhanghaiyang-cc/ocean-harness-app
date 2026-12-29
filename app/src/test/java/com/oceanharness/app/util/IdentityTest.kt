package com.oceanharness.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityTest {

    @Test
    fun userIdIsStableAndTrimmed() {
        val a = userIdForKey(" oh_abc123 ")
        val b = userIdForKey("oh_abc123")
        assertEquals(a, b)
        assertTrue(a.startsWith("ohapp_"))
        assertEquals(46, a.length)
    }

    @Test
    fun differentKeysProduceDifferentUsers() {
        assertNotEquals(userIdForKey("oh_one"), userIdForKey("oh_two"))
    }

    @Test
    fun normalizeBaseUrlAcceptsRootOrOpenPrefix() {
        assertEquals(
            "https://example.com:8088",
            normalizeBaseUrl("https://example.com:8088/open/v1/"),
        )
        assertEquals(
            "https://example.com:8088",
            normalizeBaseUrl("https://example.com:8088/"),
        )
    }

    @Test
    fun keyPrefixIsMasked() {
        assertEquals("oh_123456789…", keyPrefix("oh_1234567890abcdef"))
        assertEquals("short", keyPrefix("short"))
    }
}