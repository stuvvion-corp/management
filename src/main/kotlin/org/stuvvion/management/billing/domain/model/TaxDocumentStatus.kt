package org.stuvvion.management.billing.domain.model

enum class TaxDocumentStatus {
    /** Por enviar a facturación electrónica (o esperando los datos fiscales del cliente). */
    PENDING,
    /** Aceptada por facturación electrónica; falta la autorización del SRI. */
    SENT,
    AUTHORIZED,
    /** Datos no válidos o rechazo del SRI: hay que corregir y volver a emitir. */
    REJECTED,
    /** El cobro se devolvió antes de emitirla. */
    CANCELLED,
    /** El cobro se devolvió con la factura ya enviada: hay que anularla ante el SRI. */
    VOID_REQUIRED,
    VOIDED,
}
