package org.stuvvion.management.tenantauth.adapter.input.web.dto.response

data class TenantAppResponse(val appKey: String, val name: String, val kind: String, val subscription: TenantSubscriptionResponse?, val launchable: Boolean)
