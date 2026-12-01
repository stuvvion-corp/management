package org.stuvvion.management.tenantauth.application.result

/** Enlace de un solo uso (60 s) para abrir una app ya autenticado. El código viaja en la URL, nunca el token de sesión. */
data class LaunchGrant(val launchUrl: String, val expiresInSeconds: Long)
