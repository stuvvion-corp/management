package org.stuvvion.management.config

import org.stuvvion.management.shared.application.DistributedLock
import java.time.Clock
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import org.springframework.web.reactive.function.client.WebClient
import reactor.netty.http.client.HttpClient
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.billing.adapter.output.persistence.R2dbcBillingRepository
import org.stuvvion.management.billing.application.service.InvoiceCheckoutService
import org.stuvvion.management.billing.application.service.InvoicePaymentSettlement
import org.stuvvion.management.billing.application.service.TaxInvoicing
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcInstallEventStore
import org.stuvvion.management.integrations.adapter.output.persistence.R2dbcInstallRepository
import org.stuvvion.management.integrations.application.service.IntegrationPaymentSettlement
import org.stuvvion.management.payments.adapter.input.scheduler.PaymentNotificationRetryScheduler
import org.stuvvion.management.payments.adapter.input.scheduler.PaymentReconciliationScheduler
import org.stuvvion.management.mail.api.MailSender
import org.stuvvion.management.payments.adapter.output.mail.EmailPaymentReceiptSender
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiCheckoutGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiConfig
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiEmbeddedCheckoutGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiHttp
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiPaymentStatusGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiRefundGateway
import org.stuvvion.management.payments.adapter.output.nuvei.NuveiWebhookParser
import org.stuvvion.management.payments.adapter.output.persistence.R2dbcPaymentRepository
import org.stuvvion.management.payments.adapter.output.persistence.R2dbcSettlementPaymentLookup
import org.stuvvion.management.payments.adapter.output.persistence.R2dbcSettlementRunRepository
import org.stuvvion.management.payments.application.port.input.ReconcileSettlements
import org.stuvvion.management.payments.application.service.SettlementReconciliationService
import org.stuvvion.management.payments.adapter.output.persistence.R2dbcRefundRepository
import org.stuvvion.management.payments.adapter.output.stripe.StripeCheckoutGateway
import org.stuvvion.management.payments.adapter.output.stripe.StripeHttp
import org.stuvvion.management.payments.adapter.output.stripe.StripePaymentStatusGateway
import org.stuvvion.management.payments.adapter.output.stripe.StripeRefundGateway
import org.stuvvion.management.payments.adapter.output.stripe.StripeWebhookParser
import org.stuvvion.management.payments.api.PaymentSettlementListener
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.port.output.EmbeddedCheckoutGateway
import org.stuvvion.management.payments.application.port.output.PaymentReceiptSender
import org.stuvvion.management.payments.application.port.output.PaymentStatusGateway
import org.stuvvion.management.payments.application.port.output.RefundGateway
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.application.service.PaymentProviders
import org.stuvvion.management.payments.application.service.PaymentQueryService
import org.stuvvion.management.payments.application.service.PaymentReconciliationService
import org.stuvvion.management.payments.application.service.PaymentRefundService
import org.stuvvion.management.payments.application.service.PaymentService
import org.stuvvion.management.payments.application.service.ReturnUrls
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.service.ReversalCutoff
import org.stuvvion.management.shared.application.port.output.TransactionRunner

/**
 * Cobros en línea. management.payments.enabled=false (por defecto): sin proveedores; las integraciones de pago quedan PENDING_PAYMENT
 * hasta confirmación manual. Con enabled=true cada proveedor habilitado exige sus credenciales (falla el arranque si faltan).
 */
@Configuration
class PaymentsWiringConfig {

    @Bean
    fun integrationPaymentSettlement(db: DatabaseClient, audit: AuditRecorder, tx: TransactionRunner, clock: Clock): PaymentSettlementListener =
        IntegrationPaymentSettlement(R2dbcInstallRepository(db), R2dbcInstallEventStore(db), audit, tx, clock)

    @Bean
    fun invoicePaymentSettlement(
        db: DatabaseClient, audit: AuditRecorder, tx: TransactionRunner, clock: Clock,
        subscriptions: org.stuvvion.management.entitlements.api.TenantSubscriptionsApi, tax: TaxInvoicing,
        renewals: org.stuvvion.management.billing.application.service.AutoRenewalActivation,
    ): PaymentSettlementListener = InvoicePaymentSettlement(R2dbcBillingRepository(db), audit, tx, clock, subscriptions, tax, renewals)

