package org.stuvvion.management.adminauth.adapter.output.security

import com.nimbusds.jwt.JWTParser
import java.security.interfaces.RSAPublicKey
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.reactor.mono
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import reactor.core.publisher.Mono
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository

/**
 * Decodificador de los tokens que emite Management a sus administradores. Además de firma/emisor/audiencia/vigencia,
 * exige que la sesión (`sid`) siga activa: así el logout y la revocación surten efecto de inmediato, no al vencer el token.
 */
class AdminJwtDecoder(
    publicKey: RSAPublicKey,
    private val issuer: String,
    audience: String,
    private val sessions: AdminSessionRepository,
    private val clock: Clock,
) : ReactiveJwtDecoder {
    private val delegate = NimbusReactiveJwtDecoder.withPublicKey(publicKey).build().apply {
        setJwtValidator(
            DelegatingOAuth2TokenValidator(
                JwtValidators.createDefaultWithIssuer(issuer),
                OAuth2TokenValidator<Jwt> { jwt ->
                    if (jwt.audience?.contains(audience) == true) OAuth2TokenValidatorResult.success()
                    else OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", "wrong audience", null))
                },
            ),
        )
    }

    fun issuedByUs(token: String): Boolean = runCatching { JWTParser.parse(token).jwtClaimsSet.issuer == issuer }.getOrDefault(false)

    override fun decode(token: String): Mono<Jwt> = delegate.decode(token).flatMap { jwt ->
        val sid = runCatching { UUID.fromString(jwt.getClaimAsString("sid")) }.getOrNull()
            ?: return@flatMap Mono.error<Jwt>(BadJwtException("missing session"))
        mono { sessions.isActive(sid, clock.instant()) }.flatMap { active ->
            if (active) Mono.just(jwt) else Mono.error(BadJwtException("session revoked"))
        }
    }
}
