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
import org.stuvvion.management.serviceauth.application.port.output.ServiceTokenIssuer
import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

/** Short-lived RS256 token for service accounts. Same signing key as the other Management issuers, distinct `iss`. */
class NimbusServiceTokenIssuer(
    private val keys: JwtKeys,
    private val issuer: String,
    private val audience: String,
    override val ttlSeconds: Long,
    private val clock: Clock,
) : ServiceTokenIssuer {
    private val signer = RSASSASigner(keys.privateKey)

    override fun issue(account: ServiceAccount, scopes: Set<String>): String {
        val now = clock.instant()
        val builder = JWTClaimsSet.Builder()
            .issuer(issuer).subject(account.clientId).audience(audience).jwtID(UUID.randomUUID().toString())
            .issueTime(Date.from(now)).notBeforeTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(ttlSeconds)))
            .claim("scope", scopes.sorted().joinToString(" "))
            .claim("actor_type", "SERVICE")
        account.appKey?.let { builder.claim("app_key", it) }
        return SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(keys.kid).type(JOSEObjectType.JWT).build(), builder.build())
            .apply { sign(signer) }.serialize()
    }
}
