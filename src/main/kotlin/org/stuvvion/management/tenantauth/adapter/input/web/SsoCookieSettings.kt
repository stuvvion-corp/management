package org.stuvvion.management.tenantauth.adapter.input.web

import java.time.Duration
import org.springframework.http.ResponseCookie

/**
 * The shared sign-in cookie. HttpOnly (scripts never read it), Secure, SameSite=Lax and limited to the customer auth path.
 * `domain` is the registrable parent shared by the apps (e.g. `.stuvvion.com`); empty = host-only cookie (local development).
 * `allowedOrigins` are the web apps allowed to use it: calls that rely on the cookie must carry one of them in `Origin`,
 * because every subdomain of the site receives the cookie.
 */
data class SsoCookieSettings(
    val name: String = "stuvvion_sso",
    val domain: String = "",
    val secure: Boolean = true,
    val maxAge: Duration = Duration.ofDays(7),
    val allowedOrigins: Set<String> = emptySet(),
) {
    fun issue(value: String): ResponseCookie = build(value, maxAge)
    fun clear(): ResponseCookie = build("", Duration.ZERO)
    fun originAllowed(origin: String?): Boolean = origin != null && origin in allowedOrigins

    private fun build(value: String, age: Duration): ResponseCookie =
        ResponseCookie.from(name, value).httpOnly(true).secure(secure).sameSite("Lax").path(PATH).maxAge(age)
            .apply { if (domain.isNotBlank()) domain(domain) }.build()

    companion object { const val PATH = "/api/v1/tenant/auth" }
}
