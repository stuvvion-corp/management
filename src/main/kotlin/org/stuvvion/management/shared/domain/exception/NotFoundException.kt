package org.stuvvion.management.shared.domain.exception

class NotFoundException(what: String) : DomainException("$what not found")