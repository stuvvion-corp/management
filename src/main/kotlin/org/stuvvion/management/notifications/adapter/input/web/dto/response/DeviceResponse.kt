package org.stuvvion.management.notifications.adapter.input.web.dto.response

import java.time.Instant
import java.util.UUID

/** El token nunca se devuelve completo: solo un sufijo para reconocer el dispositivo. */
data class DeviceResponse(
    val id: UUID,
    val platform: String,
    val label: String?,
    val minSeverity: Int,
    val enabled: Boolean,
    val tokenSuffix: String,
    val createdAt: Instant,
    val lastSeenAt: Instant,
)
