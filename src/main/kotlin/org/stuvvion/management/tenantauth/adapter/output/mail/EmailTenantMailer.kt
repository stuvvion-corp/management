package org.stuvvion.management.tenantauth.adapter.output.mail

import org.stuvvion.management.mail.api.MailSender
import org.stuvvion.management.mail.api.BrandedEmail
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer

/** Customer emails. The provider is chosen by the mail module; links point to the customer portal (CUSTOMER_PORTAL_URL). */
class EmailTenantMailer(private val mail: MailSender, private val from: String, private val portalUrl: String) : TenantMailer {

    override suspend fun sendEmailVerification(email: String, name: String, token: String) = send(
        email, "tenant.email-verification", "Confirma tu correo en STUVVION",
        BrandedEmail.render(
            "Confirma tu correo", listOf("Hola $name,", "Confirma tu correo para poder contratar y abrir tus aplicaciones. El enlace vence en 24 horas y solo funciona una vez."),
            BrandedEmail.Action("Confirmar mi correo", "$portalUrl/verify-email?token=$token"), footerNote = "Si no creaste la cuenta, ignora este correo.",
        ),
    )

    override suspend fun sendPasswordReset(email: String, name: String, token: String) = send(
        email, "tenant.password-reset", "Restablece tu contraseña de STUVVION",
        BrandedEmail.render(
            "Restablece tu contraseña", listOf("Hola $name,", "Recibimos una solicitud para restablecer tu contraseña. El enlace vence en 60 minutos y solo funciona una vez."),
            BrandedEmail.Action("Restablecer contraseña", "$portalUrl/reset-password?token=$token"), footerNote = "Si no fuiste tú, ignora este correo; tu contraseña no cambia.",
        ),
    )

    override suspend fun sendInvitation(email: String, name: String, organizationName: String, inviterName: String, token: String) = send(
        email, "tenant.invitation", "$inviterName te invitó a $organizationName en STUVVION",
        BrandedEmail.render(
            "Te invitaron a $organizationName", listOf("Hola $name,", "$inviterName te invitó a la organización $organizationName. Define tu contraseña para entrar (el enlace vence en 72 horas y solo funciona una vez)."),
            BrandedEmail.Action("Aceptar la invitación", "$portalUrl/reset-password?token=$token"),
        ),
    )

    private suspend fun send(to: String, category: String, subject: String, content: BrandedEmail.Content) =
        mail.send(EmailMessage(from = from, to = listOf(to), subject = subject, text = content.text, html = content.html, category = category))
}
