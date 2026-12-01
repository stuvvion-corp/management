package org.stuvvion.management.adminauth.application.service

import java.time.Clock
import java.time.Duration
import org.stuvvion.management.adminauth.application.port.input.PurgeExpiredAuthData
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.adminauth.application.port.output.OneTimeTokenRepository

/** Retención (minimización): sesiones vencidas/revocadas y tokens de un solo uso no se conservan indefinidamente (contienen IP y agente de usuario). */
class AuthRetentionService(
    private val sessions: AdminSessionRepository,
    private val tokens: OneTimeTokenRepository,
    private val clock: Clock,
    private val sessionRetention: Duration = Duration.ofDays(90),
    private val tokenRetention: Duration = Duration.ofDays(7),
) : PurgeExpiredAuthData {
    override suspend fun purge(): Long = sessions.purge(clock.instant().minus(sessionRetention)) + tokens.purge(clock.instant().minus(tokenRetention))
}
