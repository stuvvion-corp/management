package org.stuvvion.management.serviceauth.adapter.output.security

import com.nimbusds.jose.JOSEObjectType
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import java.time.Clock
import java.util.Date
import java.util.UUID
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.serviceauth.api.OrganizationTokens

class NimbusOrganizationTokens(
    private val keys: JwtKeys,
    private val issuer: String,
    private val audience: String,
    private val subject: String,
    private val clock: Clock,
) : OrganizationTokens {
    private val signer = RSASSASigner(keys.privateKey)

    override val ttlSeconds = TTL_SECONDS

    override fun issueFor(organizationId: UUID, subject: String?): String {
        val now = clock.instant()
        val claims = JWTClaimsSet.Builder()
            .issuer(issuer).subject(subject ?: this.subject).audience(audience).jwtID(UUID.randomUUID().toString())
            .issueTime(Date.from(now)).notBeforeTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(TTL_SECONDS)))
            .claim("actor_type", "SERVICE").claim("org_id", organizationId.toString())
            .build()
        return SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(keys.kid).type(JOSEObjectType.JWT).build(), claims)
            .apply { sign(signer) }.serialize()
    }

    private companion object { const val TTL_SECONDS = 120L }
}