    @Bean
    fun paymentProviders(
        clock: Clock,
        @Value("\${management.payments.enabled:false}") enabled: Boolean,
        @Value("\${management.payments.default-provider:STRIPE}") defaultProvider: String,
        @Value("\${management.payments.success-url:}") successUrl: String,
        @Value("\${management.payments.cancel-url:}") cancelUrl: String,
        @Value("\${management.payments.stripe.enabled:false}") stripeEnabled: Boolean,
        @Value("\${management.payments.stripe.secret-key:}") stripeKey: String,
        @Value("\${management.payments.stripe.webhook-secret:}") stripeWebhookSecret: String,
        @Value("\${management.payments.stripe.base-url:https://api.stripe.com}") stripeBaseUrl: String,
        @Value("\${management.payments.stripe.api-version:}") stripeApiVersion: String,
        @Value("\${management.payments.stripe.tolerance:PT5M}") tolerance: Duration,
        @Value("\${management.payments.nuvei.enabled:false}") nuveiEnabled: Boolean,
        @Value("\${management.payments.nuvei.app-code:}") nuveiAppCode: String,
        @Value("\${management.payments.nuvei.app-key:}") nuveiAppKey: String,
        @Value("\${management.payments.nuvei.link-to-pay-base-url:https://noccapi-stg.paymentez.com}") nuveiLtpUrl: String,
        @Value("\${management.payments.nuvei.cards-base-url:https://ccapi-stg.paymentez.com}") nuveiCardsUrl: String,
        @Value("\${management.payments.nuvei.vat-percent:15}") nuveiVat: java.math.BigDecimal,
        @Value("\${management.payments.nuvei.fallback-email:}") nuveiFallbackEmail: String,
        @Value("\${management.tenantauth.portal-url:}") portalUrl: String,
    ): PaymentProviders {
        val gateways = mutableListOf<CheckoutGateway>()
        val parsers = mutableListOf<WebhookParser>()
        val refundGateways = mutableListOf<RefundGateway>()
        val cardGateways = mutableListOf<org.stuvvion.management.payments.application.port.output.CardChargeGateway>()
        val statusGateways = mutableListOf<PaymentStatusGateway>()
        val embeddedGateways = mutableListOf<EmbeddedCheckoutGateway>()
        if (enabled) {
            check(successUrl.isNotBlank() && cancelUrl.isNotBlank()) { "management.payments.success-url and cancel-url are required" }
            if (stripeEnabled) {
                check(stripeKey.isNotBlank() && stripeWebhookSecret.isNotBlank()) { "stripe secret-key and webhook-secret are required" }
                val web = WebClient.builder().baseUrl(stripeBaseUrl.trimEnd('/')).build()
                gateways += StripeCheckoutGateway(web, stripeKey, stripeApiVersion.ifBlank { null })
                val http = StripeHttp(web, stripeKey, stripeApiVersion.ifBlank { null })
                refundGateways += StripeRefundGateway(http)
                statusGateways += StripePaymentStatusGateway(http)
                parsers += StripeWebhookParser(stripeWebhookSecret, tolerance.seconds, clock)
            }
            if (nuveiEnabled) {
                check(nuveiAppCode.isNotBlank() && nuveiAppKey.isNotBlank()) { "nuvei app-code and app-key are required" }
                val cfg = NuveiConfig(nuveiAppCode, nuveiAppKey, nuveiLtpUrl, nuveiCardsUrl, nuveiVat, nuveiFallbackEmail.ifBlank { null },
                    portalUrl.takeIf { it.startsWith("https://") }?.let { it.trimEnd('/') + "/brand/stuvvion_logo.svg" })
                // Reactor Netty reenvía por su cuenta una petición si se corta la conexión: con un cobro eso podría duplicarlo.
                val connector = ReactorClientHttpConnector(HttpClient.create().disableRetry(true))
                val http = NuveiHttp(WebClient.builder().clientConnector(connector).build(), cfg, clock)
                gateways += NuveiCheckoutGateway(http, cfg)
                cardGateways += org.stuvvion.management.payments.adapter.output.nuvei.NuveiCardChargeGateway(http, cfg)
                embeddedGateways += NuveiEmbeddedCheckoutGateway(http, cfg)
                refundGateways += NuveiRefundGateway(http, cfg)
                statusGateways += NuveiPaymentStatusGateway(http, cfg)
                parsers += NuveiWebhookParser(nuveiAppCode, nuveiAppKey)
            }
        }
        val default = gateways.map { it.provider }.let { enabledProviders ->
            PaymentProvider.entries.firstOrNull { it.name.equals(defaultProvider, true) }?.takeIf { it in enabledProviders } ?: enabledProviders.firstOrNull()
        }
        return PaymentProviders(gateways, parsers, refundGateways, statusGateways, default, cardGateways, embeddedGateways)
    }

