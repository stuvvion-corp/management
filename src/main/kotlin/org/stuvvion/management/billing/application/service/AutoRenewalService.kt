package org.stuvvion.management.billing.application.service

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.billing.application.command.EnrollAutoRenewalCommand
import org.stuvvion.management.billing.application.port.input.ManageAutoRenewal
import org.stuvvion.management.billing.application.port.input.ProcessAutoRenewals
import org.stuvvion.management.billing.application.port.output.AutoRenewalRepository
import org.stuvvion.management.billing.application.port.output.CardTokenVault
import org.stuvvion.management.billing.application.port.output.RenewalMailer
import org.stuvvion.management.billing.application.result.AutoRenewalView
import org.stuvvion.management.billing.application.result.RenewalOffer
import org.stuvvion.management.billing.domain.model.AutoRenewal
import org.stuvvion.management.billing.domain.model.AutoRenewalStatus
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.LineKind
import org.stuvvion.management.billing.domain.model.RenewalCard
import org.stuvvion.management.billing.domain.model.RenewalConsent
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView
import org.stuvvion.management.payments.api.PaymentsApi
import org.stuvvion.management.payments.api.model.CardPaymentRequest
import org.stuvvion.management.payments.api.model.CardPaymentResult
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.ThreeDsBrowser
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.plans.api.model.PlanPrice
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.usage.domain.service.UsageRules

/**
 * Recurrencia de Nuvei: el cliente acepta los cobros futuros y paga la primera factura con 3DS; las siguientes se cobran solas con el token de su tarjeta,
 * con aviso previo. Nunca se cobra más de lo aceptado ni se repite un cobro cuyo resultado se desconoce.
 */
