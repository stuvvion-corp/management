package org.stuvvion.management.notifications.adapter.output.push

import org.slf4j.LoggerFactory
import org.stuvvion.management.notifications.application.port.output.PushGateway
import org.stuvvion.management.notifications.domain.model.PendingNotification
import org.stuvvion.management.notifications.domain.model.PushOutcome

/** Desarrollo: no envía nada; registra que habría enviado (jamás el token). */
class LoggingPushGateway : PushGateway {
    private val log = LoggerFactory.getLogger(LoggingPushGateway::class.java)

    override suspend fun send(notification: PendingNotification): PushOutcome {
        log.info("[push-dev] notification={} device={} platform={} title='{}'", notification.id, notification.deviceId, notification.platform, notification.title)
        return PushOutcome.Delivered
    }
}
