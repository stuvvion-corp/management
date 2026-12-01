package org.stuvvion.management.incidents.application.command

data class AlertCommand(
    val firing: Boolean,
    val fingerprint: String,
    val alertName: String,
    val severityLabel: String?,
    val appKey: String?,
    val summary: String?,
    val description: String?,
)
