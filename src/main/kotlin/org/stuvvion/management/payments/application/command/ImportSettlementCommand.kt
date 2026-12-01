package org.stuvvion.management.payments.application.command

import java.time.Instant
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.SettlementLine

data class ImportSettlementCommand(val provider: PaymentProvider, val periodFrom: Instant, val periodTo: Instant, val lines: List<SettlementLine>)
