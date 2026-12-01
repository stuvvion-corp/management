package org.stuvvion.management.payments.domain.model

data class ProviderRefundResult(val outcome: RefundOutcome, val providerRefundId: String?, val failureReason: String?)
