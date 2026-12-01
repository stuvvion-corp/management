package org.stuvvion.management.incidents.adapter.input.web.dto.response

data class IncidentDetailResponse(val incident: IncidentResponse, val events: List<IncidentEventResponse>)
