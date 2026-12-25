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
import org.stuvvion.management.payments.api.model.SavedCardInfo
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.api.model.CheckoutRequest
import org.stuvvion.management.payments.api.model.CheckoutSession
import org.stuvvion.management.payments.api.model.EmbeddedCheckout
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.payments.api.model.ThreeDsStep
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.port.input.ApplyProviderEvent
import org.stuvvion.management.payments.application.port.input.CompletePayment
import org.stuvvion.management.payments.application.port.input.ProcessWebhook
import org.stuvvion.management.payments.application.port.input.RetryNotifications
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.port.output.EmbeddedCheckoutGateway
import org.stuvvion.management.payments.application.port.output.PaymentReceiptSender
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.application.result.CardChargeResult
import org.stuvvion.management.payments.application.result.WebhookResult
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.model.WebhookParse
import org.stuvvion.management.payments.domain.service.PaymentRules
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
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
    private val reversals: org.stuvvion.management.payments.application.port.input.RegisterProviderReversal? = null,
    embeddedGateways: List<EmbeddedCheckoutGateway> = emptyList(),
) : PaymentsApi, ProcessWebhook, RetryNotifications, ApplyProviderEvent, CompletePayment {

    private val gatewayByProvider = gateways.associateBy { it.provider }
    private val parserByProvider = parsers.associateBy { it.provider }
    private val cardByProvider = cardGateways.associateBy { it.provider }
    private val embeddedByProvider = embeddedGateways.associateBy { it.provider }

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)
    private fun systemActor(provider: PaymentProvider) = Actor("payments:" + provider.name.lowercase(), ActorType.SYSTEM)

    // ---- iniciar cobro ----
    override suspend fun hasRefundablePayment(purpose: org.stuvvion.management.payments.api.model.PaymentPurpose, referenceId: java.util.UUID, refundableSince: java.time.Instant) =
        payments.hasRefundable(purpose, referenceId, refundableSince)

    override suspend fun startCheckout(request: CheckoutRequest): CheckoutSession {
        PaymentRules.requireValid(request)
        val provider = resolve(request.provider)
        val gateway = gatewayByProvider[provider] ?: throw InvalidInputException("payment provider is not enabled")

        val now = now()
        val existing = payments.findOpen(request.purpose, request.referenceId)
        if (existing != null && !canAddCheckout(existing, request, provider, now)) return reuse(existing, request, provider)

        val opened = Payment.open(Uuid7.next(now), provider, request.purpose, request.referenceId, request.organizationId,
            request.amountMinor, request.currency, request.description.trim(), now, request.payerEmail?.trim()?.takeIf { it.isNotEmpty() })
        // Un cobro abierto por un intento con tarjeta que ya terminó sin cobrar no tiene enlace: se le crea ahora.
        val saved = existing ?: try { payments.insert(opened) } catch (e: ConflictException) {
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
    override suspend fun startCardPayment(request: org.stuvvion.management.payments.api.model.CardPaymentRequest): CardPaymentResult {
        PaymentRules.requireValid(CheckoutRequest(request.purpose, request.referenceId, request.organizationId, request.amountMinor, request.currency,
            request.description, request.payerEmail, request.provider))
        if (request.cardToken.isBlank() || request.cardToken.length > 128 || request.userId.isBlank()) throw InvalidInputException("invalid card token")
        val provider = resolve(request.provider)
        val gateway = cardByProvider[provider] ?: throw InvalidInputException("card payments are not enabled")
        val now = now()
        val opened = payments.findOpen(request.purpose, request.referenceId)?.also {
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
        // La reserva se guarda ANTES de llamar: el proveedor no tiene clave de idempotencia y un segundo envío sería un segundo cobro.
        val payment = payments.update(opened.beginCardAttempt(now, CARD_ATTEMPT_HOLD), opened.version) ?: throw ConflictException("payment was modified concurrently")
        val charged = try {
            gateway.charge(payment, request.cardToken, request.userId, request.payerEmail.trim(), request.threeDs)
        } catch (e: PaymentNotSentException) {
            payments.update(payment.endCardAttempt(now()), payment.version)
            throw e
        } catch (e: PaymentProviderException) {
            // Resultado desconocido: la reserva se mantiene hasta que llegue el webhook.
            record(systemActor(provider), "payment.card_charge", payment, AuditOutcome.FAILURE, mapOf("result" to "UNKNOWN"))
            throw e
        }
        record(systemActor(provider), "payment.card_charge", payment, AuditOutcome.SUCCESS, mapOf("result" to (charged.outcome?.name ?: "PENDING")))
        return resolve(payment, charged)
    }

    /** Aplica el resultado de un intento con tarjeta (primer envío o continuación 3DS). */
    private suspend fun resolve(payment: Payment, charged: CardChargeResult): CardPaymentResult {
        val reference = charged.providerReference
        val action = charged.threeDs
        val status = when {
            charged.outcome == WebhookOutcome.SUCCEEDED -> {
                apply(payment.provider, ProviderEvent(payment.id, WebhookOutcome.SUCCEEDED, reference, charged.amountMinor, null, charged.authorizationCode))
                "SUCCEEDED"
            }
            // Si el webhook se adelantó, la versión ya cambió y no hay nada que guardar.
            charged.outcome == null && charged.awaitingResult -> {
                reference?.let { payments.update(payment.withCardAttemptReference(it, now()), payment.version) }
                "PENDING"
            }
            charged.outcome == null && action != null && reference != null -> {
                payments.update(payment.awaitingAuthentication(action.step, reference, now()), payment.version) ?: throw ConflictException("payment was modified concurrently")
                "AUTHENTICATION_REQUIRED"
            }
            // Rechazo, o una autenticación que aquí nadie puede completar: no se cobró y el cliente puede reintentar.
            else -> {
                payments.update(payment.endCardAttempt(now()), payment.version)
                "DECLINED"
            }
        }
        return CardPaymentResult(payment.id, payment.provider.name, status, charged.message, action?.takeIf { status == "AUTHENTICATION_REQUIRED" })
    }

    override suspend fun continueAuthentication(organizationId: UUID, paymentId: UUID, step: ThreeDsStep, cres: String?): CardPaymentResult {
        if (step == ThreeDsStep.CHALLENGE && (cres == null || !CRES.matches(cres))) throw InvalidInputException("invalid challenge response")
        val current = owned(organizationId, paymentId)
        if (current.status == PaymentStatus.SUCCEEDED) return CardPaymentResult(current.id, current.provider.name, "SUCCEEDED", null)
        val gateway = cardByProvider[current.provider] ?: throw InvalidInputException("card payments are not enabled")
        // Se reserva antes de llamar: a partir de aquí el proveedor puede aprobar el cobro.
        val payment = payments.update(current.resumeAuthentication(step, now()), current.version) ?: throw ConflictException("payment was modified concurrently")
        val charged = try {
            gateway.continueAuthentication(payment, organizationId.toString(), step, cres?.takeIf { step == ThreeDsStep.CHALLENGE })
        } catch (e: PaymentNotSentException) {
            payments.update(payment.awaitingAuthentication(step, payment.cardAttemptReference!!, now()), payment.version)
            throw e
        } catch (e: PaymentProviderException) {
            record(systemActor(payment.provider), "payment.card_authentication", payment, AuditOutcome.FAILURE, mapOf("step" to step.name, "result" to "UNKNOWN"))
            throw e
        }
        record(systemActor(payment.provider), "payment.card_authentication", payment, AuditOutcome.SUCCESS,
            mapOf("step" to step.name, "result" to (charged.outcome?.name ?: "PENDING")))
        return resolve(payment, charged)
    }

    override suspend fun describeSavedCard(userId: String, cardToken: String): SavedCardInfo? =
        cardByProvider[PaymentProvider.NUVEI]?.describe(userId, cardToken)

    override suspend fun hasUnresolvedCardPayment(purpose: PaymentPurpose, referenceId: UUID): Boolean =
        payments.findOpen(purpose, referenceId)?.hasUnresolvedCardAttempt == true

    // ---- modal del proveedor (pago único) ----
    override suspend fun startEmbeddedCheckout(request: CheckoutRequest): EmbeddedCheckout {
        PaymentRules.requireValid(request)
        val email = request.payerEmail?.trim()?.takeIf { it.isNotEmpty() } ?: throw InvalidInputException("payerEmail is required")
        val provider = resolve(request.provider)
        val gateway = embeddedByProvider[provider] ?: throw InvalidInputException("the payment form is not enabled")
        val now = now()
        val existing = payments.findOpen(request.purpose, request.referenceId)
        val payment = existing ?: try {
            payments.insert(Payment.open(Uuid7.next(now), provider, request.purpose, request.referenceId, request.organizationId,
                request.amountMinor, request.currency, request.description.trim(), now, email))
        } catch (e: ConflictException) {
            payments.findOpen(request.purpose, request.referenceId) ?: throw e
        }
        if (!sameTerms(payment, request, provider)) throw ConflictException("a payment is already open for this item")
        if (payment.isCardAttemptInProgress(now, CARD_ATTEMPT_HOLD)) throw ConflictException("a card payment for this item is still being confirmed")
        val saved = if (payment.payerEmail == null) payments.update(payment.copy(payerEmail = email, updatedAt = now), payment.version) ?: payment else payment
        val reference = gateway.createReference(saved, request.organizationId.toString(), email)
        // Queda constancia de que hay un modal: un rechazo suyo no puede confundirse con el de una tarjeta tokenizada.
        if (saved.checkoutUrl == null) payments.update(saved.copy(providerSessionId = reference, updatedAt = now()), saved.version)
        record(systemActor(provider), "payment.checkout.started", saved, AuditOutcome.SUCCESS, mapOf("mode" to "EMBEDDED", "purpose" to saved.purpose.name))
        return EmbeddedCheckout(saved.id, provider.name, reference, gateway.environment)
    }

    override suspend fun confirmEmbedded(organizationId: UUID, paymentId: UUID, transactionId: String): CardPaymentResult {
        if (!TRANSACTION_ID.matches(transactionId)) throw InvalidInputException("invalid transaction id")
        val payment = owned(organizationId, paymentId)
        fun result(status: String) = CardPaymentResult(payment.id, payment.provider.name, status, null)
        if (payment.status == PaymentStatus.SUCCEEDED) return result("SUCCEEDED")
        val gateway = embeddedByProvider[payment.provider] ?: throw InvalidInputException("the payment form is not enabled")
        val found = try { gateway.fetchTransaction(payment, transactionId) } catch (_: PaymentProviderException) { return result("PENDING") } // lo resuelve el webhook
        return when (found) {
            is ProviderPaymentStatus.Paid -> {
                apply(payment.provider, ProviderEvent(payment.id, WebhookOutcome.SUCCEEDED, found.reference, found.amountMinor, found.currency, found.authorizationCode))
                result(if (payments.findById(payment.id)?.status == PaymentStatus.SUCCEEDED) "SUCCEEDED" else "PENDING")
            }
            is ProviderPaymentStatus.Declined -> result("DECLINED")
            else -> result("PENDING")
        }
    }

    private suspend fun owned(organizationId: UUID, paymentId: UUID): Payment =
        payments.findById(paymentId)?.takeIf { it.organizationId == organizationId } ?: throw NotFoundException("payment")

    /** Mismo cobro, todavía sin enlace y sin un intento con tarjeta por resolver. */
    private fun canAddCheckout(existing: Payment, request: CheckoutRequest, provider: PaymentProvider, now: java.time.Instant): Boolean =
        existing.checkoutUrl == null && !existing.isCardAttemptInProgress(now, CARD_ATTEMPT_HOLD) && sameTerms(existing, request, provider)

    private fun sameTerms(existing: Payment, request: CheckoutRequest, provider: PaymentProvider): Boolean =
        existing.provider == provider && existing.amountMinor == request.amountMinor && existing.currency == request.currency &&
            existing.organizationId == request.organizationId

    private fun reuse(existing: Payment, request: CheckoutRequest, provider: PaymentProvider): CheckoutSession {
        val url = existing.checkoutUrl
        if (!sameTerms(existing, request, provider) || url == null) throw ConflictException("a checkout is already open for this item")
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
        if (event.outcome == WebhookOutcome.REVERSED) {
            val ours = payments.findById(event.paymentId)?.provider == provider
            val done = ours && reversals?.register(event.paymentId, event.providerReference, actor) == true
            return if (done) WebhookResult.PROCESSED else WebhookResult.IGNORED
        }
        val outcome = tx.inTransaction {
            val payment = payments.findById(event.paymentId)?.takeIf { it.provider == provider } ?: return@inTransaction null
            when {
                !payment.isOpen -> {
                    // Pago tardío sobre un cobro ya expirado/cancelado: hay dinero cobrado sin entrega -> conciliación manual.
                    if (event.outcome == WebhookOutcome.SUCCEEDED && payment.status != PaymentStatus.SUCCEEDED) {
                        record(actor, "payment.late_success", payment, AuditOutcome.FAILURE, mapOf("status" to payment.status.name))
                    }
                    // Dos transacciones aprobadas para el mismo cobro: hay que devolver una.
                    if (event.outcome == WebhookOutcome.SUCCEEDED && payment.status == PaymentStatus.SUCCEEDED && event.providerReference != null &&
                        payment.providerReference != null && event.providerReference != payment.providerReference) {
                        record(actor, "payment.duplicate_success", payment, AuditOutcome.FAILURE, mapOf("reference" to event.providerReference))
                    }
                    payment
                }
                event.outcome == WebhookOutcome.DECLINED -> {
                    record(actor, "payment.attempt_declined", payment, AuditOutcome.SUCCESS, emptyMap())
                    // Con enlace o modal y tarjeta a la vez, un rechazo sin referencia conocida podría no ser de la tarjeta: no libera la reserva.
                    val ofCardAttempt = payment.cardAttemptAt != null &&
                        if (payment.cardAttemptReference != null) payment.cardAttemptReference == event.providerReference else payment.checkoutUrl == null && payment.providerSessionId == null
                    if (ofCardAttempt && payments.update(payment.endCardAttempt(now()), payment.version) == null) throw ConflictException("payment was modified concurrently")
                    null
                }
                event.outcome == WebhookOutcome.EXPIRED && payment.isCardAttemptInProgress(now(), CARD_ATTEMPT_HOLD) ->
                    // Cerrarlo ahora dejaría abrir otro cobro mientras el de la tarjeta aún puede aprobarse. El proveedor reintenta el aviso.
                    throw ConflictException("a card payment for this item is still being confirmed")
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
            payment.status == PaymentStatus.SUCCEEDED, payment.provider.name.lowercase() + ":" + (payment.providerReference ?: payment.id.toString()),
            payment.isCardAttempt(payment.providerReference))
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

    private companion object { const val RETRY_AFTER_SECONDS = 60L; const val RETRY_BATCH = 50
        /** Nuvei reintenta sus avisos durante 48 h: hasta entonces un intento sin resultado aún puede aparecer como aprobado. */
        val CARD_ATTEMPT_HOLD: Duration = Duration.ofHours(48)
        val TRANSACTION_ID = Regex("^[A-Za-z0-9._-]{1,64}$")
        /** CRes de 3DS 2: base64 (url). */
        val CRES = Regex("^[A-Za-z0-9+/_=-]{1,20000}$")
        val log: org.slf4j.Logger = org.slf4j.LoggerFactory.getLogger(PaymentService::class.java) }
}
