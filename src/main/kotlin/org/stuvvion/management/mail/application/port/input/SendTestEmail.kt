package org.stuvvion.management.mail.application.port.input

import org.stuvvion.management.shared.domain.model.Actor

interface SendTestEmail {
    /** Sends a test email with the active provider and returns that provider's id. */
    suspend fun sendTest(actor: Actor, to: String): String
}
