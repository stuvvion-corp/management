package org.stuvvion.management.adminauth.adapter.input.web.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.adminauth.adapter.input.web.dto.response.AuthConfigResponse

/** Descubrimiento público para frontends y para la app Owner (sin secretos). */
@RestController
@RequestMapping("/api/v1/auth")
class AuthConfigController {
    @GetMapping("/config")
    fun config() = AuthConfigResponse(
        loginUrl = "/api/v1/auth/login", twoFactorChallengeUrl = "/api/v1/auth/two-factor-challenge", refreshUrl = "/api/v1/auth/refresh",
        logoutUrl = "/api/v1/auth/logout", forgotPasswordUrl = "/api/v1/auth/forgot-password", resetPasswordUrl = "/api/v1/auth/reset-password",
        mfaMethods = listOf("totp", "recovery_code"),
    )
}
