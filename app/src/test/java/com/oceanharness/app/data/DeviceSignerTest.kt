package com.oceanharness.app.data

import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSignerTest {

    @Test
    fun emptyBodyHashMatchesSha256OfEmptyBytes() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Canonicalizer.bodySha256(ByteArray(0)),
        )
        assertEquals(Canonicalizer.EMPTY_BODY_SHA256, Canonicalizer.bodySha256(null))
        assertEquals(Canonicalizer.sha256Hex(ByteArray(0)), Canonicalizer.EMPTY_BODY_SHA256)
    }

    @Test
    fun requestCanonicalHasExactLineOrderAndNoTrailingNewline() {
        val canonical = Canonicalizer.request(
            method = "post",
            rawPath = "/open/v1/sessions/abc",
            rawQuery = "offset=0&limit=50",
            deviceId = "dev-123",
            timestamp = "1700000000",
            nonce = "bm9uY2U",
            bodySha256 = "abc123",
        )
        assertEquals(
            listOf(
                "OH-REQ-V1",
                "POST",
                "/open/v1/sessions/abc",
                "offset=0&limit=50",
                "dev-123",
                "1700000000",
                "bm9uY2U",
                "abc123",
            ).joinToString("\n"),
            canonical,
        )
        assertFalse(canonical.endsWith("\n"))
        assertEquals(8, canonical.split("\n").size)
    }

    @Test
    fun emptyQueryAndEmptyBodyUseEmptyStringAndEmptyHash() {
        val canonical = Canonicalizer.request(
            method = "GET",
            rawPath = "/open/v1/agents",
            rawQuery = "",
            deviceId = "d",
            timestamp = "1",
            nonce = "n",
        )
        val lines = canonical.split("\n")
        assertEquals("", lines[3])
        assertEquals(Canonicalizer.EMPTY_BODY_SHA256, lines[7])
    }

    @Test
    fun rawQueryFromOkHttpUrlIsPreservedNotReordered() {
        val url = "https://example.com/open/v1/sessions/abc?b=2&a=%E4%B8%AD&b=1".toHttpUrl()
        assertEquals("/open/v1/sessions/abc", url.encodedPath)
        assertEquals("b=2&a=%E4%B8%AD&b=1", url.encodedQuery)
        val canonical = Canonicalizer.request(
            method = "GET",
            rawPath = url.encodedPath,
            rawQuery = url.encodedQuery ?: "",
            deviceId = "d",
            timestamp = "1",
            nonce = "n",
        )
        assertTrue(canonical.contains("\n/open/v1/sessions/abc\nb=2&a=%E4%B8%AD&b=1\n"))
    }

    @Test
    fun bodySha256IsLowercaseHexOfActualBodyBytes() {
        val body = """{"client":"app"}""".toByteArray(Charsets.UTF_8)
        val expected = MessageDigest.getInstance("SHA-256").digest(body)
            .joinToString("") { "%02x".format(it) }
        assertEquals(expected, Canonicalizer.bodySha256(body))
        assertEquals(64, expected.length)
        assertEquals(expected.lowercase(), expected)
    }

    @Test
    fun enrollCanonicalExactLines() {
        val register = Canonicalizer.enroll(
            nonce = "challenge-nonce",
            pubkeyFingerprintHex = "ff00aa",
            client = "app",
            deviceId = "",
        )
        assertEquals("OH-ENROLL-V1\nchallenge-nonce\nff00aa\napp\n", register)
        val token = Canonicalizer.enroll(
            nonce = "challenge-nonce",
            pubkeyFingerprintHex = "ff00aa",
            client = "app",
            deviceId = "dev-9",
        )
        assertEquals("OH-ENROLL-V1\nchallenge-nonce\nff00aa\napp\ndev-9", token)
    }

    @Test
    fun nonceIsBase64UrlWithoutPadding() {
        val nonce = Canonicalizer.newNonce()
        assertTrue(nonce.length == 24)
        assertFalse(nonce.contains("="))
        assertFalse(nonce.contains("+"))
        assertFalse(nonce.contains("/"))
        assertNotEquals(nonce, Canonicalizer.newNonce())
    }

    @Test
    fun jvmP256SignatureVerifiesOverEnrollCanonical() {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"))
        val keyPair = generator.generateKeyPair()
        val spki = keyPair.public.encoded
        val pubkeyB64 = Base64.getEncoder().encodeToString(spki)
        val fingerprint = Canonicalizer.sha256Hex(Base64.getDecoder().decode(pubkeyB64))
        assertEquals(64, fingerprint.length)
        assertEquals(fingerprint.lowercase(), fingerprint)

        val canonical = Canonicalizer.enroll(
            nonce = "server-nonce-xyz",
            pubkeyFingerprintHex = fingerprint,
            client = "app",
            deviceId = "",
        )
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private)
        signer.update(canonical.toByteArray(Charsets.UTF_8))
        val signature = signer.sign()

        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(keyPair.public)
        verifier.update(canonical.toByteArray(Charsets.UTF_8))
        assertTrue(verifier.verify(signature))

        val tampered = Canonicalizer.enroll(
            nonce = "server-nonce-xyz",
            pubkeyFingerprintHex = fingerprint,
            client = "app",
            deviceId = "dev-other",
        )
        val verifier2 = Signature.getInstance("SHA256withECDSA")
        verifier2.initVerify(keyPair.public)
        verifier2.update(tampered.toByteArray(Charsets.UTF_8))
        assertFalse(verifier2.verify(signature))
    }

    @Test
    fun jvmP256SignatureVerifiesOverRequestCanonical() {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"))
        val keyPair = generator.generateKeyPair()
        val body = """{"hello":"world"}""".toByteArray(Charsets.UTF_8)
        val canonical = Canonicalizer.request(
            method = "POST",
            rawPath = "/open/v1/agent/runs",
            rawQuery = "",
            deviceId = "device-1",
            timestamp = "1700000123",
            nonce = Canonicalizer.newNonce(),
            bodySha256 = Canonicalizer.bodySha256(body),
        )
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(keyPair.private)
        signer.update(canonical.toByteArray(Charsets.UTF_8))
        val signature = signer.sign()
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(keyPair.public)
        verifier.update(canonical.toByteArray(Charsets.UTF_8))
        assertTrue(verifier.verify(signature))
    }

    @Test
    fun signingPolicyOnlyAllowsUnsignedEnrollmentPaths() {
        listOf(
            "/account/v1/auth/login",
            "/account/v1/auth/register",
            "/account/v1/auth/code",
            "/account/v1/auth/password/reset",
            "/account/v1/device/login",
            "/account/v1/device/code",
            "/account/v1/device/challenge",
            "/account/v1/device/register",
            "/account/v1/device/token",
            "/open/v1/health",
        ).forEach { path ->
            assertFalse("$path should be unsigned", SigningPolicy.requiresSignature(path))
        }
        listOf(
            "/account/v1/auth/refresh",
            "/account/v1/auth/logout",
            "/account/v1/auth/me",
            "/account/v1/auth/password",
            "/account/v1/devices",
            "/account/v1/devices/abc",
            "/account/v1/devices/events",
            "/account/v1/devices/read",
            "/account/v1/ws-ticket",
            "/open/v1/agents",
            "/open/v1/agent/runs",
            "/open/v1/sessions/abc/messages",
            "/v1/collab/state",
        ).forEach { path ->
            assertTrue("$path should be signed", SigningPolicy.requiresSignature(path))
        }
    }
}
