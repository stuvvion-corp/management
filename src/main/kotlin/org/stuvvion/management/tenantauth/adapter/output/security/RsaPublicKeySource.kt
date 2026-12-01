package org.stuvvion.management.tenantauth.adapter.output.security

import java.math.BigInteger
import java.util.Base64
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.tenantauth.application.port.output.PublicKeySource

class RsaPublicKeySource(private val keys: JwtKeys) : PublicKeySource {
    private val b64 = Base64.getUrlEncoder().withoutPadding()

    override fun publicJwks(): List<Map<String, String>> = listOf(
        mapOf("kty" to "RSA", "use" to "sig", "alg" to "RS256", "kid" to keys.kid, "n" to b64.encodeToString(unsigned(keys.publicKey.modulus)), "e" to b64.encodeToString(unsigned(keys.publicKey.publicExponent))),
    )

    /** BigInteger.toByteArray() antepone un 0x00 de signo que JWK no admite. */
    private fun unsigned(v: BigInteger): ByteArray = v.toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
}
