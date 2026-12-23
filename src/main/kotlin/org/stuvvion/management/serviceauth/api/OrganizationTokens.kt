package org.stuvvion.management.serviceauth.api

import java.util.UUID

/** Token corto con el que Management, o una app de primera parte, llama a otra app de STUVVION en nombre de una organización. Sin scopes ni rol: solo identifica. */
interface OrganizationTokens {
    val ttlSeconds: Long

    /** [subject]: quién lo usa; aparece en la auditoría de la app que lo recibe. Sin él, el propio de quien emite. */
    fun issueFor(organizationId: UUID, subject: String? = null): String
}
