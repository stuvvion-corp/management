package org.stuvvion.management.billing.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

/** A quién se emite la factura electrónica. */
data class TaxBuyer(val idType: TaxIdType, val idNumber: String, val legalName: String, val address: String, val email: String) {
    companion object {
        private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
        private val FOREIGN = Regex("^[A-Za-z0-9-]{3,20}$")
        private val CONTROL = Regex("\\p{Cntrl}")

        fun of(idType: TaxIdType, idNumber: String, legalName: String, address: String, email: String): TaxBuyer {
            val buyer = TaxBuyer(idType, idNumber.trim(), legalName.trim(), address.trim(), email.trim().lowercase())
            val validId = when (idType) {
                TaxIdType.RUC -> isRuc(buyer.idNumber)
                TaxIdType.CEDULA -> isCedula(buyer.idNumber)
                TaxIdType.PASSPORT, TaxIdType.FOREIGN_ID -> buyer.idNumber.matches(FOREIGN)
            }
            if (!validId) throw InvalidInputException("tax_id_invalid")
            if (!validText(buyer.legalName, 300)) throw InvalidInputException("legal_name_invalid")
            if (!validText(buyer.address, 300)) throw InvalidInputException("address_invalid")
            if (buyer.email.length > 250 || !buyer.email.matches(EMAIL)) throw InvalidInputException("email_invalid")
            return buyer
        }

        private fun validText(value: String, max: Int) = value.isNotBlank() && value.length <= max && !value.contains(CONTROL)

        /** Módulo 10 de la cédula ecuatoriana. */
        fun isCedula(value: String): Boolean {
            if (value.length != 10 || value.any { it !in '0'..'9' } || !validProvince(value)) return false
            val sum = value.take(9).mapIndexed { i, c -> (c - '0').let { d -> if (i % 2 == 0) (d * 2).let { if (it > 9) it - 9 else it } else d } }.sum()
            return (10 - sum % 10) % 10 == value.last() - '0'
        }

        /** Solo formato: el SRI ya emite RUC de sociedades que no cumplen el módulo 11. */
        fun isRuc(value: String): Boolean =
            value.length == 13 && value.all { it in '0'..'9' } && validProvince(value) && !value.endsWith("000")

        private fun validProvince(value: String) = value.take(2).toInt().let { it in 1..24 || it == 30 }
    }
}
