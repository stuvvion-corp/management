package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.credentials.adapter.output.environment.SpringBootstrapValues
import org.stuvvion.management.credentials.adapter.output.persistence.R2dbcCredentialStore
import org.stuvvion.management.credentials.adapter.output.security.AesGcmCredentialCipher
import org.stuvvion.management.credentials.api.CredentialContributor
import org.stuvvion.management.credentials.application.port.output.CredentialCipher
import org.stuvvion.management.credentials.application.service.CredentialService
import org.stuvvion.management.shared.application.port.output.TransactionRunner

/**
 * Credentials area: integration settings and secrets managed from Manager with an audit trail. The `.env` only bootstraps them.
 * Secrets are encrypted with a key derived from CREDENTIALS_ENCRYPTION_KEY (falls back to ADMIN_MFA_ENCRYPTION_KEY, with a
 * different derived key, so existing deployments keep working).
 */
@Configuration
class CredentialsWiringConfig {
    private val log = LoggerFactory.getLogger(CredentialsWiringConfig::class.java)

    @Bean
    fun credentialCipher(
        @Value("\${management.credentials.encryption-key:}") key: String,
        @Value("\${management.credentials.encryption-key-id:}") keyId: String,
        @Value("\${management.credentials.previous-encryption-key:}") previousKey: String,
        @Value("\${management.credentials.previous-encryption-key-id:}") previousKeyId: String,
        @Value("\${management.adminauth.mfa-encryption-key:}") mfaKey: String,
    ): CredentialCipher {
        val previous = if (previousKey.isNotBlank() && previousKeyId.isNotBlank()) mapOf(previousKeyId to previousKey) else emptyMap()
        return when {
            key.isNotBlank() -> AesGcmCredentialCipher(keyId.ifBlank { "k1" }, key, previous)
            mfaKey.isNotBlank() -> {
                log.warn("CREDENTIALS_ENCRYPTION_KEY is empty: credentials are encrypted with a key derived from ADMIN_MFA_ENCRYPTION_KEY. Set a dedicated key.")
                AesGcmCredentialCipher("mfa", mfaKey, previous)
            }
            else -> {
                log.warn("No credentials encryption key: using an ephemeral key. Development only; saved secrets become unreadable after a restart.")
                AesGcmCredentialCipher("ephemeral", java.util.Base64.getEncoder().encodeToString(ByteArray(32).also(java.security.SecureRandom()::nextBytes)), previous)
            }
        }
    }

    @Bean
    fun credentialService(
        contributors: List<CredentialContributor>, db: DatabaseClient, cipher: CredentialCipher, env: Environment,
        audit: AuditRecorder, tx: TransactionRunner, clock: Clock,
        @Value("\${management.credentials.cache-seconds:30}") cacheSeconds: Long,
    ) = CredentialService(contributors, R2dbcCredentialStore(db), cipher, SpringBootstrapValues(env), audit, tx, clock, Duration.ofSeconds(cacheSeconds))
}
