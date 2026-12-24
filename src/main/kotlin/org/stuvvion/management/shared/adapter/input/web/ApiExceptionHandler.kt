package org.stuvvion.management.shared.adapter.input.web

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.bind.support.WebExchangeBindException
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebInputException
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.shared.domain.exception.NotFoundException

@RestControllerAdvice
class ApiExceptionHandler {
    private val log = LoggerFactory.getLogger(ApiExceptionHandler::class.java)

    @ExceptionHandler(NotFoundException::class)
    fun notFound(e: NotFoundException) = problem(HttpStatus.NOT_FOUND, e.message)

    @ExceptionHandler(ConflictException::class)
    fun conflict(e: ConflictException) = problem(HttpStatus.CONFLICT, e.message)

    @ExceptionHandler(ForbiddenOperationException::class)
    fun forbidden(e: ForbiddenOperationException) = problem(HttpStatus.FORBIDDEN, e.message)

    /** 503 = no salió y se puede repetir; el 502 de abajo no dice si se cobró. */
    @ExceptionHandler(PaymentNotSentException::class)
    fun paymentNotSent(e: PaymentNotSentException) = problem(HttpStatus.SERVICE_UNAVAILABLE, "payment not sent; nothing was charged")

    @ExceptionHandler(PaymentProviderException::class)
    fun paymentProvider(e: PaymentProviderException) = problem(HttpStatus.BAD_GATEWAY, "payment provider unavailable")

    @ExceptionHandler(InvalidInputException::class)
    fun invalid(e: InvalidInputException) = problem(HttpStatus.UNPROCESSABLE_ENTITY, e.message)

    @ExceptionHandler(WebExchangeBindException::class)
    fun validation(e: WebExchangeBindException): ProblemDetail {
        val pd = problem(HttpStatus.UNPROCESSABLE_ENTITY, "validation failed")
        pd.setProperty("errors", e.fieldErrors.map { mapOf("field" to it.field, "message" to (it.defaultMessage ?: "invalid")) })
        return pd
    }

    @ExceptionHandler(ServerWebInputException::class)
    fun badInput(e: ServerWebInputException) = problem(HttpStatus.BAD_REQUEST, "malformed request")

    @ExceptionHandler(ResponseStatusException::class)
    fun status(e: ResponseStatusException) = problem(HttpStatus.valueOf(e.statusCode.value()), e.reason)

    @ExceptionHandler(Exception::class)
    fun unexpected(e: Exception): ProblemDetail {
        log.error("Unhandled error", e)
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal error")
    }

    private fun problem(status: HttpStatus, detail: String?) =
        ProblemDetail.forStatusAndDetail(status, detail ?: status.reasonPhrase)
}