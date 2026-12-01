package org.stuvvion.management.integrations.adapter.input.web.mapper

import org.stuvvion.management.integrations.adapter.input.web.dto.response.InstallEventResponse
import org.stuvvion.management.integrations.domain.model.InstallEvent

fun InstallEvent.toResponse() = InstallEventResponse(id, installId, organizationId, integrationKey, type.name, createdAt)
