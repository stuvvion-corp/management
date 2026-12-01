package org.stuvvion.management.adminauth.application.service

import java.time.Duration

data class AuthSettings(
    val maxFailedAttempts: Int = 5,
    val lockDuration: Duration = Duration.ofMinutes(15),
    val resetTokenTtl: Duration = Duration.ofMinutes(60),
    val inviteTokenTtl: Duration = Duration.ofHours(72),
    val mfaChallengeTtl: Duration = Duration.ofMinutes(5),
    val refreshTtl: Duration = Duration.ofDays(7),
    val sessionAbsoluteMax: Duration = Duration.ofDays(30),
    val totpIssuer: String = "STUVVION Management",
)
