package org.stuvvion.management.notifications.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.notifications.domain.model.PendingNotification

interface NotificationOutbox {
    /** Una fila por dispositivo habilitado cuyo umbral alcanza la severidad. Devuelve cuántas encoló. */
    suspend fun enqueueForSeverity(severity: Int, title: String, body: String, data: Map<String, String>, now: Instant): Long
    /** Reclama filas vencidas con arrendamiento (SKIP LOCKED) e incrementa `attempts`. */
    suspend fun claimDue(now: Instant, limit: Int, leaseUntil: Instant): List<PendingNotification>
    suspend fun markSent(id: UUID, now: Instant)
    suspend fun markRetry(id: UUID, nextAttemptAt: Instant, error: String)
    suspend fun markDead(id: UUID, error: String)
    suspend fun purge(sentBefore: Instant, deadBefore: Instant): Long
}
