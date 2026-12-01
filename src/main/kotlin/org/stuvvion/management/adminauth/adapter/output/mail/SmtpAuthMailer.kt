package org.stuvvion.management.adminauth.adapter.output.mail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.mail.javamail.MimeMessageHelper
import org.stuvvion.management.adminauth.application.port.output.AuthMailer

/** Correos de seguridad por SMTP (bloqueante → hilo elástico). El enlace apunta al frontend/app de administración (ADMIN_APP_URL). */
class SmtpAuthMailer(private val sender: JavaMailSender, private val from: String, private val appUrl: String) : AuthMailer {

    override suspend fun sendPasswordReset(email: String, name: String, token: String) = send(
        email, "Restablece tu contraseña de STUVVION Management",
        "Hola $name,\n\nRecibimos una solicitud para restablecer tu contraseña. El enlace vence en 60 minutos y solo funciona una vez:\n\n" +
            "$appUrl/reset-password?token=$token\n\nSi no fuiste tú, ignora este correo; tu contraseña no cambia.",
    )

    override suspend fun sendInvitation(email: String, name: String, token: String) = send(
        email, "Invitación a STUVVION Management",
        "Hola $name,\n\nFuiste invitado como administrador. Define tu contraseña (el enlace vence en 72 horas y solo funciona una vez):\n\n" +
            "$appUrl/reset-password?token=$token\n\nDespués te pediremos activar la verificación en dos pasos.",
    )

    private suspend fun send(to: String, subject: String, body: String) = withContext(Dispatchers.IO) {
        val msg = sender.createMimeMessage()
        MimeMessageHelper(msg, false, "UTF-8").apply { setFrom(from); setTo(to); setSubject(subject); setText(body, false) }
        sender.send(msg)
    }
}
