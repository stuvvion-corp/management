package org.stuvvion.management.serviceauth.adapter.output.security

import com.nimbusds.jwt.JWTParser
import java.security.interfaces.RSAPublicKey
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import reactor.core.publisher.Mono

/**
 * Validates signature, issuer, audience and expiry of service-account tokens. Tokens are short-lived (minutes), so disabling an
 * account takes effect at most one TTL later; there is no per-request database lookup on this hot path.
 */
class ServiceJwtDecoder(publicKey: RSAPublicKey, private val issuer: String, audience: String) : ReactiveJwtDecoder {
    private val delegate = NimbusReactiveJwtDecoder.withPublicKey(publicKey).build().apply {
        setJwtValidator(
            DelegatingOAuth2TokenValidator(
                JwtValidators.createDefaultWithIssuer(issuer),
                OAuth2TokenValidator<Jwt> { jwt ->
                    if (jwt.audience?.contains(audience) == true && jwt.getClaimAsString("actor_type") == "SERVICE") OAuth2TokenValidatorResult.success()
                    else OAuth2TokenValidatorResult.failure(OAuth2Error("invalid_token", "wrong audience or actor", null))
                },
            ),
        )
    }

    fun issuedByUs(token: String): Boolean = runCatching { JWTParser.parse(token).jwtClaimsSet.issuer == issuer }.getOrDefault(false)

    override fun decode(token: String): Mono<Jwt> = delegate.decode(token)
}
