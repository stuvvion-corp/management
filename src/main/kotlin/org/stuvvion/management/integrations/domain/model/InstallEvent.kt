package org.stuvvion.management.integrations.domain.model

import java.time.Instant
import java.util.UUID

/** Qué debe hacer la aplicación: ACTIVATED → habilitar; DISABLED → revocar tokens/webhooks y cancelar tareas pendientes; REJECTED → nada. */
data class InstallEvent(
    val id: UUID,
    val installId: UUID,
    val organizationId: UUID,
    val appKey: String,
    val integrationKey: String,
    val type: InstallEventType,
    val createdAt: Instant,
)
