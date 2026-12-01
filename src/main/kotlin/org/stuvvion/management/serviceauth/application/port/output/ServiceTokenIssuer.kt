package org.stuvvion.management.serviceauth.application.port.output

import org.stuvvion.management.serviceauth.domain.model.ServiceAccount

interface ServiceTokenIssuer {
    val ttlSeconds: Long
    fun issue(account: ServiceAccount, scopes: Set<String>): String
}
