package org.stuvvion.management.tenantauth.domain.model

/** OWNER: quien registró la organización (contrata, paga, invita). MEMBER: colaborador invitado (usa las apps, ve consumo). */
enum class TenantRole { OWNER, MEMBER }
