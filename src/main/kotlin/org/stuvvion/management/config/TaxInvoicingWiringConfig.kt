package org.stuvvion.management.config

import java.math.BigDecimal
import java.time.Clock
import java.util.UUID
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.billing.adapter.input.scheduler.TaxDocumentScheduler
import org.stuvvion.management.billing.adapter.output.einvoicing.EinvoicingHttpIssuer
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingProfileRepository
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingRepository
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcTaxDocumentRepository
import org.stuvvion.management.billing.application.port.input.ManageBillingProfile
import org.stuvvion.management.billing.application.port.output.ElectronicInvoiceIssuer
import org.stuvvion.management.billing.application.result.EmissionRequest
import org.stuvvion.management.billing.application.result.EmissionUnavailable
import org.stuvvion.management.billing.application.result.IssuedInvoice
import org.stuvvion.management.billing.application.service.BillingProfileService
import org.stuvvion.management.billing.application.service.TaxDocumentService
import org.stuvvion.management.catalog.api.ApplicationDirectory
import org.stuvvion.management.serviceauth.adapter.output.security.NimbusOrganizationTokens
import org.stuvvion.management.shared.application.DistributedLock
import org.stuvvion.management.shared.application.port.output.TransactionRunner

/**
 * Factura electrónica de los cobros de STUVVION. Apagada (por defecto) no se anota ni envía nada y se puede pagar sin datos fiscales.
 * Encendida, el arranque falla si falta la configuración.
 */
@Configuration
class TaxInvoicingWiringConfig {

    @Bean
    fun electronicInvoiceIssuer(
        keys: JwtKeys, clock: Clock,
        @Value("\${management.billing.einvoicing.enabled:false}") enabled: Boolean,
        @Value("\${management.billing.einvoicing.base-url:}") baseUrl: String,
        @Value("\${management.billing.einvoicing.issuer-organization-id:}") organizationId: String,
        @Value("\${management.billing.einvoicing.emission-point-id:}") emissionPointId: String,
        @Value("\${management.billing.einvoicing.vat-percent:15}") vat: BigDecimal,
        @Value("\${management.serviceauth.issuer:stuvvion-management-service}") issuer: String,
        @Value("\${management.security.jwt.audience}") audience: String,
    ): ElectronicInvoiceIssuer {
        if (!enabled) return DisabledIssuer
        check(baseUrl.isNotBlank()) { "management.billing.einvoicing.base-url is required" }
        val web = WebClient.builder().baseUrl(baseUrl.trimEnd('/')).codecs { it.defaultCodecs().maxInMemorySize(EinvoicingHttpIssuer.MAX_BODY_BYTES) }.build()
        return EinvoicingHttpIssuer(web, NimbusOrganizationTokens(keys, issuer, audience, "management-billing", clock),
            uuid("issuer-organization-id", organizationId), uuid("emission-point-id", emissionPointId), vat)
    }

    @Bean
    fun taxDocumentService(
        db: DatabaseClient, issuer: ElectronicInvoiceIssuer, apps: ApplicationDirectory, audit: AuditRecorder, tx: TransactionRunner, clock: Clock,
        @Value("\${management.billing.einvoicing.enabled:false}") enabled: Boolean,
        @Value("\${management.billing.einvoicing.vat-percent:15}") vat: BigDecimal,
    ): TaxDocumentService = TaxDocumentService(R2dbcTaxDocumentRepository(db), R2dbcBillingProfileRepository(db), R2dbcBillingRepository(db),
        issuer, apps, audit, tx, clock, vat, enabled)

    @Bean
    fun manageBillingProfile(
        db: DatabaseClient, audit: AuditRecorder, tx: TransactionRunner, clock: Clock,
        @Value("\${management.billing.einvoicing.enabled:false}") enabled: Boolean,
    ): ManageBillingProfile = BillingProfileService(R2dbcBillingProfileRepository(db), R2dbcTaxDocumentRepository(db), audit, tx, clock, enabled)

    @Bean
    @ConditionalOnProperty(name = ["management.billing.einvoicing.enabled"], havingValue = "true")
    fun taxDocumentScheduler(documents: TaxDocumentService, lock: DistributedLock) = TaxDocumentScheduler(documents, lock)

    private fun uuid(name: String, value: String): UUID =
        runCatching { UUID.fromString(value) }.getOrElse { error("management.billing.einvoicing.$name must be a UUID") }

    private object DisabledIssuer : ElectronicInvoiceIssuer {
        override suspend fun emit(request: EmissionRequest): IssuedInvoice = throw EmissionUnavailable("einvoicing_disabled")
        override suspend fun status(externalId: UUID): IssuedInvoice = throw EmissionUnavailable("einvoicing_disabled")
        override suspend fun pdf(externalId: UUID): ByteArray = throw EmissionUnavailable("einvoicing_disabled")
    }
}
