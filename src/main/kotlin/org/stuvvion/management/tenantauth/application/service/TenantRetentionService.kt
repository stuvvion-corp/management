package org.stuvvion.management.tenantauth.application.service

import java.time.Clock
import java.time.Duration
import org.stuvvion.management.tenantauth.application.port.input.PurgeExpiredTenantAuthData
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository

/** Minimización: sesiones (IP, agente) y tokens de un solo uso vencidos no se conservan indefinidamente. */
class TenantRetentionService(
    private val sessions: TenantSessionRepository,
    private val tokens: TenantTokenRepository,
    private val clock: Clock,
    private val sessionRetention: Duration = Duration.ofDays(90),
    private val tokenRetention: Duration = Duration.ofDays(7),
) : PurgeExpiredTenantAuthData {
    override suspend fun purge(): Long = sessions.purge(clock.instant().minus(sessionRetention)) + tokens.purge(clock.instant().minus(tokenRetention))
}
