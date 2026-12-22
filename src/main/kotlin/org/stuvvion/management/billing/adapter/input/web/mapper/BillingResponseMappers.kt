package org.stuvvion.management.billing.adapter.input.web.mapper

import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceLineResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.BillingProfileResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.TaxDocumentAdminResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.TaxDocumentResponse
import org.stuvvion.management.billing.domain.model.BillingProfile
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.billing.domain.model.TaxDocument
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus

internal fun Invoice.toResponse() = InvoiceResponse(id, organizationId, appKey, period, status.name, currency, totalMinor, version,
    lines.map { InvoiceLineResponse(it.description, it.quantity, it.unitPriceMinor, it.amountMinor) })

internal fun BillingProfile.toResponse() = BillingProfileResponse.Profile(buyer.idType.name, buyer.idNumber, buyer.legalName, buyer.address, buyer.email, updatedAt)

internal fun TaxDocument.toResponse() = TaxDocumentResponse(invoiceId, status.name,
    status == TaxDocumentStatus.PENDING && lastError == TaxDocument.PROFILE_MISSING, issueDate, accessKey, authorizationNumber, authorizedAt, buyer?.email)

internal fun TaxDocument.toAdminResponse() = TaxDocumentAdminResponse(invoiceId, organizationId, status.name, externalId, accessKey, attempts, nextAttemptAt,
    lastError, createdAt, updatedAt)
