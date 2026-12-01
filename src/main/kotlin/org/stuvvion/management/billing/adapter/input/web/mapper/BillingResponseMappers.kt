package org.stuvvion.management.billing.adapter.input.web.mapper

import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceLineResponse
import org.stuvvion.management.billing.adapter.input.web.dto.response.InvoiceResponse
import org.stuvvion.management.billing.domain.model.Invoice

internal fun Invoice.toResponse() = InvoiceResponse(id, organizationId, period, status.name, currency, totalMinor, version,
    lines.map { InvoiceLineResponse(it.description, it.quantity, it.unitPriceMinor, it.amountMinor) })
