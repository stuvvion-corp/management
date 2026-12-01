package org.stuvvion.management.tenantauth.adapter.output.mail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.mail.javamail.MimeMessageHelper
import org.stuvvion.management.tenantauth.application.port.output.TenantMailer

/** Correos al cliente por SMTP (bloqueante → hilo elástico). Los enlaces apuntan al panel de clientes (CUSTOMER_PORTAL_URL). */
class SmtpTenantMailer(private val sender: JavaMailSender, private val from: String, private val portalUrl: String) : TenantMailer {

    override suspend fun sendEmailVerification(email: String, name: String, token: String) = send(
        email, "Confirma tu correo en STUVVION",
        "Hola $name,\n\nConfirma tu correo para poder contratar y abrir tus aplicaciones. El enlace vence en 24 horas y solo funciona una vez:\n\n" +
            "$portalUrl/verify-email?token=$token\n\nSi no creaste la cuenta, ignora este correo.",
    )

    override suspend fun sendPasswordReset(email: String, name: String, token: String) = send(
        email, "Restablece tu contraseña de STUVVION",
        "Hola $name,\n\nRecibimos una solicitud para restablecer tu contraseña. El enlace vence en 60 minutos y solo funciona una vez:\n\n" +
            "$portalUrl/reset-password?token=$token\n\nSi no fuiste tú, ignora este correo; tu contraseña no cambia.",
    )

    override suspend fun sendInvitation(email: String, name: String, organizationName: String, inviterName: String, token: String) = send(
        email, "$inviterName te invitó a $organizationName en STUVVION",
        "Hola $name,\n\n$inviterName te invitó a la organización $organizationName. Define tu contraseña (el enlace vence en 72 horas y solo funciona una vez):\n\n" +
            "$portalUrl/reset-password?token=$token",
    )

    private suspend fun send(to: String, subject: String, body: String) = withContext(Dispatchers.IO) {
        val msg = sender.createMimeMessage()
        MimeMessageHelper(msg, false, "UTF-8").apply { setFrom(from); setTo(to); setSubject(subject); setText(body, false) }
        sender.send(msg)
    }
}