    @Bean
    fun paymentService(
        db: DatabaseClient, providers: PaymentProviders, listeners: List<PaymentSettlementListener>, audit: AuditRecorder, tx: TransactionRunner, clock: Clock,
        @Value("\${management.payments.success-url:}") successUrl: String,
        @Value("\${management.payments.cancel-url:}") cancelUrl: String,
        @Value("\${management.payments.checkout-ttl:PT1H}") ttl: Duration, receipts: PaymentReceiptSender,
        reversals: org.stuvvion.management.payments.application.port.input.RegisterProviderReversal,
    ): PaymentService = PaymentService(R2dbcPaymentRepository(db), providers.checkout, providers.parsers, listeners, providers.defaultProvider,
        ReturnUrls(successUrl, cancelUrl), ttl.coerceIn(MIN_TTL, MAX_TTL), audit, tx, clock, receipts, providers.cardCharge, reversals, providers.embedded)

    /** Comprobante de pago por correo (remitente = el de los correos del portal de clientes). */
    @Bean
    fun paymentReceiptSender(mail: MailSender, @Value("\${management.tenantauth.mail-from:no-reply@localhost}") from: String): PaymentReceiptSender =
        EmailPaymentReceiptSender(mail, from)

    @Bean
    fun paymentRefundService(
        db: DatabaseClient, providers: PaymentProviders, approvals: ApprovalApi, audit: AuditRecorder, tx: TransactionRunner, clock: Clock,
        @Value("\${management.payments.refund-window:PT48H}") refundWindow: Duration,
        @Value("\${management.payments.nuvei.reversal-cutoffs:17:00,17:50}") nuveiCutoffs: String,
        refundListeners: List<org.stuvvion.management.payments.api.RefundSettlementListener>,
    ) = PaymentRefundService(R2dbcPaymentRepository(db), R2dbcRefundRepository(db), providers.refunds, approvals, audit, tx, clock,
        // Tope de 48 h: el reembolso debe caber en el plazo máximo para anular la factura ante el SRI.
        refundWindow.coerceIn(Duration.ofHours(1), MAX_REFUND_WINDOW), mapOf(PaymentProvider.NUVEI to ReversalCutoff.parse(nuveiCutoffs)), refundListeners)

    @Bean
    fun invoiceRefundSettlement(db: DatabaseClient, audit: AuditRecorder, tx: TransactionRunner, clock: Clock, tax: TaxInvoicing): org.stuvvion.management.payments.api.RefundSettlementListener =
        org.stuvvion.management.billing.application.service.InvoiceRefundSettlement(R2dbcBillingRepository(db), audit, tx, clock, tax)

    @Bean
    fun paymentQueryService(db: DatabaseClient) = PaymentQueryService(R2dbcPaymentRepository(db), R2dbcRefundRepository(db))

    @Bean
    fun paymentReconciliationService(
        db: DatabaseClient, providers: PaymentProviders, payments: PaymentService, refunds: PaymentRefundService, clock: Clock,
        @Value("\${management.payments.reconcile-after:PT15M}") staleAfter: Duration,
    ) = PaymentReconciliationService(R2dbcPaymentRepository(db), R2dbcRefundRepository(db), providers.status, providers.refunds, payments, refunds, staleAfter, clock)

    @Bean
    @ConditionalOnProperty(name = ["management.payments.enabled"], havingValue = "true")
    fun paymentReconciliationScheduler(service: PaymentReconciliationService, lock: DistributedLock) = PaymentReconciliationScheduler(service, lock)

    @Bean
    @ConditionalOnProperty(name = ["management.payments.enabled"], havingValue = "true")
    fun paymentNotificationRetryScheduler(service: PaymentService, lock: DistributedLock) = PaymentNotificationRetryScheduler(service, lock)

    @Bean fun invoiceCheckoutService(
        payable: org.stuvvion.management.billing.application.service.PayableInvoices, payments: PaymentService,
        @Value("\${management.payments.nuvei.pci-direct-card-enabled:false}") directCardEnabled: Boolean,
    ) = InvoiceCheckoutService(payable, payments, directCardEnabled)

    private companion object {
        val MIN_TTL: Duration = Duration.ofMinutes(30) // mínimo de Stripe para expires_at
        val MAX_TTL: Duration = Duration.ofHours(24)
        val MAX_REFUND_WINDOW: Duration = Duration.ofHours(48)
    }

    @Bean
    fun settlementReconciliationService(db: DatabaseClient, audit: AuditRecorder, tx: TransactionRunner, clock: Clock): ReconcileSettlements =
        SettlementReconciliationService(R2dbcSettlementPaymentLookup(db), R2dbcSettlementRunRepository(db), audit, tx, clock)
}
