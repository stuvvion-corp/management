package org.stuvvion.management.shared

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test
import org.stuvvion.management.shared.adapter.input.web.ApiExceptionHandler
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

class PaymentErrorMappingTest {
    @Test fun `a charge that was never sent is told apart from one with an unknown result`() {
        val handler = ApiExceptionHandler()
        assertEquals(503, handler.paymentNotSent(PaymentNotSentException("nuvei_unreachable")).status)
        assertEquals(502, handler.paymentProvider(PaymentProviderException("nuvei_unreachable")).status)
    }
}
