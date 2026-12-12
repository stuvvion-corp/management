package org.stuvvion.management.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.credentials.api.CredentialContributor
import org.stuvvion.management.credentials.api.CredentialResolver
import org.stuvvion.management.mail.adapter.output.disabled.DisabledEmailProvider
import org.stuvvion.management.mail.adapter.output.resend.ResendEmailProvider
import org.stuvvion.management.mail.adapter.output.smtp.SmtpEmailProvider
import org.stuvvion.management.mail.application.port.output.EmailProvider
import org.stuvvion.management.mail.application.service.MailCredentialDefinitions
import org.stuvvion.management.mail.application.service.RoutingMailSender

/**
 * Outbound email, decoupled from the provider. To add one (e.g. Amazon SES): implement [EmailProvider] in
 * `mail.adapter.output.<name>` and register it below as a bean with an @Order. Its settings appear in the credentials area automatically.
 * Order matters only when `mail.provider` is empty: the first provider with complete settings is used.
 */
@Configuration
class MailWiringConfig {

    @Bean @Order(10)
    fun resendEmailProvider(@Value("\${management.mail.resend.base-url:${ResendEmailProvider.BASE_URL}}") baseUrl: String): EmailProvider =
        ResendEmailProvider(WebClient.builder().baseUrl(baseUrl.trimEnd('/')).build())

    @Bean @Order(20)
    fun smtpEmailProvider(): EmailProvider = SmtpEmailProvider()

    @Bean @Order(Ordered.LOWEST_PRECEDENCE)
    fun disabledEmailProvider(): EmailProvider = DisabledEmailProvider()

    @Bean
    fun mailCredentialDefinitions(emailProviders: List<EmailProvider>): CredentialContributor = MailCredentialDefinitions(emailProviders)

    @Bean
    fun mailSender(
        emailProviders: List<EmailProvider>, credentials: CredentialResolver, audit: AuditRecorder,
        @Value("\${management.adminauth.mail-from:no-reply@localhost}") testFrom: String,
    ) = RoutingMailSender(emailProviders, credentials, audit, testFrom)
}
