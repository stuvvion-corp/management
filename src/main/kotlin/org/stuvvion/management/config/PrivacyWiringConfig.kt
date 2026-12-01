package org.stuvvion.management.config

import java.time.Clock
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.privacy.adapter.output.persistence.R2dbcBreachIncidentRepository
import org.stuvvion.management.privacy.adapter.output.persistence.R2dbcDataSubjectRequestRepository
import org.stuvvion.management.privacy.adapter.output.persistence.R2dbcProcessingActivityRepository
import org.stuvvion.management.privacy.application.service.BreachService
import org.stuvvion.management.privacy.application.service.DataSubjectRequestService
import org.stuvvion.management.privacy.application.service.PrivacyAudit
import org.stuvvion.management.privacy.application.service.PrivacySettings
import org.stuvvion.management.privacy.application.service.ProcessingActivityService
import org.stuvvion.management.shared.application.port.output.TransactionRunner

/** Registros de cumplimiento LOPDP: tratamientos, solicitudes de titulares y brechas. */
@Configuration
class PrivacyWiringConfig {
    @Bean
    fun privacySettings(
        @Value("\${management.privacy.request-due-days:15}") requestDays: Long,
        @Value("\${management.privacy.breach-notify-hours:120}") breachHours: Long,
    ) = PrivacySettings(Duration.ofDays(requestDays), Duration.ofHours(breachHours))

    @Bean fun privacyAudit(audit: AuditRecorder) = PrivacyAudit(audit)

    @Bean
    fun processingActivityService(db: DatabaseClient, audit: PrivacyAudit, tx: TransactionRunner, clock: Clock) =
        ProcessingActivityService(R2dbcProcessingActivityRepository(db), audit, tx, clock)

    @Bean
    fun dataSubjectRequestService(db: DatabaseClient, audit: PrivacyAudit, tx: TransactionRunner, clock: Clock, settings: PrivacySettings) =
        DataSubjectRequestService(R2dbcDataSubjectRequestRepository(db), audit, tx, clock, settings)

    @Bean
    fun breachService(db: DatabaseClient, audit: PrivacyAudit, tx: TransactionRunner, clock: Clock, settings: PrivacySettings) =
        BreachService(R2dbcBreachIncidentRepository(db), audit, tx, clock, settings)
}
