package org.stuvvion.management.tenantauth.adapter.output.security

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
import org.stuvvion.management.tenantauth.application.port.output.TenantAccessTokenIssuer
import org.stuvvion.management.tenantauth.domain.model.TenantUser

/**
 * Access token de corta vida del CLIENTE (RS256, mismo par de claves que el de administradores pero OTRO `iss`).
 * `org_id` ata el token a su organización; `scope` solo contiene `tenant:*`, por lo que no abre ningún endpoint de plataforma.
 */
class NimbusTenantAccessTokenIssuer(
    private val keys: JwtKeys,
    private val issuer: String,
    private val audience: String,
    override val ttlSeconds: Long,
    private val clock: Clock,
) : TenantAccessTokenIssuer {
    private val signer = RSASSASigner(keys.privateKey)

    override fun issue(user: TenantUser, sessionId: UUID, scopes: Set<String>): String {
        val now = clock.instant()
        val claims = JWTClaimsSet.Builder()
            .issuer(issuer).subject(user.id.toString()).audience(audience)
            .jwtID(UUID.randomUUID().toString())
            .issueTime(Date.from(now)).notBeforeTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(ttlSeconds)))
            .claim("sid", sessionId.toString())
            .claim("actor_type", "TENANT_USER")
            .claim("org_id", user.organizationId.toString())
            .claim("role", user.role.name)
            .claim("email_verified", user.emailVerified)
            .claim("scope", scopes.sorted().joinToString(" "))
            .build()
        return SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(keys.kid).type(JOSEObjectType.JWT).build(), claims).apply { sign(signer) }.serialize()
    }
}
