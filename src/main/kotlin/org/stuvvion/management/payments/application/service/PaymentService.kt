package org.stuvvion.management.payments.application.service

import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.payments.api.PaymentSettlementListener
import org.stuvvion.management.payments.api.PaymentsApi
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.CheckoutSession
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.port.input.ApplyProviderEvent
import org.stuvvion.management.payments.application.port.input.ProcessWebhook
import org.stuvvion.management.payments.application.port.input.RetryNotifications
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.port.output.PaymentReceiptSender
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.application.result.WebhookResult
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.model.WebhookParse
import org.stuvvion.management.payments.domain.service.PaymentRules
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.shared.domain.util.Uuid7

/** URLs a las que el proveedor devuelve al cliente (el id del cobro se agrega como ?payment_id=). */
data class ReturnUrls(val success: String, val cancel: String)

class PaymentService(
    private val payments: PaymentRepository,
    gateways: List<CheckoutGateway>,
    parsers: List<WebhookParser>,
    private val listeners: List<PaymentSettlementListener>,
    private val defaultProvider: PaymentProvider?,
    private val urls: ReturnUrls,
    private val checkoutTtl: Duration,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val receipts: PaymentReceiptSender? = null,
    cardGateways: List<org.stuvvion.management.payments.application.port.output.CardChargeGateway> = emptyList(),
) : PaymentsApi, ProcessWebhook, RetryNotifications, ApplyProviderEvent {

    private val gatewayByProvider = gateways.associateBy { it.provider }
    private val parserByProvider = parsers.associateBy { it.provider }
    private val cardByProvider = cardGateways.associateBy { it.provider }

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)
    private fun systemActor(provider: PaymentProvider) = Actor("payments:" + provider.name.lowercase(), ActorType.SYSTEM)

    // ---- iniciar cobro ----
    override suspend fun startCheckout(request: CheckoutRequest): CheckoutSession {
        PaymentRules.requireValid(request)
        val provider = resolve(request.provider)
        val gateway = gatewayByProvider[provider] ?: throw InvalidInputException("payment provider is not enabled")

        payments.findOpen(request.purpose, request.referenceId)?.let { return reuse(it, request, provider) }

        val now = now()
        val opened = Payment.open(Uuid7.next(now), provider, request.purpose, request.referenceId, request.organizationId,
            request.amountMinor, request.currency, request.description.trim(), now, request.payerEmail?.trim()?.takeIf { it.isNotEmpty() })
        val saved = try { payments.insert(opened) } catch (e: ConflictException) {
            // Carrera: otra solicitud abrió el cobro entre la consulta y la inserción.
            return reuse(payments.findOpen(request.purpose, request.referenceId) ?: throw e, request, provider)
        }
        val checkout = try {
            gateway.createCheckout(saved, urls.success, urls.cancel, request.payerEmail, now.plus(checkoutTtl))
        } catch (e: PaymentProviderException) {
            tx.inTransaction {
                val cancelled = payments.update(saved.cancel(now()), saved.version)
                if (cancelled != null) payments.markNotified(cancelled.id, now()) // nunca llegó a iniciarse: nada que avisar
            }
            throw e
        }
        val withSession = payments.update(saved.withSession(checkout.sessionId, checkout.url, now()), saved.version)
            ?: throw ConflictException("payment was modified concurrently")
        audit.record(AuditRecord(systemActor(provider), "payment.checkout.started", "payment", withSession.id.toString(), withSession.organizationId,
            AuditOutcome.SUCCESS, null, mapOf("provider" to provider.name, "purpose" to withSession.purpose.name, "amountMinor" to withSession.amountMinor.toString(),
                "currency" to withSession.currency)))
        return CheckoutSession(withSession.id, provider.name, withSession.checkoutUrl!!)
    }

    // ---- cobro directo con tarjeta tokenizada ----
    override suspend fun startCardPayment(request: org.stuvvion.management.payments.api.model.CardPaymentRequest): org.stuvvion.management.payments.api.model.CardPaymentResult {
        PaymentRules.requireValid(CheckoutRequest(request.purpose, request.referenceId, request.organizationId, request.amountMinor, request.currency,
            request.description, request.payerEmail, request.provider))
        if (request.cardToken.isBlank() || request.cardToken.length > 128 || request.userId.isBlank()) throw InvalidInputException("invalid card token")
        val provider = resolve(request.provider)
        val gateway = cardByProvider[provider] ?: throw InvalidInputException("card payments are not enabled")
        val now = now()
        val payment = payments.findOpen(request.purpose, request.referenceId)?.also {
            if (it.provider != provider || it.amountMinor != request.amountMinor || it.currency != request.currency || it.organizationId != request.organizationId) {
                throw ConflictException("a payment is already open for this item")
            }
        }?.let {
            // Un cobro abierto creado antes sin correo (p. ej. un intento previo) debe recordar el correo, o no habría comprobante.
            if (it.payerEmail == null) payments.update(it.copy(payerEmail = request.payerEmail.trim(), updatedAt = now), it.version) ?: it else it
        } ?: try {
            payments.insert(Payment.open(Uuid7.next(now), provider, request.purpose, request.referenceId, request.organizationId,
                request.amountMinor, request.currency, request.description.trim(), now, request.payerEmail.trim()))
        } catch (e: ConflictException) {
            payments.findOpen(request.purpose, request.referenceId) ?: throw e
        }
        val charged = gateway.charge(payment, request.cardToken, request.userId, request.payerEmail.trim())
        record(systemActor(provider), "payment.card_charge", payment, AuditOutcome.SUCCESS, mapOf("result" to (charged.outcome?.name ?: "PENDING")))
        val status = when (charged.outcome) {
            WebhookOutcome.SUCCEEDED -> {
                apply(provider, ProviderEvent(payment.id, WebhookOutcome.SUCCEEDED, charged.providerReference, charged.amountMinor, null, charged.authorizationCode))
                "SUCCEEDED"
            }
            WebhookOutcome.DECLINED, WebhookOutcome.EXPIRED -> "DECLINED"
            null -> "PENDING"
        }
        return org.stuvvion.management.payments.api.model.CardPaymentResult(payment.id, provider.name, status, charged.message)
    }

    private fun reuse(existing: Payment, request: CheckoutRequest, provider: PaymentProvider): CheckoutSession {
        val sameTerms = existing.provider == provider && existing.amountMinor == request.amountMinor && existing.currency == request.currency &&
            existing.organizationId == request.organizationId
        val url = existing.checkoutUrl
        if (!sameTerms || url == null) throw ConflictException("a checkout is already open for this item")
        return CheckoutSession(existing.id, existing.provider.name, url)
    }

    private fun resolve(requested: String?): PaymentProvider {
        val provider = requested?.let { name -> PaymentProvider.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: throw InvalidInputException("unknown payment provider") }
        return provider ?: defaultProvider ?: throw InvalidInputException("online payments are not enabled")
    }

    // ---- webhooks ----
    override suspend fun process(provider: PaymentProvider, request: WebhookRequest): WebhookResult {
        val parser = parserByProvider[provider] ?: return WebhookResult.IGNORED
        return when (val parsed = parser.parse(request)) {
            WebhookParse.Rejected -> WebhookResult.REJECTED
            WebhookParse.Ignored -> WebhookResult.IGNORED
            is WebhookParse.Verified -> apply(provider, parsed.event)
        }
    }

    override suspend fun apply(provider: PaymentProvider, event: ProviderEvent): WebhookResult {
        val actor = systemActor(provider)
        val outcome = tx.inTransaction {
            val payment = payments.findById(event.paymentId)?.takeIf { it.provider == provider } ?: return@inTransaction null
            when {
                !payment.isOpen -> {
                    // Pago tardío sobre un cobro ya expirado/cancelado: hay dinero cobrado sin entrega -> conciliación manual.
                    if (event.outcome == WebhookOutcome.SUCCEEDED && payment.status != PaymentStatus.SUCCEEDED) {
                        record(actor, "payment.late_success", payment, AuditOutcome.FAILURE, mapOf("status" to payment.status.name))
                    }
                    payment
                }
                event.outcome == WebhookOutcome.DECLINED -> {
                    record(actor, "payment.attempt_declined", payment, AuditOutcome.SUCCESS, emptyMap())
                    null
                }
                event.outcome == WebhookOutcome.SUCCEEDED && !matches(payment, event) -> {
                    record(actor, "payment.amount_mismatch", payment, AuditOutcome.FAILURE,
                        mapOf("expectedMinor" to payment.amountMinor.toString(), "receivedMinor" to (event.amountMinor?.toString() ?: "?")))
                    null
                }
                else -> {
                    val settled = payments.update(payment.settle(event.outcome, event.providerReference, now(), event.authorizationCode), payment.version)
                        ?: throw ConflictException("payment was modified concurrently") // el proveedor reintenta
                    record(actor, "payment.settled", settled, AuditOutcome.SUCCESS, mapOf("status" to settled.status.name))
                    settled
                }
            }
        } ?: return WebhookResult.IGNORED
        notify(outcome)
        sendReceipt(outcome)
        return WebhookResult.PROCESSED
    }

    private fun matches(payment: Payment, event: ProviderEvent): Boolean =
        (event.amountMinor == null || event.amountMinor == payment.amountMinor) &&
            (event.currency == null || event.currency.equals(payment.currency, ignoreCase = true))

    /** Avisa a los contextos si aún no se hizo. Si un oyente falla, la excepción sube: el proveedor reintenta y el planificador también. */
    private suspend fun notify(payment: Payment) {
        if (payment.isOpen || payment.notifiedAt != null) return
        val settlement = PaymentSettlement(payment.id, payment.purpose, payment.referenceId, payment.organizationId,
            payment.status == PaymentStatus.SUCCEEDED, payment.provider.name.lowercase() + ":" + (payment.providerReference ?: payment.id.toString()))
        listeners.forEach { it.onSettled(settlement) }
        payments.markNotified(payment.id, now())
    }

    /** Comprobante al cliente tras un pago aprobado. Best-effort: un fallo de correo nunca rechaza el webhook; el planificador lo reintenta. */
    private suspend fun sendReceipt(payment: Payment) {
        val sender = receipts ?: return
        if (payment.status != PaymentStatus.SUCCEEDED || payment.payerEmail == null || payment.receiptSentAt != null) return
        try { if (sender.send(payment)) payments.markReceiptSent(payment.id, now()) }
        catch (e: Exception) { log.warn("receipt email failed for payment {}: {}", payment.id, e.javaClass.simpleName) /* se reintenta en el siguiente ciclo */ }
    }

    override suspend fun retry(): Int {
        var done = 0
        if (receipts != null) for (p in payments.listReceiptPending(now().minusSeconds(RETRY_AFTER_SECONDS), RETRY_BATCH)) sendReceipt(p)
        for (p in payments.listUnnotified(now().minusSeconds(RETRY_AFTER_SECONDS), RETRY_BATCH)) {
            try { notify(p); done++ } catch (_: Exception) { /* se reintenta en el siguiente ciclo */ }
        }
        return done
    }

    private suspend fun record(actor: Actor, action: String, p: Payment, outcome: AuditOutcome, meta: Map<String, String>) =
        audit.record(AuditRecord(actor, action, "payment", p.id.toString(), p.organizationId, outcome, null, meta + ("provider" to p.provider.name)))

    private companion object { const val RETRY_AFTER_SECONDS = 60L; const val RETRY_BATCH = 50; val log: org.slf4j.Logger = org.slf4j.LoggerFactory.getLogger(PaymentService::class.java) }
}
