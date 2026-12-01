package org.stuvvion.management.tenantauth.application.result

import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView

/** Una aplicación del ecosistema y, si la contrató, su suscripción. `launchable`: hay suscripción en uso y la app tiene URL de acceso configurada. */
data class TenantAppView(
    val appKey: String,
    val name: String,
    val kind: String,
    val subscription: TenantSubscriptionView?,
    val launchable: Boolean,
)
