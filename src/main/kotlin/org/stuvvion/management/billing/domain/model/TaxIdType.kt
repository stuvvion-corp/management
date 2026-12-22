package org.stuvvion.management.billing.domain.model

/** Tipo de identificación del comprador. [sriCode]: tabla 6 de la ficha técnica del SRI. */
enum class TaxIdType(val sriCode: String) { RUC("04"), CEDULA("05"), PASSPORT("06"), FOREIGN_ID("08") }
