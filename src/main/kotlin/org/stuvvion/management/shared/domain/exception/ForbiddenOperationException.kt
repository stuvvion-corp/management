package org.stuvvion.management.shared.domain.exception

/** La operación está prohibida para este actor por regla de negocio (HTTP 403). */
class ForbiddenOperationException(message: String) : DomainException(message)
