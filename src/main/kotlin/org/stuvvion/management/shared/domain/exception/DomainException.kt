package org.stuvvion.management.shared.domain.exception

sealed class DomainException(message: String) : RuntimeException(message)