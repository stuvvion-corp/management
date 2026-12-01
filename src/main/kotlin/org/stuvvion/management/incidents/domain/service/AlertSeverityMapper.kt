package org.stuvvion.management.incidents.domain.service

import org.stuvvion.management.incidents.domain.model.Severity

/** Etiqueta `severity` de Prometheus/Alertmanager → severidad de incidente. Lo desconocido es SEV3 (visible, sin paginar a nadie). */
object AlertSeverityMapper {
    fun map(label: String?): Severity = when (label?.trim()?.lowercase()) {
        "critical" -> Severity.SEV1
        "page", "high" -> Severity.SEV2
        "warning" -> Severity.SEV3
        "info", "low" -> Severity.SEV4
        else -> Severity.SEV3
    }
}
