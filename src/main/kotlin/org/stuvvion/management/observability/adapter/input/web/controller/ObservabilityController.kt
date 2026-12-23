package org.stuvvion.management.observability.adapter.input.web.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.observability.adapter.input.web.dto.ObservabilityOverviewResponse
import org.stuvvion.management.observability.adapter.input.web.dto.RequestPageResponse
import org.stuvvion.management.observability.adapter.input.web.dto.toResponse
import org.stuvvion.management.observability.application.port.input.QueryObservability
import org.stuvvion.management.observability.domain.model.Period
import org.stuvvion.management.observability.domain.model.StatusRange

/** `period`: `24h`, `7d` (por defecto) o `30d`. Exige `platform:operate` (SecurityConfig). */
@RestController
@RequestMapping("/api/v1/platform/observability")
class ObservabilityController(private val observability: QueryObservability) {

    @GetMapping("/overview")
    suspend fun overview(@RequestParam(required = false) period: String?): ObservabilityOverviewResponse = observability.overview(Period.of(period)).toResponse()

    @GetMapping("/requests")
    suspend fun requests(
        @RequestParam(required = false) period: String?, @RequestParam(required = false) status: String?,
        @RequestParam(required = false) before: Long?, @RequestParam(defaultValue = "50") limit: Int,
    ): RequestPageResponse = observability.requests(Period.of(period), StatusRange.of(status), before, limit).toResponse()
}
