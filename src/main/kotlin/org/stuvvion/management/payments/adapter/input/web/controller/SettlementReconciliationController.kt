package org.stuvvion.management.payments.adapter.input.web.controller

import jakarta.validation.Valid
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.payments.adapter.input.web.dto.request.ImportSettlementRequest
import org.stuvvion.management.payments.adapter.input.web.dto.response.SettlementRunResponse
import org.stuvvion.management.payments.adapter.input.web.mapper.SettlementMapper
import org.stuvvion.management.payments.application.port.input.ReconcileSettlements

/** Conciliación con el extracto de liquidación del proveedor. Importar exige scope payments:reconcile; consultar, payments:read. */
@RestController
@RequestMapping("/api/v1/platform/payments/settlement-reconciliations")
class SettlementReconciliationController(private val settlements: ReconcileSettlements) {

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun importExtract(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody body: ImportSettlementRequest, @RequestHeader("X-Correlation-Id", required = false) c: String?): SettlementRunResponse =
        SettlementMapper.toResponse(settlements.importExtract(RequestContext.actor(jwt), SettlementMapper.toCommand(body), RequestContext.correlationId(c)))

    @GetMapping
    suspend fun list(@RequestParam(defaultValue = "20") limit: Int): List<SettlementRunResponse> = settlements.list(limit).map { SettlementMapper.toResponse(it) }

    @GetMapping("/{id}")
    suspend fun get(@PathVariable id: UUID): SettlementRunResponse = SettlementMapper.toResponse(settlements.get(id))
}
