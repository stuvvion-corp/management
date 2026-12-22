package org.stuvvion.management.billing

import java.math.BigDecimal
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.billing.domain.model.TaxBreakdown
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxIdType
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class TaxBuyerAndBreakdownTest {
    @Test
    fun `cedula and RUC are validated`() {
        assertTrue(TaxBuyer.isCedula("1710034065"))
        for (bad in listOf("1710034066", "9910034065", "171003406", "17100340ab")) assertFalse(TaxBuyer.isCedula(bad), bad)
        assertTrue(TaxBuyer.isRuc("1790016919001"))
        for (bad in listOf("1790016919000", "179001691900", "9990016919001")) assertFalse(TaxBuyer.isRuc(bad), bad)
    }

    @Test
    fun `text is trimmed and invalid fields are refused by name`() {
        assertEquals("Ana", TaxBuyer.of(TaxIdType.PASSPORT, " AB1234 ", " Ana ", "Quito", "a@b.ec").legalName)
        fun code(name: String = "Ana", address: String = "Quito", email: String = "a@b.ec") =
            assertFailsWith<InvalidInputException> { TaxBuyer.of(TaxIdType.PASSPORT, "AB1234", name, address, email) }.message
        assertEquals("legal_name_invalid", code(name = "Ana\nPérez")); assertEquals("address_invalid", code(address = " ")); assertEquals("email_invalid", code(email = "a@b"))
    }

    @Test
    fun `net plus tax never exceeds the charge nor falls short by more than a cent`() {
        val vat = BigDecimal(15)
        assertEquals(TaxBreakdown(10000, 1500), TaxBreakdown.ofGross(11500, vat))
        assertEquals(7999L, TaxBreakdown.ofGross(8000, vat).totalMinor)
        for (gross in 1L..20_000L) assertTrue(gross - TaxBreakdown.ofGross(gross, vat).totalMinor in 0..1, "$gross")
        assertEquals(TaxBreakdown(500, 0), TaxBreakdown.ofGross(500, BigDecimal.ZERO))
    }
}
