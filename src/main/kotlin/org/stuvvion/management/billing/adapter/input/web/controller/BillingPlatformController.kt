package org.stuvvion.management.billing.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.billing.adapter.input.web.dto.request.RateRequest
import org.stuvvion.management.billing.adapter.input.web.dto.request.TransitionRequest
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceDiscrepancyResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceReconciliationResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.RateResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.RunResultResponse
import org.stuvvion.management.billing.adapter.input.web.mapper.toResponse
import org.stuvvion.management.billing.application.port.input.ManageInvoices
import org.stuvvion.management.billing.application.port.input.ManageRates
import org.stuvvion.management.billing.application.port.input.QueryInvoices
import org.stuvvion.management.billing.application.port.input.RunBilling
import org.stuvvion.management.shared.adapter.input.web.RequestContext

@RestController
class BillingPlatformController(
    private val run: RunBilling, private val rates: ManageRates,
    private val manage: ManageInvoices, private val query: QueryInvoices,
) {
    @PutMapping("/api/v1/platform/billing/rates")
    suspend fun upsertRate(
        @AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: RateRequest,
        @RequestHeader("X-Correlation-Id", required = false) corr: String?,
    ): RateResponse = rates.upsert(b.planVersionId, b.metric, b.currency, b.priceMinor, b.perUnits, RequestContext.actor(jwt), RequestContext.correlationId(corr))
        .let { RateResponse(it.id, it.planVersionId, it.metric, it.currency, it.priceMinor, it.perUnits) }

    @PostMapping("/api/v1/platform/billing/runs")
    suspend fun runPeriod(
        @AuthenticationPrincipal jwt: Jwt, @RequestParam period: String,
        @RequestParam(required = false) organizationId: UUID?, @RequestParam(defaultValue = "false") advance: Boolean,
        @RequestHeader("X-Correlation-Id", required = false) corr: String?,
    ): RunResultResponse = run.run(period, RequestContext.actor(jwt), RequestContext.correlationId(corr), organizationId, advance)
        .let { RunResultResponse(it.period, it.created, it.skippedExisting, it.skippedEmpty) }

    @PostMapping("/api/v1/platform/billing/invoices/{id}/issue")
    suspend fun issue(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: TransitionRequest,
                      @RequestHeader("X-Correlation-Id", required = false) corr: String?): InvoiceResponse =
        manage.issue(id, b.expectedVersion, RequestContext.actor(jwt), RequestContext.correlationId(corr)).toResponse()

    @PostMapping("/api/v1/platform/billing/invoices/{id}/pay")
    suspend fun pay(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: TransitionRequest,
                    @RequestHeader("X-Correlation-Id", required = false) corr: String?): InvoiceResponse =
        manage.pay(id, b.expectedVersion, RequestContext.actor(jwt), RequestContext.correlationId(corr)).toResponse()

    @PostMapping("/api/v1/platform/billing/invoices/{id}/void")
    suspend fun void(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: TransitionRequest,
                     @RequestHeader("X-Correlation-Id", required = false) corr: String?): InvoiceResponse =
        manage.void(id, b.expectedVersion, b.reason.orEmpty(), RequestContext.actor(jwt), RequestContext.correlationId(corr)).toResponse()

    @GetMapping("/api/v1/platform/billing/reconciliation")
    suspend fun reconciliation(
        @RequestParam(required = false) afterId: UUID?,
        @RequestParam(defaultValue = "200") limit: Int,
    ): InvoiceReconciliationResponse {
        val page = query.reconcile(afterId, limit)
        return InvoiceReconciliationResponse(
            items = page.items.map {
                InvoiceDiscrepancyResponse(it.invoiceId, it.totalMinor, it.linesSumMinor)
            },
            nextAfterId = page.nextAfterId,
            hasMore = page.hasMore,
        )
    }
}