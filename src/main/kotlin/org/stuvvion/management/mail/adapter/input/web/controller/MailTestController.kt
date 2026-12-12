package org.stuvvion.management.mail.adapter.input.web.controller

import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import org.stuvvion.management.mail.adapter.input.web.dto.request.TestEmailRequest
import org.stuvvion.management.mail.adapter.input.web.dto.response.TestEmailResponse
import org.stuvvion.management.mail.api.MailDeliveryException
import org.stuvvion.management.mail.application.port.input.SendTestEmail
import org.stuvvion.management.shared.adapter.input.web.RequestContext

/** Sends a test email with the active provider (scope `credentials:write`). The attempt is written to the audit log. */
@RestController
@RequestMapping("/api/v1/platform/mail")
class MailTestController(private val mail: SendTestEmail) {

    @PostMapping("/test")
    suspend fun test(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody body: TestEmailRequest): TestEmailResponse =
        try {
            TestEmailResponse(mail.sendTest(RequestContext.actor(jwt), body.to.trim()), true)
        } catch (e: MailDeliveryException) {
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, e.message)
        }
}
