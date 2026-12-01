package org.stuvvion.management.adminauth.adapter.output.security

import com.nimbusds.jose.JOSEObjectType
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import java.time.Clock
import java.util.Date
import java.util.UUID
import org.stuvvion.management.adminauth.application.port.output.AccessTokenIssuer
import org.stuvvion.management.adminauth.domain.model.AdminUser

/**
 * Access token de corta vida (RS256). Lleva los roles en `realm_access.roles` para que el mismo conversor de autoridades
 * de SecurityConfig los traduzca a scopes; `sid` liga el token a su sesión para poder revocarla al instante.
 */
class NimbusAccessTokenIssuer(
    private val keys: JwtKeys,
    private val issuer: String,
    private val audience: String,
    override val ttlSeconds: Long,
    private val clock: Clock,
) : AccessTokenIssuer {
    private val signer = RSASSASigner(keys.privateKey)

    override fun issue(user: AdminUser, sessionId: UUID): String {
        val now = clock.instant()
        val claims = JWTClaimsSet.Builder()
            .issuer(issuer).subject(user.id.toString()).audience(audience)
            .jwtID(UUID.randomUUID().toString())
            .issueTime(Date.from(now)).notBeforeTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(ttlSeconds)))
            .claim("sid", sessionId.toString())
            .claim("actor_type", "PLATFORM_USER")
            .claim("realm_access", mapOf("roles" to user.roles.sorted()))
            .claim("mfa", user.mfaEnabled)
            .build()
        return SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(keys.kid).type(JOSEObjectType.JWT).build(), claims).apply { sign(signer) }.serialize()
    }
}
