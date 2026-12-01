package org.stuvvion.management.notifications.application.port.output

import org.stuvvion.management.notifications.domain.model.PendingNotification
import org.stuvvion.management.notifications.domain.model.PushOutcome

interface PushGateway {
    suspend fun send(notification: PendingNotification): PushOutcome
}
