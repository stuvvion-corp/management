package org.stuvvion.management.serviceauth.api

import java.util.UUID

/** Token corto con el que Management llama a otra app de STUVVION en nombre de una organización. Sin scopes ni rol: solo identifica. */
interface OrganizationTokens {
    fun issueFor(organizationId: UUID): String
}
