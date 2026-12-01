package org.stuvvion.management.privacy.application.service

import java.time.Duration

/** Plazos configurables. Los valores por defecto son una referencia de trabajo: confirmar con el asesor legal / la normativa vigente [VERIFICAR]. */
data class PrivacySettings(
    val subjectRequestResponse: Duration = Duration.ofDays(15),
    val breachAuthorityNotification: Duration = Duration.ofHours(120),
)
