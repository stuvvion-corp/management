package org.stuvvion.management.notifications.adapter.input.web.mapper

import org.stuvvion.management.notifications.adapter.input.web.dto.response.DeviceResponse
import org.stuvvion.management.notifications.domain.model.PushDevice

fun PushDevice.toResponse() = DeviceResponse(id, platform.name, label, minSeverity, enabled, token.takeLast(6), createdAt, lastSeenAt)
