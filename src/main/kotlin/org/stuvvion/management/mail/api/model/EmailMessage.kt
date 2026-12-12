package org.stuvvion.management.mail.api.model

/**
 * Provider-neutral email. [idempotencyKey] lets providers that support it (Resend) drop accidental duplicates.
 * [category] is a short tag for logs and metrics (e.g. `admin.password-reset`); it never carries personal data.
 */
data class EmailMessage(
    val from: String,
    val to: List<String>,
    val subject: String,
    val text: String,
    val html: String? = null,
    val replyTo: String? = null,
    val category: String = "general",
    val idempotencyKey: String? = null,
) {
    init {
        require(to.isNotEmpty() && to.size <= 50) { "1 to 50 recipients" }
        require(subject.isNotBlank() && subject.length <= 998) { "invalid subject" }
    }
}
