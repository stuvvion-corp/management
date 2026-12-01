package org.stuvvion.management.incidents.adapter.input.web.dto.request

data class AlertmanagerAlertRequest(
    val status: String?,
    val labels: Map<String, String>?,
    val annotations: Map<String, String>?,
    val fingerprint: String?,
)
