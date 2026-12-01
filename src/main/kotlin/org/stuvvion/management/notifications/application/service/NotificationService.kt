package org.stuvvion.management.notifications.application.service

import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.notifications.api.PushNotifier
import org.stuvvion.management.notifications.application.command.RegisterDeviceCommand
import org.stuvvion.management.notifications.application.port.input.DispatchNotifications
import org.stuvvion.management.notifications.application.port.input.ListDevices
import org.stuvvion.management.notifications.application.port.input.RegisterDevice
import org.stuvvion.management.notifications.application.port.input.UnregisterDevice
import org.stuvvion.management.notifications.application.port.output.DeviceRepository
import org.stuvvion.management.notifications.application.port.output.NotificationOutbox
import org.stuvvion.management.notifications.application.port.output.PushGateway
import org.stuvvion.management.notifications.domain.model.NotificationRules
import org.stuvvion.management.notifications.domain.model.PendingNotification
import org.stuvvion.management.notifications.domain.model.PushDevice
import org.stuvvion.management.notifications.domain.model.PushOutcome
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

class NotificationService(
    private val devices: DeviceRepository,
    private val outbox: NotificationOutbox,
    private val gateway: PushGateway,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val batchSize: Int = 50,
) : RegisterDevice, UnregisterDevice, ListDevices, DispatchNotifications, PushNotifier {

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    override suspend fun register(command: RegisterDeviceCommand, actor: Actor, correlationId: String?): PushDevice {
        val now = now()
        val device = PushDevice.register(Uuid7.next(now), actor.id, command.platform, command.token, command.label, command.minSeverity, now)
        return tx.inTransaction {
            if (devices.countByUser(actor.id) >= NotificationRules.MAX_DEVICES_PER_USER) throw ConflictException("device limit reached")
            val saved = devices.upsertByToken(device)
            audit.record(
                AuditRecord(
                    actor = actor, action = "notification.device.register", targetType = "device", targetId = saved.id.toString(),
                    organizationId = null, outcome = AuditOutcome.SUCCESS, correlationId = correlationId,
                    metadata = mapOf("platform" to saved.platform.name, "min_severity" to saved.minSeverity.toString()),
                ),
            )
            saved
        }
    }

    override suspend fun unregister(id: UUID, actor: Actor, correlationId: String?) {
        tx.inTransaction {
            if (!devices.deleteOwned(id, actor.id)) throw NotFoundException("device")
            audit.record(
                AuditRecord(
                    actor = actor, action = "notification.device.unregister", targetType = "device", targetId = id.toString(),
                    organizationId = null, outcome = AuditOutcome.SUCCESS, correlationId = correlationId,
                ),
            )
        }
    }

    override suspend fun list(actor: Actor): List<PushDevice> = devices.listByUser(actor.id)

    override suspend fun notifyAlert(kind: String, severity: Int, referenceId: UUID): Long =
        outbox.enqueueForSeverity(
            severity, "STUVVION · SEV$severity", "Hay un evento que requiere atención. Ábrelo en STUVVION Owner.",
            mapOf("type" to kind, "id" to referenceId.toString(), "severity" to severity.toString()), now(),
        )

    override suspend fun dispatch(): Int {
        val now = now()
        val batch = outbox.claimDue(now, batchSize, now.plus(LEASE))
        batch.forEach { deliver(it, now) }
        outbox.purge(now.minus(Duration.ofDays(7)), now.minus(Duration.ofDays(30)))
        return batch.size
    }

    private suspend fun deliver(n: PendingNotification, now: java.time.Instant) {
        val outcome = try {
            gateway.send(n)
        } catch (e: Exception) {
            PushOutcome.Retry(e.javaClass.simpleName)
        }
        when (outcome) {
            PushOutcome.Delivered -> outbox.markSent(n.id, now)
            PushOutcome.InvalidToken -> {
                devices.disable(n.deviceId)
                outbox.markDead(n.id, "invalid_token")
            }
            is PushOutcome.Retry ->
                if (n.attempts >= NotificationRules.MAX_ATTEMPTS) {
                    outbox.markDead(n.id, outcome.reason.take(200))
                } else {
                    outbox.markRetry(n.id, now.plus(backoff(n.attempts)), outcome.reason.take(200))
                }
        }
    }

    /** 30 s, 1 m, 2 m, 4 m, 8 m… con tope de 15 min. */
    private fun backoff(attempts: Int): Duration = Duration.ofSeconds(30L shl (attempts - 1).coerceIn(0, 5)).coerceAtMost(Duration.ofMinutes(15))

    private fun Duration.coerceAtMost(max: Duration) = if (this > max) max else this

    private companion object { val LEASE: Duration = Duration.ofMinutes(2) }
}
