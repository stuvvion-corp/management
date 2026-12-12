package org.stuvvion.management.adminauth.adapter.output.mail

import org.stuvvion.management.adminauth.application.port.output.AuthMailer
import org.stuvvion.management.mail.api.MailSender
import org.stuvvion.management.mail.api.model.EmailMessage

/**
 * Security emails for administrators. The provider (Resend API, SMTP…) is chosen by the mail module; this class only owns the
 * content. Links point to the administration frontend (ADMIN_APP_URL).
 */
class EmailAuthMailer(private val mail: MailSender, private val from: String, private val appUrl: String) : AuthMailer {

    override suspend fun sendPasswordReset(email: String, name: String, token: String) = send(
        email, "admin.password-reset", "Restablece tu contraseña de STUVVION Management",
        "Hola $name,\n\nRecibimos una solicitud para restablecer tu contraseña. El enlace vence en 60 minutos y solo funciona una vez:\n\n" +
            "$appUrl/reset-password?token=$token\n\nSi no fuiste tú, ignora este correo; tu contraseña no cambia.",
    )

    override suspend fun sendInvitation(email: String, name: String, token: String) = send(
        email, "admin.invitation", "Invitación a STUVVION Management",
        "Hola $name,\n\nFuiste invitado como administrador. Define tu contraseña (el enlace vence en 72 horas y solo funciona una vez):\n\n" +
            "$appUrl/reset-password?token=$token\n\nDespués te pediremos activar la verificación en dos pasos.",
    )

    private suspend fun send(to: String, category: String, subject: String, body: String) =
        mail.send(EmailMessage(from = from, to = listOf(to), subject = subject, text = body, category = category))
}
