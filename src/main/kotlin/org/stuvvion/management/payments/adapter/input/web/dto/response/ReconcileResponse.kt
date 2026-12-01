package org.stuvvion.management.payments.adapter.input.web.dto.response

data class ReconcileResponse(val checked: Int, val settled: Int, val expired: Int, val refundsUpdated: Int, val unsupported: Int)
