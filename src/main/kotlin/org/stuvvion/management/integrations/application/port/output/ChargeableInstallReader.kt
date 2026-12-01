package org.stuvvion.management.integrations.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.integrations.domain.model.ChargeableInstall

interface ChargeableInstallReader {
    /** Instalaciones de (organización, app) activadas antes de `periodEnd` y no desactivadas antes de `periodStart`. */
    suspend fun activeDuring(organizationId: UUID, appKey: String, periodStart: Instant, periodEnd: Instant): List<ChargeableInstall>
}
