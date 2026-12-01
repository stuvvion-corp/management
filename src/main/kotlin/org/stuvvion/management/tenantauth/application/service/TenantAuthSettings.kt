package org.stuvvion.management.tenantauth.application.service

import java.time.Duration

data class TenantAuthSettings(
    val maxFailedAttempts: Int = 5,
    val lockDuration: Duration = Duration.ofMinutes(15),
    val verifyTokenTtl: Duration = Duration.ofHours(24),
    val resetTokenTtl: Duration = Duration.ofMinutes(60),
    val inviteTokenTtl: Duration = Duration.ofHours(72),
    val launchCodeTtl: Duration = Duration.ofSeconds(60),
    val refreshTtl: Duration = Duration.ofDays(7),
    val sessionAbsoluteMax: Duration = Duration.ofDays(30),
    /** Días de prueba al contratar por autoservicio un plan de pago (los planes gratuitos no tienen prueba). 0 = sin prueba. */
    val selfServiceTrialDays: Int = 14,
    /** appKey → URL base a la que se redirige al cliente para abrir la app (p. ej. https://cms.example.com/management/sso). */
    val appLaunchUrls: Map<String, String> = emptyMap(),
)
