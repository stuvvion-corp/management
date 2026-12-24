package org.stuvvion.management.payments

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.stuvvion.management.payments.domain.service.ReversalCutoff

/** Medianet 17:00 y DataFast 17:50 en Guayaquil (UTC-5). */
class ReversalCutoffTest {
    private val cutoff = ReversalCutoff.parse("17:50, 17:00")
    private fun check(paid: String, deadline: String) = assertEquals(Instant.parse(deadline), cutoff.deadline(Instant.parse(paid)))

    @Test fun `a morning payment can be reversed until the first cutoff of the day`() = check("2026-12-24T15:00:00Z", "2026-12-24T22:00:00Z")
    @Test fun `between both cutoffs the second one applies`() = check("2026-12-24T22:20:00Z", "2026-12-24T22:50:00Z")
    @Test fun `after the last cutoff it lasts until the next day`() = check("2026-12-24T23:30:00Z", "2026-12-25T22:00:00Z")
    @Test fun `the day is the one in Guayaquil, not in UTC`() = check("2026-12-25T03:00:00Z", "2026-12-25T22:00:00Z")
}
