package org.stuvvion.management.tenantauth.application.command

data class TenantClientInfo(val ip: String?, val userAgent: String?, val correlationId: String?)
