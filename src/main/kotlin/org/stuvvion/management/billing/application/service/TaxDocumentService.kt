package org.stuvvion.management.billing.application.service

import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.billing.application.port.input.ManageTaxDocuments
import org.stuvvion.management.billing.application.port.input.ProcessTaxDocuments
import org.stuvvion.management.billing.application.port.input.QueryTaxDocuments
import org.stuvvion.management.billing.application.port.output.BillingProfileRepository
import org.stuvvion.management.billing.application.port.output.ElectronicInvoiceIssuer
import org.stuvvion.management.billing.application.port.output.InvoiceRepository
import org.stuvvion.management.billing.application.port.output.TaxDocumentRepository
import org.stuvvion.management.billing.application.result.EmissionRefused
import org.stuvvion.management.billing.application.result.EmissionRequest
import org.stuvvion.management.billing.application.result.EmissionUnavailable
import org.stuvvion.management.billing.application.result.IssuedInvoice
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.TaxBreakdown
import org.stuvvion.management.billing.domain.model.TaxDocument
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus
import org.stuvvion.management.catalog.api.ApplicationDirectory
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

/**
 * Factura electrónica de cada cobro. Al pagarse una factura se anota aquí (misma transacción) y un planificador la envía a facturación
 * electrónica, que la firma, la autoriza en el SRI y la envía por correo al cliente. Un fallo de facturación nunca afecta al cobro.
 */
