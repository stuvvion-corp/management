package org.stuvvion.management.billing

import org.junit.jupiter.api.Assertions.assertThrows
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.billing.application.port.output.BillingProfileRepository
import org.stuvvion.management.billing.application.port.output.ElectronicInvoiceIssuer
import org.stuvvion.management.billing.application.port.output.TaxDocumentRepository
import org.stuvvion.management.billing.application.result.EmissionRefused
import org.stuvvion.management.billing.application.result.EmissionRequest
import org.stuvvion.management.billing.application.result.EmissionUnavailable
import org.stuvvion.management.billing.application.result.IssuedInvoice
import org.stuvvion.management.billing.application.service.BillingProfileService
import org.stuvvion.management.billing.application.service.InvoicePaymentSettlement
import org.stuvvion.management.billing.application.service.InvoiceRefundSettlement
import org.stuvvion.management.billing.application.service.TaxDocumentService
import org.stuvvion.management.billing.domain.model.BillingCaller
import org.stuvvion.management.billing.domain.model.BillingProfile
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxDocument
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus
import org.stuvvion.management.billing.domain.model.TaxIdType
import org.stuvvion.management.catalog.api.ApplicationDirectory
import org.stuvvion.management.catalog.api.model.ApplicationRef
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.support.FakeInvoices
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class TaxDocumentServiceTest {
    // 02:00 UTC del día 6 son las 21:00 del día 5 en Ecuador.
    private var now = Instant.parse("2026-12-06T02:00:00Z")
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId) = this
        override fun instant() = now
    }
    private val org = UUID.randomUUID()
    private val tenant = BillingCaller.Tenant(org)
    private val owner = Actor("owner", ActorType.PLATFORM_USER)
    private val buyer = TaxBuyer.of(TaxIdType.CEDULA, "1710034065", "Ana Pérez", "Quito", "Ana@Example.com")

    private class Documents : TaxDocumentRepository {
        val rows = LinkedHashMap<UUID, TaxDocument>()
        override suspend fun insertIfAbsent(document: TaxDocument) = rows.putIfAbsent(document.invoiceId, document) == null
        override suspend fun find(invoiceId: UUID) = rows[invoiceId]
        override suspend fun listByOrganization(organizationId: UUID, limit: Int) = rows.values.filter { it.organizationId == organizationId }
        override suspend fun listByStatus(status: TaxDocumentStatus?, limit: Int) = rows.values.filter { status == null || it.status == status }
        override suspend fun listDue(now: Instant, limit: Int) =
            rows.values.filter { it.status in setOf(TaxDocumentStatus.PENDING, TaxDocumentStatus.SENT) && !it.nextAttemptAt.isAfter(now) }
        override suspend fun update(document: TaxDocument): TaxDocument? {
            if (rows[document.invoiceId]?.version != document.version) return null
            return document.copy(version = document.version + 1).also { rows[document.invoiceId] = it }
        }
    }

    private class Profiles : BillingProfileRepository {
        val rows = HashMap<UUID, BillingProfile>()
        override suspend fun find(organizationId: UUID) = rows[organizationId]
        override suspend fun save(profile: BillingProfile) { rows[profile.organizationId] = profile }
    }

    private class Issuer : ElectronicInvoiceIssuer {
        val requests = mutableListOf<EmissionRequest>()
        val id: UUID = UUID.randomUUID()
        var onEmit: suspend () -> IssuedInvoice = { answer(IssuedInvoice.Outcome.IN_PROGRESS) }
        var onStatus: () -> IssuedInvoice = { answer(IssuedInvoice.Outcome.AUTHORIZED) }
        fun answer(outcome: IssuedInvoice.Outcome, error: String? = null) =
            IssuedInvoice(id, "KEY", outcome, if (outcome == IssuedInvoice.Outcome.AUTHORIZED) "AUTH" else null, null, error)
        override suspend fun emit(request: EmissionRequest): IssuedInvoice { requests += request; return onEmit() }
        override suspend fun status(externalId: UUID) = onStatus()
        override suspend fun pdf(externalId: UUID) = byteArrayOf(1)
    }

    private val documents = Documents()
    private val profiles = Profiles()
    private val issuer = Issuer()
    private val invoices = FakeInvoices()
    private val audit = RecordingAudit()
    private val apps = object : ApplicationDirectory { override suspend fun listActive() = listOf(ApplicationRef("cms", "StuvGraph", "CMS")) }
    private fun service(enabled: Boolean = true) =
        TaxDocumentService(documents, profiles, invoices, issuer, apps, audit, PassThroughTx, clock, BigDecimal(15), enabled)
    private val service = service()
    private val profileService = BillingProfileService(profiles, documents, audit, PassThroughTx, clock, true)

    private suspend fun paid(currency: String = "USD", tax: TaxDocumentService = service): Invoice {
        val inv = Invoice(UUID.randomUUID(), org, "cms", "2026-12", UUID.randomUUID(), UUID.randomUUID(), InvoiceStatus.ISSUED, currency, 11500, null, "x", now, now, 0, emptyList())
        invoices.invoices[inv.id] = inv
        InvoicePaymentSettlement(invoices, audit, PassThroughTx, clock, null, tax)
            .onSettled(PaymentSettlement(UUID.randomUUID(), PaymentPurpose.INVOICE, inv.id, org, true, "nuvei:1"))
        return inv
    }

    private suspend fun refund(inv: Invoice) = InvoiceRefundSettlement(invoices, audit, PassThroughTx, clock, service)
        .onRefunded(UUID.randomUUID(), PaymentPurpose.INVOICE, inv.id, org, true)

    private suspend fun saveProfile() = profileService.save(tenant, org, buyer, owner, null)
    private fun doc(inv: Invoice) = documents.rows.getValue(inv.id)

    @Test
    fun `a paid invoice is emitted with the customer data and followed until it is authorized`() = runTest {
        saveProfile()
        val inv = paid()
        service.processDue()
        val r = issuer.requests.single()
        assertEquals(LocalDate.parse("2026-12-05"), r.issueDate)
        assertEquals("ana@example.com", r.buyer.email)
        assertEquals("Suscripción StuvGraph, período 2026-12", r.description)
        assertEquals(10000L to 1500L, r.amount.netMinor to r.amount.taxMinor)
        assertEquals("19", r.paymentMethod)
        assertEquals(TaxDocumentStatus.SENT, doc(inv).status)
        service.processDue() // aún no toca consultar
        assertEquals(TaxDocumentStatus.SENT, doc(inv).status)
        now = now.plus(Duration.ofMinutes(2)); service.processDue()
        assertEquals(TaxDocumentStatus.AUTHORIZED, doc(inv).status)
        assertEquals("AUTH", doc(inv).authorizationNumber)
        assertEquals(1, issuer.requests.size)
    }

    @Test
    fun `an invoice paid while invoicing was off can be emitted once`() = runTest {
        saveProfile()
        val inv = paid(tax = service(enabled = false))
        assertTrue(documents.rows.isEmpty())
        assertThrows(ConflictException::class.java) { runBlocking { service(enabled = false).emit(inv.id, owner, null) } }
        assertEquals(TaxDocumentStatus.PENDING, service.emit(inv.id, owner, null).status)
        assertThrows(ConflictException::class.java) { runBlocking { service.emit(inv.id, owner, null) } }
        service.processDue()
        assertEquals(TaxDocumentStatus.SENT, doc(inv).status)
    }

    @Test
    fun `without billing data it waits and saving them releases it`() = runTest {
        val inv = paid()
        service.processDue()
        assertEquals(TaxDocument.PROFILE_MISSING, doc(inv).lastError); assertTrue(issuer.requests.isEmpty())
        saveProfile(); service.processDue()
        assertEquals(TaxDocumentStatus.SENT, doc(inv).status)
    }

    @Test
    fun `an unknown result repeats exactly the same request even if the customer data changed`() = runTest {
        saveProfile()
        val inv = paid()
        issuer.onEmit = { throw EmissionUnavailable("einvoicing_timeout") }
        service.processDue()
        assertEquals(TaxDocumentStatus.PENDING, doc(inv).status)
        profileService.save(tenant, org, buyer.copy(legalName = "Otro nombre"), owner, null)
        now = now.plus(Duration.ofDays(1)); issuer.onEmit = { issuer.answer(IssuedInvoice.Outcome.IN_PROGRESS) }
        service.processDue()
        assertEquals(issuer.requests[0], issuer.requests[1])
    }

    @Test
    fun `a refused request that created nothing uses fresh data next time`() = runTest {
        saveProfile()
        val inv = paid()
        issuer.onEmit = { throw EmissionRefused("einvoicing_http_409", false) }
        service.processDue()
        assertEquals(TaxDocumentStatus.PENDING, doc(inv).status); assertNull(doc(inv).buyer)
        now = now.plus(Duration.ofDays(1)); service.processDue()
        assertEquals(LocalDate.parse("2026-12-06"), issuer.requests[1].issueDate)
    }

    @Test
    fun `invalid data is rejected and saving the customer data again reissues it with a new key`() = runTest {
        saveProfile()
        val inv = paid()
        issuer.onEmit = { throw EmissionRefused("einvoicing_http_422", true) }
        service.processDue()
        assertEquals(TaxDocumentStatus.REJECTED, doc(inv).status)
        issuer.onEmit = { issuer.answer(IssuedInvoice.Outcome.AUTHORIZED) }
        saveProfile(); service.processDue()
        assertEquals(TaxDocumentStatus.AUTHORIZED, doc(inv).status)
        assertEquals(listOf("${inv.id}-1", "${inv.id}-2"), issuer.requests.map { it.idempotencyKey })
    }

    @Test
    fun `a rejection by the tax authority is only reissued by the billing team`() = runTest {
        saveProfile()
        val inv = paid()
        issuer.onEmit = { issuer.answer(IssuedInvoice.Outcome.REJECTED, "devuelta") }
        service.processDue()
        saveProfile()
        assertEquals(TaxDocumentStatus.REJECTED, doc(inv).status)
        service.reissue(inv.id, owner, null)
        assertEquals(TaxDocumentStatus.PENDING, doc(inv).status)
        assertFailsWith<ConflictException> { service.reissue(inv.id, owner, null) }
    }

    @Test
    fun `a refund cancels an unsent invoice and asks to void a sent one`() = runTest {
        val unsent = paid(); refund(unsent)
        assertEquals(TaxDocumentStatus.CANCELLED, doc(unsent).status)
        saveProfile()
        val sent = paid(); service.processDue(); refund(sent)
        assertEquals(TaxDocumentStatus.VOID_REQUIRED, doc(sent).status)
        service.confirmVoided(sent.id, owner, null)
        assertEquals(TaxDocumentStatus.VOIDED, doc(sent).status)
    }

    @Test
    fun `a refund while the invoice is being emitted keeps the void request and the document to void`() = runTest {
        saveProfile()
        val inv = paid()
        issuer.onEmit = { refund(inv); issuer.answer(IssuedInvoice.Outcome.AUTHORIZED) }
        service.processDue()
        assertEquals(TaxDocumentStatus.VOID_REQUIRED, doc(inv).status)
        assertEquals(issuer.id, doc(inv).externalId)
    }

    @Test
    fun `one failing invoice does not stop the others`() = runTest {
        saveProfile()
        val first = paid(); val second = paid()
        var calls = 0
        issuer.onEmit = { if (calls++ == 0) error("boom") else issuer.answer(IssuedInvoice.Outcome.IN_PROGRESS) }
        service.processDue()
        assertEquals(TaxDocumentStatus.PENDING, doc(first).status); assertEquals(1, doc(first).attempts)
        assertEquals(TaxDocumentStatus.SENT, doc(second).status)
    }

    @Test
    fun `payment requires the billing data only when electronic invoicing is on`() = runTest {
        assertEquals("billing_profile_required", assertFailsWith<ConflictException> { service.requireProfile(org) }.message)
        saveProfile(); service.requireProfile(org)
        service(enabled = false).requireProfile(UUID.randomUUID())
    }

    @Test
    fun `nothing is queued when it is off or the invoice is not in dollars`() = runTest {
        paid(tax = service(enabled = false)); paid(currency = "EUR")
        assertTrue(documents.rows.isEmpty())
    }

    @Test
    fun `a tenant cannot read or change another organization`() = runTest {
        val inv = paid()
        val other = BillingCaller.Tenant(UUID.randomUUID())
        assertFailsWith<NotFoundException> { service.list(other, org) }
        assertFailsWith<NotFoundException> { service.pdf(other, org, inv.id) }
        assertFailsWith<NotFoundException> { service.pdf(other, other.organizationId, inv.id) }
        assertFailsWith<NotFoundException> { profileService.find(other, org) }
        assertFailsWith<NotFoundException> { profileService.save(other, org, buyer, owner, null) }
    }
}
