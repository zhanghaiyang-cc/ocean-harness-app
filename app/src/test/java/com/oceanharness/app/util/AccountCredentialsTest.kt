package com.oceanharness.app.util

import com.oceanharness.app.data.Credentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountCredentialsTest {

    @Test
    fun keyModeDerivesUserIdAndNamespaceFromKey() {
        val creds = Credentials(baseUrl = "https://example.com:8088", apiKey = "oh_abc123")
        assertFalse(creds.isAccount)
        assertEquals(userIdForKey("oh_abc123"), creds.resolveUserId)
        assertEquals(userIdForKey("oh_abc123"), creds.namespace)
    }

    @Test
    fun accountModeUsesServerUserIdAndSeparateNamespace() {
        val creds = Credentials(
            baseUrl = "https://example.com:8088",
            accessToken = "ohu_token",
            userId = "u_0123456789abcdef0123456789abcdef",
            tokenExpiresAt = 1234L,
        )
        assertTrue(creds.isAccount)
        assertEquals("u_0123456789abcdef0123456789abcdef", creds.resolveUserId)
        assertEquals("acct:u_0123456789abcdef0123456789abcdef", creds.namespace)
    }

    @Test
    fun accountCredentialsOverrideStaleKey() {
        val creds = Credentials(
            baseUrl = "https://example.com:8088",
            apiKey = "oh_old",
            accessToken = "ohu_token",
            userId = "u_x",
        )
        assertTrue(creds.isAccount)
        assertEquals("u_x", creds.resolveUserId)
    }
}
