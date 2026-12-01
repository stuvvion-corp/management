package org.stuvvion.management.payments.domain.model

enum class SettlementFindingKind {
    /** El proveedor liquidó un cobro que no existe como exitoso en nuestro sistema (posible cobro no registrado). */
    UNKNOWN_PAYMENT,
    /** Nuestro cobro exitoso del periodo no aparece en la liquidación (posible cobro no liquidado o fuera de periodo). */
    MISSING_IN_SETTLEMENT,
    AMOUNT_MISMATCH,
    CURRENCY_MISMATCH,
    /** La misma referencia aparece más de una vez en el extracto. */
    DUPLICATE_LINE,
}
