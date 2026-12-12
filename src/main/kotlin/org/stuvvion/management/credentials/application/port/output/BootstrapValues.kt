package org.stuvvion.management.credentials.application.port.output

/** Values from the environment (`.env`), used only while nothing was saved from Manager. */
fun interface BootstrapValues {
    fun get(property: String): String?
}
