package org.stuvvion.management.privacy.adapter.input.web.controller

import jakarta.validation.Valid
import java.time.Clock
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.privacy.adapter.input.web.dto.request.NewSubjectRequestRequest
import org.stuvvion.management.privacy.adapter.input.web.dto.request.ProcessingActivityRequest
import org.stuvvion.management.privacy.adapter.input.web.dto.request.RegisterBreachRequest
import org.stuvvion.management.privacy.adapter.input.web.dto.request.SubjectRequestTransitionRequest
import org.stuvvion.management.privacy.adapter.input.web.dto.request.UpdateBreachRequest
import org.stuvvion.management.privacy.adapter.input.web.dto.response.BreachResponse
import org.stuvvion.management.privacy.adapter.input.web.dto.response.ProcessingActivityResponse
import org.stuvvion.management.privacy.adapter.input.web.dto.response.SubjectRequestResponse
import org.stuvvion.management.privacy.adapter.input.web.mapper.PrivacyMapper
import org.stuvvion.management.privacy.application.command.RegisterBreachCommand
import org.stuvvion.management.privacy.application.command.RegisterSubjectRequestCommand
import org.stuvvion.management.privacy.application.command.TransitionSubjectRequestCommand
import org.stuvvion.management.privacy.application.command.UpdateBreachCommand
import org.stuvvion.management.privacy.application.port.input.ManageBreaches
import org.stuvvion.management.privacy.application.port.input.ManageDataSubjectRequests
import org.stuvvion.management.privacy.application.port.input.ManageProcessingActivities
import org.stuvvion.management.privacy.domain.model.RequestStatus

/** Registros de cumplimiento LOPDP (scopes privacy:read / privacy:write). Los registros no se borran: se cierran o desactivan. */
@RestController
@RequestMapping("/api/v1/platform/privacy")
class PrivacyController(
    private val activities: ManageProcessingActivities,
    private val requests: ManageDataSubjectRequests,
    private val breaches: ManageBreaches,
    private val clock: Clock,
) {
    @GetMapping("/processing-activities")
    suspend fun listActivities(@RequestParam(defaultValue = "false") onlyActive: Boolean): List<ProcessingActivityResponse> =
        activities.list(onlyActive).map { PrivacyMapper.toResponse(it) }

    @PostMapping("/processing-activities")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createActivity(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: ProcessingActivityRequest, @RequestHeader("X-Correlation-Id", required = false) c: String?) =
        PrivacyMapper.toResponse(activities.create(RequestContext.actor(jwt), PrivacyMapper.toCommand(b), RequestContext.correlationId(c)))

    @PutMapping("/processing-activities/{id}")
    suspend fun updateActivity(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: ProcessingActivityRequest, @RequestHeader("X-Correlation-Id", required = false) c: String?) =
        PrivacyMapper.toResponse(activities.update(RequestContext.actor(jwt), id, PrivacyMapper.toCommand(b), RequestContext.correlationId(c)))

    @GetMapping("/subject-requests")
    suspend fun listRequests(@RequestParam(required = false) status: RequestStatus?, @RequestParam(defaultValue = "false") overdueOnly: Boolean, @RequestParam(defaultValue = "50") limit: Int): List<SubjectRequestResponse> {
        val now = clock.instant()
        return requests.list(status, overdueOnly, limit).map { PrivacyMapper.toResponse(it, now) }
    }

    @PostMapping("/subject-requests")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun registerRequest(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: NewSubjectRequestRequest, @RequestHeader("X-Correlation-Id", required = false) c: String?) =
        PrivacyMapper.toResponse(requests.register(RequestContext.actor(jwt), RegisterSubjectRequestCommand(b.type, b.subjectContact, b.organizationId, b.description), RequestContext.correlationId(c)), clock.instant())

    @PostMapping("/subject-requests/{id}/transition")
    suspend fun transitionRequest(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: SubjectRequestTransitionRequest, @RequestHeader("X-Correlation-Id", required = false) c: String?) =
        PrivacyMapper.toResponse(requests.transition(RequestContext.actor(jwt), id, TransitionSubjectRequestCommand(b.status, b.resolution), RequestContext.correlationId(c)), clock.instant())

    @GetMapping("/breaches")
    suspend fun listBreaches(@RequestParam(defaultValue = "50") limit: Int): List<BreachResponse> {
        val now = clock.instant()
        return breaches.list(limit).map { PrivacyMapper.toResponse(it, now) }
    }

    @PostMapping("/breaches")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun registerBreach(@AuthenticationPrincipal jwt: Jwt, @Valid @RequestBody b: RegisterBreachRequest, @RequestHeader("X-Correlation-Id", required = false) c: String?) =
        PrivacyMapper.toResponse(breaches.register(RequestContext.actor(jwt), RegisterBreachCommand(b.title, b.description, b.severity, b.detectedAt, b.dataCategories, b.affectedSubjectsEstimate), RequestContext.correlationId(c)), clock.instant())

    @PatchMapping("/breaches/{id}")
    suspend fun updateBreach(@AuthenticationPrincipal jwt: Jwt, @PathVariable id: UUID, @Valid @RequestBody b: UpdateBreachRequest, @RequestHeader("X-Correlation-Id", required = false) c: String?) =
        PrivacyMapper.toResponse(breaches.update(RequestContext.actor(jwt), id, UpdateBreachCommand(b.status, b.containment, b.rootCause, b.authorityNotified, b.subjectsNotified), RequestContext.correlationId(c)), clock.instant())
}
