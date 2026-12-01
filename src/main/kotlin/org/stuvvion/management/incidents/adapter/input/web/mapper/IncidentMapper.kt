package org.stuvvion.management.incidents.adapter.input.web.mapper

import org.stuvvion.management.incidents.adapter.input.web.dto.request.AlertmanagerAlertRequest
import org.stuvvion.management.incidents.adapter.input.web.dto.response.IncidentDetailResponse
import org.stuvvion.management.incidents.adapter.input.web.dto.response.IncidentEventResponse
import org.stuvvion.management.incidents.adapter.input.web.dto.response.IncidentResponse
import org.stuvvion.management.incidents.application.command.AlertCommand
import org.stuvvion.management.incidents.application.result.IncidentDetail
import org.stuvvion.management.incidents.domain.model.Incident
import org.stuvvion.management.incidents.domain.model.IncidentEvent

private val APP_KEY = Regex("^[a-z][a-z0-9-]{1,39}$")

fun Incident.toResponse() = IncidentResponse(
    id, title, description, severity.name, status.name, appKey, organizationId, source.name, assignedTo, createdBy, createdAt, updatedAt,
    acknowledgedAt, resolvedAt, version,
)

fun IncidentEvent.toResponse() = IncidentEventResponse(id, type.name, author, body, fromStatus?.name, toStatus?.name, createdAt)

fun IncidentDetail.toResponse() = IncidentDetailResponse(incident.toResponse(), events.map { it.toResponse() })

fun AlertmanagerAlertRequest.toCommand() = AlertCommand(
    firing = status?.lowercase() != "resolved",
    fingerprint = fingerprint.orEmpty().take(100),
    alertName = labels?.get("alertname").orEmpty().take(100),
    severityLabel = labels?.get("severity"),
    appKey = labels?.get("app")?.takeIf { APP_KEY.matches(it) },
    summary = annotations?.get("summary")?.take(150),
    description = annotations?.get("description")?.take(2000),
)
