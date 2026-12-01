package org.stuvvion.management.tenantauth

import java.math.BigInteger
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.tenantauth.adapter.output.security.RsaPublicKeySource
import org.stuvvion.management.tenantauth.application.service.TokenKeyDirectoryService

class JwksTest {
    private val keys = JwtKeys.ephemeral()
    private val jwks = TokenKeyDirectoryService(RsaPublicKeySource(keys)).jwks()

    @Suppress("UNCHECKED_CAST")
    private val key = (jwks["keys"] as List<Map<String, String>>).single()

    @Test fun `publishes the signing key with kid, RS256 and sig use`() {
        assertEquals("RSA", key["kty"]); assertEquals("RS256", key["alg"]); assertEquals("sig", key["use"]); assertEquals(keys.kid, key["kid"])
    }

    @Test fun `modulus and exponent round-trip to the real public key (no sign byte)`() {
        val n = BigInteger(1, Base64.getUrlDecoder().decode(key.getValue("n")))
        val e = BigInteger(1, Base64.getUrlDecoder().decode(key.getValue("e")))
        assertEquals(keys.publicKey.modulus, n)
        assertEquals(keys.publicKey.publicExponent, e)
        assertEquals(2048 / 8, Base64.getUrlDecoder().decode(key.getValue("n")).size)
    }

    @Test fun `never exposes private key material`() {
        assertTrue(key.keys.all { it in setOf("kty", "use", "alg", "kid", "n", "e") })
        assertFalse(key.containsKey("d")); assertFalse(key.containsKey("p")); assertFalse(key.containsKey("q"))
    }
}
