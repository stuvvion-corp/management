package org.stuvvion.management.payments.adapter.output.mail

import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.stuvvion.management.mail.api.BrandedEmail
import org.stuvvion.management.mail.api.MailSender
import org.stuvvion.management.mail.api.model.EmailMessage
import org.stuvvion.management.payments.application.port.output.PaymentReceiptSender
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.service.MinorUnits

/**
 * Comprobante de pago por correo: detalle de la compra, id de transacción y código de autorización (Nuvei exige ambos).
 * Solo informativo; no sustituye la factura electrónica.
 */
class EmailPaymentReceiptSender(private val mail: MailSender, private val from: String, private val zone: ZoneId = ZoneId.of("America/Guayaquil")) : PaymentReceiptSender {
    override suspend fun send(payment: Payment): Boolean {
        val to = payment.payerEmail ?: return false
        val details = buildList {
            add("Descripción" to payment.description)
            add("Importe" to MinorUnits.toDecimal(payment.amountMinor, payment.currency) + " " + payment.currency)
            payment.settledAt?.let { add("Fecha" to DATE.format(it.atZone(zone))) }
            payment.providerReference?.let { add("ID de transacción" to it) }
            payment.authorizationCode?.let { add("Código de autorización" to it) }
            add("Referencia" to payment.id.toString())
        }
        val content = BrandedEmail.render(
            "Recibimos tu pago", listOf("Gracias. Tu pago fue aprobado; este es el detalle de la transacción."), details = details,
            footerNote = "Guarda este correo como comprobante. Si no reconoces este pago, responde a este mensaje.", preheader = "Pago aprobado",
        )
        mail.send(EmailMessage(from = from, to = listOf(to), subject = "Comprobante de pago STUVVION", text = content.text, html = content.html, category = "payments.receipt"))
        return true
    }

    private companion object { val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm") }
}
