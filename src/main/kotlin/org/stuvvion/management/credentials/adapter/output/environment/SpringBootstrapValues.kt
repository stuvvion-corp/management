package org.stuvvion.management.credentials.adapter.output.environment

import org.springframework.core.env.Environment
import org.stuvvion.management.credentials.application.port.output.BootstrapValues

/** Reads the bootstrap value of a credential from the Spring environment (application.properties bound to `.env`). */
class SpringBootstrapValues(private val env: Environment) : BootstrapValues {
    override fun get(property: String): String? = env.getProperty(property)?.takeIf { it.isNotBlank() }
}
