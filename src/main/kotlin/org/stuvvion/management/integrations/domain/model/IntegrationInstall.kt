package org.stuvvion.management.integrations.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.ConflictException

data class IntegrationInstall(
    val id: UUID,
    val integrationId: UUID,
    val organizationId: UUID,
    val appKey: String,
    val status: InstallStatus,
    val termsSnapshot: CommercialTerms,
    val configRef: String?,
    val paymentReference: String?,
    val requestedBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val activatedAt: Instant?,
    val disabledAt: Instant?,
    val version: Long,
    /** Enlace de pago del proveedor mientras la instalación está PENDING_PAYMENT. */
    val checkoutUrl: String? = null,
) {
    fun confirmPayment(reference: String, now: Instant): IntegrationInstall {
        if (status != InstallStatus.PENDING_PAYMENT) throw ConflictException("installation is not awaiting payment")
        return copy(status = InstallStatus.ACTIVE, paymentReference = reference, checkoutUrl = null, activatedAt = now, updatedAt = now)
    }

    fun reject(now: Instant): IntegrationInstall {
        if (status != InstallStatus.PENDING_PAYMENT && status != InstallStatus.REQUESTED) throw ConflictException("installation cannot be rejected")
        return copy(status = InstallStatus.REJECTED, checkoutUrl = null, updatedAt = now)
    }

    /** Desactivar es idempotente solo desde ACTIVE; la limpieza técnica (tokens, webhooks, tareas) la hace la aplicación al recibir el evento. */
    fun disable(now: Instant): IntegrationInstall {
        if (status != InstallStatus.ACTIVE && status != InstallStatus.PENDING_PAYMENT) throw ConflictException("installation is not active")
        return copy(status = InstallStatus.DISABLED, disabledAt = now, updatedAt = now)
    }

    fun withConfigRef(ref: String?, now: Instant): IntegrationInstall {
        if (status != InstallStatus.ACTIVE) throw ConflictException("installation is not active")
        return copy(configRef = ref?.trim()?.take(300)?.takeIf { it.isNotEmpty() }, updatedAt = now)
    }

    companion object {
        fun request(id: UUID, integration: Integration, organizationId: UUID, appKey: String, requestedBy: String, now: Instant): IntegrationInstall =
            IntegrationInstall(
                id, integration.id, organizationId, appKey, InstallStatus.REQUESTED, integration.terms, null, null, requestedBy, now, now, null, null, 0,
            )
    }
}
