package org.stuvvion.management.privacy.domain.model

import java.time.Instant
import java.util.UUID

/** Registro de actividades de tratamiento (RoPA) / inventario de datos. No contiene datos personales, describe el tratamiento. */
data class ProcessingActivity(
    val id: UUID,
    val name: String,
    val purpose: String,
    val legalBasis: LegalBasis,
    val dataCategories: List<String>,
    val dataSubjects: List<String>,
    val recipients: List<String>,
    val processors: List<String>,
    val retentionPeriod: String,
    val internationalTransfers: String?,
    val securityMeasures: List<String>,
    val owner: String,
    val active: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
)