class TaxDocumentService(
    private val documents: TaxDocumentRepository,
    private val profiles: BillingProfileRepository,
    private val invoices: InvoiceRepository,
    private val issuer: ElectronicInvoiceIssuer,
    private val apps: ApplicationDirectory,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val vatPercent: BigDecimal,
    private val enabled: Boolean = true,
    private val zone: ZoneId = ZoneId.of("America/Guayaquil"),
) : TaxInvoicing, ProcessTaxDocuments, QueryTaxDocuments, ManageTaxDocuments {

    private val system = Actor("billing", ActorType.SYSTEM)

    override suspend fun requireProfile(organizationId: UUID) {
        if (enabled && profiles.find(organizationId) == null) throw ConflictException("billing_profile_required")
    }

    override suspend fun onPaid(invoice: Invoice, paymentMethod: String) {
        // El SRI solo recibe dólares.
        if (!enabled || invoice.currency != "USD" || invoice.totalMinor <= 0) return
        documents.insertIfAbsent(TaxDocument.pending(invoice, paymentMethod, clock.instant()))
    }

    override suspend fun onRefunded(invoiceId: UUID) {
        val current = documents.find(invoiceId) ?: return
        val next = current.refunded(clock.instant())
        if (next == current) return
        val saved = documents.update(next) ?: throw ConflictException("tax document was modified concurrently")
        record(saved, system, null)
    }

    override suspend fun processDue(): Int {
        val due = documents.listDue(clock.instant(), BATCH)
        for (d in due) {
            try {
                if (d.status == TaxDocumentStatus.SENT) poll(d) else send(d)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Una factura con problemas no detiene a las demás.
                documents.find(d.invoiceId)?.takeIf { it.status == d.status }?.let { documents.update(it.retryLater("internal: ${e.javaClass.simpleName}", clock.instant())) }
            }
        }
        return due.size
    }

    private suspend fun send(document: TaxDocument) {
        val now = clock.instant()
        val invoice = invoices.find(document.invoiceId, null) ?: return
        val buyer = document.buyer ?: profiles.find(document.organizationId)?.buyer
        if (buyer == null) { documents.update(document.waitingForProfile(now)); return }
        // Los datos se guardan antes de llamar: si se corta la respuesta, el reintento repite la misma solicitud.
        val prepared = documents.update(document.prepared(buyer, document.issueDate ?: LocalDate.ofInstant(now, zone), now)) ?: return
        val result = try {
            issuer.emit(request(prepared, invoice))
        } catch (e: EmissionRefused) {
            val next = if (e.invalidData) prepared.rejected(e.code, now) else prepared.refused(e.code, now)
            documents.update(next)?.let { if (it.status == TaxDocumentStatus.REJECTED) record(it, system, null) }
            return
        } catch (e: EmissionUnavailable) {
            documents.update(prepared.retryLater(e.code, now)); return
        }
        apply(prepared.copy(attempts = 0), result)
    }

    private suspend fun poll(document: TaxDocument) {
        val id = document.externalId ?: return
        val result = try {
            issuer.status(id)
        } catch (e: EmissionRefused) {
            documents.update(document.retryLater(e.code, clock.instant())); return
        } catch (e: EmissionUnavailable) {
            documents.update(document.retryLater(e.code, clock.instant())); return
        }
        apply(document, result)
    }

    private suspend fun apply(document: TaxDocument, result: IssuedInvoice) {
        val now = clock.instant()
        fun merge(d: TaxDocument) = d.copy(externalId = result.id, accessKey = result.accessKey ?: d.accessKey,
            authorizationNumber = result.authorizationNumber, authorizedAt = result.authorizedAt, updatedAt = now)
        val next = when (result.outcome) {
            IssuedInvoice.Outcome.AUTHORIZED -> merge(document).copy(status = TaxDocumentStatus.AUTHORIZED, lastError = null)
            IssuedInvoice.Outcome.REJECTED -> merge(document).rejected(result.error ?: "rejected", now)
            IssuedInvoice.Outcome.IN_PROGRESS -> merge(document).copy(status = TaxDocumentStatus.SENT, attempts = document.attempts + 1,
                nextAttemptAt = now.plus(TaxDocument.backoff(document.attempts)), lastError = null)
        }
        val saved = documents.update(next)
        if (saved != null) {
            if (saved.status != document.status) record(saved, system, null)
            return
        }
        // Se devolvió el cobro mientras se emitía: conserva el estado y anota qué comprobante hay que anular.
        documents.find(document.invoiceId)?.takeIf { it.status == TaxDocumentStatus.VOID_REQUIRED }?.let { documents.update(merge(it)) }
    }

    private suspend fun request(document: TaxDocument, invoice: Invoice): EmissionRequest {
        val name = apps.listActive().firstOrNull { it.appKey == invoice.appKey }?.name ?: invoice.appKey
        val detail = if (invoice.lines.size < 2) emptyMap() else invoice.lines.take(MAX_DETAIL).associate {
            "Detalle ${it.lineNo}" to "${it.description.take(200)}: ${BigDecimal.valueOf(it.amountMinor, 2).toPlainString()} USD con IVA"
        }
        return EmissionRequest(document.idempotencyKey, document.issueDate!!, document.buyer!!, invoice.appKey.take(25),
            "Suscripción $name, período ${invoice.period}".take(300), TaxBreakdown.ofGross(invoice.totalMinor, vatPercent), document.paymentMethod, detail)
    }

    override suspend fun list(caller: BillingCaller, organizationId: UUID): List<TaxDocument> {
        authorize(caller, organizationId)
        return documents.listByOrganization(organizationId, MAX_LIST)
    }

    override suspend fun pdf(caller: BillingCaller, organizationId: UUID, invoiceId: UUID): ByteArray {
        authorize(caller, organizationId)
        val document = documents.find(invoiceId)?.takeIf { it.organizationId == organizationId } ?: throw NotFoundException("tax document")
        val id = document.externalId ?: throw ConflictException("tax_document_not_issued")
        return try {
            issuer.pdf(id)
        } catch (_: EmissionRefused) {
            throw ConflictException("tax_document_unavailable")
        } catch (_: EmissionUnavailable) {
            throw ConflictException("tax_document_unavailable")
        }
    }

    override suspend fun listByStatus(status: TaxDocumentStatus?, limit: Int) = documents.listByStatus(status, limit.coerceIn(1, MAX_LIST))

    /** Factura electrónica de un cobro ya pagado que no la tiene (p. ej. se pagó con la función apagada). La envía el planificador. */
    override suspend fun emit(invoiceId: UUID, actor: Actor, correlationId: String?): TaxDocument = tx.inTransaction {
        if (!enabled) throw ConflictException("einvoicing_disabled")
        val invoice = invoices.find(invoiceId, null) ?: throw NotFoundException("invoice")
        if (invoice.status != InvoiceStatus.PAID) throw ConflictException("only a paid invoice gets an electronic invoice")
        if (invoice.currency != "USD" || invoice.totalMinor <= 0) throw ConflictException("the SRI only accepts invoices in US dollars with a positive total")
        if (documents.find(invoiceId) != null) throw ConflictException("the invoice already has an electronic invoice")
        requireProfile(invoice.organizationId)
        documents.insertIfAbsent(TaxDocument.pending(invoice, TaxInvoicing.OTHER_FINANCIAL, clock.instant()))
        val saved = documents.find(invoiceId) ?: throw ConflictException("tax document was modified concurrently")
        record(saved, actor, correlationId)
        saved
    }

    override suspend fun reissue(invoiceId: UUID, actor: Actor, correlationId: String?) =
        change(invoiceId, TaxDocumentStatus.REJECTED, actor, correlationId) { it.reopened(clock.instant()) }

    override suspend fun confirmVoided(invoiceId: UUID, actor: Actor, correlationId: String?) =
        change(invoiceId, TaxDocumentStatus.VOID_REQUIRED, actor, correlationId) { it.copy(status = TaxDocumentStatus.VOIDED, updatedAt = clock.instant()) }

    private suspend fun change(invoiceId: UUID, from: TaxDocumentStatus, actor: Actor, correlationId: String?, next: (TaxDocument) -> TaxDocument): TaxDocument =
        tx.inTransaction {
            val current = documents.find(invoiceId) ?: throw NotFoundException("tax document")
            if (current.status != from) throw ConflictException("the tax document is not ${from.name}")
            val saved = documents.update(next(current)) ?: throw ConflictException("tax document was modified concurrently")
            record(saved, actor, correlationId)
            saved
        }

    private suspend fun record(d: TaxDocument, actor: Actor, correlationId: String?) = audit.record(
        AuditRecord(actor, "billing.tax_document.${d.status.name.lowercase()}", "invoice", d.invoiceId.toString(), d.organizationId,
            if (d.status == TaxDocumentStatus.REJECTED) AuditOutcome.FAILURE else AuditOutcome.SUCCESS, correlationId,
            buildMap { d.accessKey?.let { put("accessKey", it) } }),
    )

    private fun authorize(caller: BillingCaller, organizationId: UUID) {
        if (caller is BillingCaller.Tenant && caller.organizationId != organizationId) throw NotFoundException("tax document")
    }

    private companion object { const val BATCH = 50; const val MAX_LIST = 200; const val MAX_DETAIL = 10 }
}
