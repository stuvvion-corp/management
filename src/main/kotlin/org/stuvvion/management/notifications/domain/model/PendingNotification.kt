package org.stuvvion.management.notifications.domain.model

import java.util.UUID

/** Notificación reclamada para envío (incluye el token, que no sale de este contexto). */
data class PendingNotification(
    val id: UUID,
    val deviceId: UUID,
    val platform: DevicePlatform,
    val token: String,
    val title: String,
    val body: String,
    val data: Map<String, String>,
    val attempts: Int,
)