class AutoRenewalService(
    private val renewals: AutoRenewalRepository,
    private val payable: PayableInvoices,
    private val recurring: RecurringInvoices,
    private val payments: PaymentsApi,
    private val subscriptions: TenantSubscriptionsApi,
    private val pricing: PlanPricingApi,
    private val vault: CardTokenVault,
    private val mailer: RenewalMailer,
    private val activation: AutoRenewalActivation,
    private val audit: AuditRecorder,
    private val clock: Clock,
    private val noticeBefore: Duration,
) : ManageAutoRenewal, ProcessAutoRenewals {

    private val system = Actor("billing:auto-renewal", ActorType.SYSTEM)
    private fun now(): Instant = clock.instant().truncatedTo(ChronoUnit.MICROS)

    override suspend fun offer(organizationId: UUID, invoiceId: UUID): RenewalOffer {
        val (_, price) = renewable(payable.require(organizationId, invoiceId)) ?: throw NotFoundException("automatic renewal")
        return RenewalOffer(price.amountMinor, price.currency, price.period!!)
    }

    /** Cuota de la suscripción vigente, con un plan que se renueva. */
    private suspend fun renewable(invoice: Invoice): Pair<TenantSubscriptionView, PlanPrice>? {
        if (invoice.lines.none { it.kind == LineKind.RECURRING }) return null
        val sub = subscriptions.findLive(invoice.organizationId, invoice.appKey)?.takeIf { it.subscriptionId == invoice.subscriptionId && !it.cancelAtPeriodEnd } ?: return null
        return nextPrice(sub)?.takeIf(::renews)?.let { sub to it }
    }

    override suspend fun enroll(command: EnrollAutoRenewalCommand, actor: Actor, correlationId: String?): CardPaymentResult {
        val invoice = payable.require(command.organizationId, command.invoiceId)
        val (sub, price) = renewable(invoice) ?: throw ConflictException("the invoice cannot start an automatic renewal")
        if (price.amountMinor != command.amountMinor || price.period != command.period) throw ConflictException("the plan price changed; review it and accept again")
        // Con un cobro en el aire, cambiar la tarjeta aquí activaría la renovación con una que no se autenticó.
        if (payments.hasUnresolvedCardPayment(PaymentPurpose.INVOICE, invoice.id)) throw ConflictException("a card payment for this item is still being confirmed")

        val now = now()
        val previous = renewals.find(sub.subscriptionId)
        val renewal = AutoRenewal(
            previous?.id ?: Uuid7.next(now), invoice.organizationId, invoice.appKey, sub.subscriptionId, AutoRenewalStatus.PENDING, invoice.id,
            RenewalConsent(price.amountMinor, price.currency, price.period!!, command.termsVersion, now, command.acceptedBy, command.browser.ip),
            command.payerEmail.trim(),
            RenewalCard(vault.seal(command.cardToken, sub.subscriptionId), vault.keyId, command.cardBrand, command.cardLast4, command.cardExpiry),
            null, null, 0, null, null, previous?.createdAt ?: now, now, previous?.version ?: 0,
        )
        if (!renewals.save(renewal)) throw ConflictException("the automatic renewal was modified concurrently")
        record(actor, "accepted", renewal, correlationId, mapOf(
            "amountMinor" to price.amountMinor.toString(), "currency" to price.currency, "period" to price.period, "termsVersion" to command.termsVersion,
            "ip" to (command.browser.ip ?: "?"), "invoiceId" to invoice.id.toString(),
        ))
        return charge(invoice, renewal.payerEmail, command.cardToken, command.browser)
    }

    override suspend fun find(organizationId: UUID, appKey: String): AutoRenewalView = view(withCardDetails(current(organizationId, appKey)))

    /** Completa una vez los datos visibles de la tarjeta cuando el alta llegó sin ellos. */
    private suspend fun withCardDetails(r: AutoRenewal): AutoRenewal {
        val cipher = r.card.tokenCipher ?: return r
        val keyId = r.card.tokenKeyId ?: return r
        if (r.card.last4 != null || r.status == AutoRenewalStatus.CANCELLED) return r
        val info = payments.describeSavedCard(r.organizationId.toString(), vault.open(cipher, keyId, r.subscriptionId))?.takeIf { it.last4 != null } ?: return r
        val next = r.copy(card = r.card.copy(brand = info.brand, last4 = info.last4, expiry = info.expiry), updatedAt = now())
        renewals.save(next) // si otro cambio se adelantó, se completará en la siguiente consulta
        return next
    }

    override suspend fun cancel(organizationId: UUID, appKey: String, actor: Actor, correlationId: String?): AutoRenewalView {
        val current = current(organizationId, appKey)
        if (current.status == AutoRenewalStatus.CANCELLED) return view(current)
        val cancelled = current.cancelled("customer_request", now())
        if (!renewals.save(cancelled)) throw ConflictException("the automatic renewal was modified concurrently")
        record(actor, "cancelled", cancelled, correlationId)
        return view(cancelled)
    }

    override suspend fun chargeDue(): Int {
        val due = renewals.listDue(now(), BATCH)
        for (r in due) {
            try { renew(r) } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                log.warn("auto renewal {} failed: {}", r.id, e.javaClass.simpleName) // se reintenta sin adelantar a las demás
                renewals.save(r.postponed(now().plus(RETRY_ERROR), now()))
            }
        }
        return due.size
    }

    private suspend fun renew(r: AutoRenewal) {
        val now = now()
        val dueAt = r.dueAt!!
        val sub = subscriptions.findLive(r.organizationId, r.appKey)?.takeIf { it.subscriptionId == r.subscriptionId && !it.cancelAtPeriodEnd }
        if (sub == null) { update(r.cancelled("subscription_ended", now), "cancelled"); return }
        val periodEnd = sub.periodEnd
        when {
            periodEnd != null && periodEnd.isAfter(now) -> { renewals.save(r.scheduled(periodEnd, now)); return } // ya se renovó por otra vía
            sub.status != "ACTIVE" -> { renewals.save(r.postponed(now.plus(Duration.ofDays(1)), now)); return }
        }
        val price = nextPrice(sub)
        if (price == null || !renews(price) || !r.consent.covers(price.amountMinor, price.currency, price.period)) {
            stop(r, AutoRenewal.CONSENT_REQUIRED, now); return
        }
        val invoice = recurring.forPeriod(r.organizationId, r.appKey, r.subscriptionId, price, UsageRules.periodOf(dueAt), system, null)
        when {
            invoice.status == InvoiceStatus.PAID -> { activation.onInvoicePaid(invoice, false); return } // registrada a mano
            // La factura pudo existir de antes con otros conceptos: tampoco se cobra más de lo aceptado.
            !r.consent.covers(invoice.totalMinor, invoice.currency, price.period) -> { stop(r, AutoRenewal.CONSENT_REQUIRED, now); return }
            payments.hasUnresolvedCardPayment(PaymentPurpose.INVOICE, invoice.id) -> {
                if (now.isAfter(dueAt.plus(AutoRenewal.UNRESOLVED_AFTER))) stop(r, AutoRenewal.UNRESOLVED, now)
                else renewals.save(r.postponed(now.plus(Duration.ofDays(1)), now))
                return
            }
            r.attempts > AutoRenewal.RETRY_DELAYS.size -> { stop(r, AutoRenewal.DECLINED, now); return }
        }
        val token = vault.open(r.card.tokenCipher!!, r.card.tokenKeyId!!, r.subscriptionId)
        val result = try { charge(invoice, r.payerEmail, token, null) }
        catch (e: PaymentNotSentException) { throw e } // no salió: se repite pronto y no cuenta como intento
        catch (_: PaymentProviderException) { renewals.save(r.awaitingResult(now())); return }
        when (result.status) {
            "SUCCEEDED" -> Unit // la liquidación de la factura ya la programó de nuevo
            "PENDING" -> renewals.save(r.awaitingResult(now()))
            else -> r.declined(now()).let { next -> if (update(next, "declined", mapOf("attempts" to next.attempts.toString()))) mailer.notCharged(next) }
        }
    }

    private suspend fun stop(r: AutoRenewal, reason: String, now: Instant) {
        val failed = r.failed(reason, now)
        if (update(failed, "failed", mapOf("reason" to reason))) mailer.notCharged(failed)
    }

    private suspend fun update(next: AutoRenewal, action: String, meta: Map<String, String> = emptyMap()): Boolean {
        if (!renewals.save(next)) return false // la liquidación u otro cambio se adelantó
        record(system, action, next, null, meta)
        return true
    }

    override suspend fun sendNotices(): Int {
        val now = now()
        var sent = 0
        for (r in renewals.listToNotify(now, now.plus(noticeBefore), BATCH)) {
            val sub = subscriptions.findLive(r.organizationId, r.appKey)
            if (sub == null || sub.subscriptionId != r.subscriptionId || sub.cancelAtPeriodEnd) continue
            try {
                mailer.upcoming(r)
                renewals.save(r.copy(noticeSentFor = r.dueAt, updatedAt = now))
                sent++
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                log.warn("renewal notice {} failed: {}", r.id, e.javaClass.simpleName)
            }
        }
        return sent
    }

    private suspend fun charge(invoice: Invoice, email: String, token: String, browser: ThreeDsBrowser?): CardPaymentResult = payments.startCardPayment(
        CardPaymentRequest(PaymentPurpose.INVOICE, invoice.id, invoice.organizationId, invoice.totalMinor, invoice.currency,
            "STUVVION invoice ${invoice.period} (${invoice.appKey})", email, token, invoice.organizationId.toString(), threeDs = browser),
    )

    /** Al renovar entra en vigor el cambio de plan programado, si lo hay. */
    private suspend fun nextPrice(sub: TenantSubscriptionView): PlanPrice? = pricing.price(sub.pendingPlanVersionId ?: sub.planVersionId)
    private fun renews(price: PlanPrice) = price.chargeType == "RECURRING" && price.period != null && price.amountMinor > 0

    private suspend fun current(organizationId: UUID, appKey: String): AutoRenewal =
        subscriptions.findLive(organizationId, appKey)?.let { renewals.find(it.subscriptionId) } ?: throw NotFoundException("automatic renewal")

    private fun view(r: AutoRenewal) = AutoRenewalView(r.status, r.consent.amountMinor, r.consent.currency, r.consent.period,
        r.nextAttemptAt.takeIf { r.status == AutoRenewalStatus.ACTIVE }, r.card.brand, r.card.last4, r.card.expiry, r.reason)

    private suspend fun record(actor: Actor, action: String, r: AutoRenewal, correlationId: String?, meta: Map<String, String> = emptyMap()) =
        audit.record(AuditRecord(actor, "billing.auto_renewal.$action", "auto_renewal", r.id.toString(), r.organizationId, AuditOutcome.SUCCESS, correlationId,
            meta + ("appKey" to r.appKey)))

    private companion object {
        const val BATCH = 50
        val RETRY_ERROR: Duration = Duration.ofHours(1)
        val log: org.slf4j.Logger = org.slf4j.LoggerFactory.getLogger(AutoRenewalService::class.java)
    }
}
