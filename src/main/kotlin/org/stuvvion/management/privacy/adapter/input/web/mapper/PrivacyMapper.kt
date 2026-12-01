package org.stuvvion.management.privacy.adapter.input.web.mapper

import java.time.Instant
import org.stuvvion.management.privacy.adapter.input.web.dto.request.ProcessingActivityRequest
import org.stuvvion.management.privacy.adapter.input.web.dto.response.BreachResponse
import org.stuvvion.management.privacy.adapter.input.web.dto.response.ProcessingActivityResponse
import org.stuvvion.management.privacy.adapter.input.web.dto.response.SubjectRequestResponse
import org.stuvvion.management.privacy.application.command.SaveProcessingActivityCommand
import org.stuvvion.management.privacy.domain.model.BreachIncident
import org.stuvvion.management.privacy.domain.model.DataSubjectRequest
import org.stuvvion.management.privacy.domain.model.ProcessingActivity

object PrivacyMapper {
    fun toCommand(r: ProcessingActivityRequest) = SaveProcessingActivityCommand(
        r.name, r.purpose, r.legalBasis, r.dataCategories, r.dataSubjects, r.recipients, r.processors, r.retentionPeriod,
        r.internationalTransfers, r.securityMeasures, r.owner, r.active,
    )

    fun toResponse(p: ProcessingActivity) = ProcessingActivityResponse(
        p.id, p.name, p.purpose, p.legalBasis.name, p.dataCategories, p.dataSubjects, p.recipients, p.processors, p.retentionPeriod,
        p.internationalTransfers, p.securityMeasures, p.owner, p.active, p.updatedAt,
    )

    fun toResponse(s: DataSubjectRequest, now: Instant) = SubjectRequestResponse(
        s.id, s.type.name, s.status.name, s.subjectContact, s.organizationId, s.description, s.receivedAt, s.dueAt, s.isOverdue(now),
        s.completedAt, s.resolution, s.handledBy,
    )

    fun toResponse(b: BreachIncident, now: Instant) = BreachResponse(
        b.id, b.title, b.description, b.severity.name, b.status.name, b.detectedAt, b.dataCategories, b.affectedSubjectsEstimate,
        b.authorityNotificationDueAt, b.authorityDeadlineMissed(now), b.authorityNotifiedAt, b.subjectsNotifiedAt, b.containment, b.rootCause, b.reportedBy,
    )
}
