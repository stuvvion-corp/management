package org.stuvvion.management.incidents.adapter.input.web.dto.response

data class IncidentPageResponse(val items: List<IncidentResponse>, val nextCursor: String?)
