package org.stuvvion.management.incidents.adapter.input.web.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.Size

/** Subconjunto del webhook de Alertmanager (versión 4); el resto de campos se ignora. */
data class AlertmanagerWebhookRequest(@field:Valid @field:Size(max = 100) val alerts: List<AlertmanagerAlertRequest>?)
