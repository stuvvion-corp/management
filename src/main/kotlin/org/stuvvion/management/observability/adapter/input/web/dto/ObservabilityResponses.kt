package org.stuvvion.management.observability.adapter.input.web.dto

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.observability.application.result.Overview
import org.stuvvion.management.observability.application.result.RequestPage
import org.stuvvion.management.observability.domain.model.ApiHealth
import org.stuvvion.management.observability.domain.model.Attention
import org.stuvvion.management.observability.domain.model.Caller
import org.stuvvion.management.observability.domain.model.PaymentTotals
import org.stuvvion.management.observability.domain.model.TaxDocumentTotals

data class ObservabilityOverviewResponse(
    val period: String, val from: Instant, val attention: Attention, val payments: PaymentTotals, val previousPayments: PaymentTotals,
    val taxDocuments: TaxDocumentTotals, val api: ApiHealth,
)

data class RequestResponse(
    val id: Long, val requestId: UUID, val caller: Caller, val client: String?, val organizationId: UUID?, val method: String, val route: String,
    val status: Int, val durationMs: Int, val error: String?, val createdAt: Instant,
)

data class RequestPageResponse(val items: List<RequestResponse>, val nextBefore: Long?)

fun Overview.toResponse() = ObservabilityOverviewResponse(period.key, from, attention, payments, previousPayments, taxDocuments, api)

fun RequestPage.toResponse() = RequestPageResponse(
    items.map { (id, r) -> RequestResponse(id, r.requestId, r.caller, r.client, r.organizationId, r.method, r.route, r.status, r.durationMs, r.error, r.createdAt) }, nextBefore,
)
