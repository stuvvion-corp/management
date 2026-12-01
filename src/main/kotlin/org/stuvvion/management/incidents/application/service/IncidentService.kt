package org.stuvvion.management.incidents.application.service

import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.incidents.application.command.AlertCommand
import org.stuvvion.management.incidents.application.command.CreateIncidentCommand
import org.stuvvion.management.incidents.application.port.input.AssignIncident
import org.stuvvion.management.incidents.application.port.input.CommentIncident
import org.stuvvion.management.incidents.application.port.input.CreateIncident
import org.stuvvion.management.incidents.application.port.input.GetIncident
import org.stuvvion.management.incidents.application.port.input.IngestAlerts
import org.stuvvion.management.incidents.application.port.input.ListIncidents
import org.stuvvion.management.incidents.application.port.input.TransitionIncident
import org.stuvvion.management.incidents.application.port.output.IncidentReader
import org.stuvvion.management.incidents.application.port.output.IncidentRepository
import org.stuvvion.management.incidents.application.query.IncidentCursor
import org.stuvvion.management.incidents.application.query.ListIncidentsQuery
import org.stuvvion.management.incidents.application.result.AlertIngestResult
import org.stuvvion.management.incidents.application.result.IncidentDetail
import org.stuvvion.management.incidents.application.result.IncidentPage
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentEvent
import org.stuvvion.management.incidents.domain.model.IncidentEventType
import org.stuvvion.management.incidents.domain.model.IncidentSource
import org.stuvvion.management.incidents.domain.model.IncidentStatus
import org.stuvvion.management.incidents.domain.service.AlertSeverityMapper
import org.stuvvion.management.notifications.api.PushNotifier
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

