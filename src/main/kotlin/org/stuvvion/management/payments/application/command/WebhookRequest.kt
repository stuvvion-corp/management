package org.stuvvion.management.payments.application.command

/** [headers] con nombres en minúscula; [params] = query + formulario; [body] = cuerpo crudo (la firma se calcula sobre él). */
data class WebhookRequest(val headers: Map<String, String>, val params: Map<String, String>, val body: String)
