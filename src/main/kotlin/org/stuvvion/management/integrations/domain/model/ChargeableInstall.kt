package org.stuvvion.management.integrations.domain.model

import java.time.Instant
import java.util.UUID

/** Instalación que estuvo activa durante un periodo, con las condiciones congeladas al solicitarla. */
data class ChargeableInstall(
    val installId: UUID,
    val integrationKey: String,
    val terms: CommercialTerms,
    val activatedAt: Instant,
    val disabledAt: Instant?,
)