class IncidentService(
    private val repository: IncidentRepository,
    private val reader: IncidentReader,
    private val notifier: PushNotifier,
    private val organizations: OrganizationLookup,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : CreateIncident, GetIncident, ListIncidents, AssignIncident, TransitionIncident, CommentIncident, IngestAlerts {

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    override suspend fun create(command: CreateIncidentCommand, actor: Actor, correlationId: String?): Incident {
        command.organizationId?.let { if (!organizations.exists(it)) throw NotFoundException("organization") }
        val now = now()
        val incident = Incident.open(
            Uuid7.next(now), command.title, command.description, command.severity, command.appKey, command.organizationId,
            IncidentSource.MANUAL, null, actor.id, now,
        )
        return tx.inTransaction { openAndNotify(incident, actor, correlationId, "incident.create") }
    }

    override suspend fun ingest(alerts: List<AlertCommand>, actor: Actor, correlationId: String?): AlertIngestResult {
        if (alerts.size > MAX_ALERTS) throw InvalidInputException("too many alerts in one request")
        var created = 0; var updated = 0; var ignored = 0
        for (alert in alerts) {
            if (alert.fingerprint.isBlank()) { ignored++; continue }
            val outcome = tx.inTransaction { handleAlert(alert, actor, correlationId) }
            when (outcome) { Outcome.CREATED -> created++; Outcome.UPDATED -> updated++; Outcome.IGNORED -> ignored++ }
        }
        return AlertIngestResult(created, updated, ignored)
    }

    private enum class Outcome { CREATED, UPDATED, IGNORED }

    private suspend fun handleAlert(alert: AlertCommand, actor: Actor, correlationId: String?): Outcome {
        val now = now()
        val existing = repository.findOpenByFingerprint(alert.fingerprint)
        if (existing != null) {
            repository.appendEvent(
                IncidentEvent(
                    Uuid7.next(now), existing.id, if (alert.firing) IncidentEventType.ALERT_REPEAT else IncidentEventType.ALERT_RESOLVED,
                    actor.id, if (alert.firing) "alert still firing" else "alert resolved at source", null, null, now,
                ),
            )
            return Outcome.UPDATED
        }
        if (!alert.firing) return Outcome.IGNORED // resolución de una alerta que nunca abrió incidente
        val title = listOfNotNull(alert.alertName.takeIf { it.isNotBlank() }, alert.summary).joinToString(": ").take(200).ifBlank { "Alert" }
        val incident = Incident.open(
            Uuid7.next(now), title, alert.description, AlertSeverityMapper.map(alert.severityLabel), alert.appKey, null,
            IncidentSource.ALERTMANAGER, alert.fingerprint, actor.id, now,
        )
        openAndNotify(incident, actor, correlationId, "incident.alert.create")
        return Outcome.CREATED
    }

    private suspend fun openAndNotify(incident: Incident, actor: Actor, correlationId: String?, action: String): Incident {
        if (!repository.insert(incident)) throw ConflictException("an open incident already exists for this alert")
        repository.appendEvent(IncidentEvent(Uuid7.next(incident.createdAt), incident.id, IncidentEventType.CREATED, actor.id, null, null, IncidentStatus.OPEN, incident.createdAt))
        record(incident, actor, action, correlationId, mapOf("severity" to incident.severity.name, "source" to incident.source.name))
        if (incident.severity.pages) notifier.notifyAlert("incident", incident.severity.level, incident.id)
        return incident
    }

    override suspend fun get(id: UUID): IncidentDetail {
        val incident = reader.findById(id) ?: throw NotFoundException("incident")
        return IncidentDetail(incident, reader.events(id, MAX_EVENTS))
    }

    override suspend fun list(query: ListIncidentsQuery): IncidentPage {
        val limit = query.limit.coerceIn(1, MAX_PAGE)
        val rows = reader.list(query.copy(limit = limit + 1))
        val items = rows.take(limit)
        return IncidentPage(items, if (rows.size > limit) items.last().let { IncidentCursor(it.createdAt, it.id) } else null)
    }

    override suspend fun assign(id: UUID, assignee: String, expectedVersion: Long, actor: Actor, correlationId: String?): Incident {
        val now = now()
        return tx.inTransaction {
            val current = load(id, expectedVersion)
            val changed = current.assign(assignee, now)
            val saved = repository.update(changed, expectedVersion) ?: throw ConflictException("incident was modified by someone else")
            repository.appendEvent(IncidentEvent(Uuid7.next(now), id, IncidentEventType.ASSIGNED, actor.id, saved.assignedTo, null, null, now))
            record(saved, actor, "incident.assign", correlationId, mapOf("assignee" to (saved.assignedTo ?: "")))
            saved
        }
    }

    override suspend fun transition(id: UUID, to: IncidentStatus, note: String?, expectedVersion: Long, actor: Actor, correlationId: String?): Incident {
        val now = now()
        return tx.inTransaction {
            val current = load(id, expectedVersion)
            val saved = repository.update(current.transition(to, now), expectedVersion) ?: throw ConflictException("incident was modified by someone else")
            repository.appendEvent(IncidentEvent(Uuid7.next(now), id, IncidentEventType.STATUS_CHANGED, actor.id, note?.trim()?.take(2000), current.status, to, now))
            record(saved, actor, "incident.status.${to.name.lowercase()}", correlationId, mapOf("from" to current.status.name, "to" to to.name))
            saved
        }
    }

    override suspend fun comment(id: UUID, body: String, actor: Actor, correlationId: String?): IncidentEvent {
        val text = body.trim()
        if (text.isEmpty() || text.length > 2000) throw InvalidInputException("comment must have 1-2000 characters")
        val now = now()
        return tx.inTransaction {
            val incident = repository.findById(id) ?: throw NotFoundException("incident")
            val event = IncidentEvent(Uuid7.next(now), id, IncidentEventType.COMMENT, actor.id, text, null, null, now)
            repository.appendEvent(event)
            record(incident, actor, "incident.comment", correlationId, emptyMap())
            event
        }
    }

    private suspend fun load(id: UUID, expectedVersion: Long): Incident {
        val current = repository.findById(id) ?: throw NotFoundException("incident")
        if (current.version != expectedVersion) throw ConflictException("incident was modified by someone else")
        return current
    }

    private suspend fun record(i: Incident, actor: Actor, action: String, correlationId: String?, extra: Map<String, String>) =
        audit.record(
            AuditRecord(
                actor = actor, action = action, targetType = "incident", targetId = i.id.toString(), organizationId = i.organizationId,
                outcome = AuditOutcome.SUCCESS, correlationId = correlationId, metadata = extra,
            ),
        )

    private companion object {
        const val MAX_PAGE = 200
        const val MAX_EVENTS = 500
        const val MAX_ALERTS = 100
    }
}
