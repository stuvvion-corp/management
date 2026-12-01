package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.Size

/** `state` opcional: lo genera la app al iniciar el login y vuelve en la URL de acceso (anti login-CSRF). */
data class LaunchRequest(@field:Size(max = 128) val state: String? = null)
