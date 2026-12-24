package org.stuvvion.management.billing.adapter.output.mail

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.stuvvion.management.billing.application.port.output.RenewalMailer
import org.stuvvion.management.billing.domain.model.AutoRenewal
import org.stuvvion.management.billing.domain.model.AutoRenewalStatus
import org.stuvvion.management.mail.api.BrandedEmail
import org.stuvvion.management.mail.api.MailSender
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.payments.domain.service.MinorUnits

class EmailRenewalMailer(
    private val mail: MailSender, private val from: String, private val portalUrl: String, private val zone: ZoneId = ZoneId.of("America/Guayaquil"),
) : RenewalMailer {
    override suspend fun upcoming(renewal: AutoRenewal) = send(renewal, "Tu suscripción se renueva pronto", BrandedEmail.render(
        "Tu suscripción se renueva pronto",
        listOf("El ${date(renewal.dueAt!!)} cobraremos la renovación de tu suscripción en la tarjeta que registraste. No tienes que hacer nada.",
            "Si no quieres que se cobre, desactiva la renovación automática antes de esa fecha."),
        BrandedEmail.Action("Ver o cancelar la renovación", "$portalUrl/portal/plans?app=${renewal.appKey}"), details(renewal),
    ))

    override suspend fun notCharged(renewal: AutoRenewal) {
        val retry = renewal.nextAttemptAt?.takeIf { renewal.status == AutoRenewalStatus.ACTIVE }
        val paragraphs = when {
            renewal.reason == AutoRenewal.CONSENT_REQUIRED ->
                listOf("El valor o el período de tu plan cambió y no coincide con lo que aceptaste, así que no cobramos nada.", "Paga la factura pendiente y vuelve a aceptar la renovación automática.")
            renewal.reason == AutoRenewal.UNRESOLVED ->
                listOf("El banco no nos confirmó el cobro de tu renovación, y para no cobrarte dos veces no lo repetiremos.", "Revisa el estado de tu factura en el portal o responde a este correo.")
            retry != null -> listOf("Tu banco no aprobó el cobro de la renovación.", "Lo intentaremos de nuevo el ${date(retry)}. También puedes pagar ahora con otra tarjeta.")
            else -> listOf("Tu banco no aprobó el cobro de la renovación y ya no lo volveremos a intentar.", "Paga la factura pendiente para mantener tu suscripción al día.")
        }
        send(renewal, "No pudimos renovar tu suscripción", BrandedEmail.render("No pudimos renovar tu suscripción", paragraphs,
            BrandedEmail.Action("Ver mis facturas", "$portalUrl/portal/billing"), details(renewal)))
    }

    private fun details(r: AutoRenewal) = buildList {
        add("Aplicación" to r.appKey)
        add("Importe" to MinorUnits.toDecimal(r.consent.amountMinor, r.consent.currency) + " " + r.consent.currency)
        r.card.last4?.let { add("Tarjeta" to "•••• $it") }
    }

    private suspend fun send(r: AutoRenewal, subject: String, content: BrandedEmail.Content) {
        mail.send(EmailMessage(from = from, to = listOf(r.payerEmail), subject = subject, text = content.text, html = content.html, category = "billing.renewal"))
    }

    private fun date(at: Instant) = DATE.format(at.atZone(zone))
    private companion object { val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy") }
}
