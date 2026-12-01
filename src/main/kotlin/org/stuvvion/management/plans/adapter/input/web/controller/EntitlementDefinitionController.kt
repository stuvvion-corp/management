package org.stuvvion.management.plans.adapter.input.web.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.plans.adapter.input.web.dto.response.EntitlementDefinitionResponse
import org.stuvvion.management.plans.adapter.input.web.mapper.toResponse
import org.stuvvion.management.plans.application.port.input.ListEntitlementDefinitions

@RestController
@RequestMapping("/api/v1/entitlement-definitions")
class EntitlementDefinitionController(private val definitions: ListEntitlementDefinitions) {
    @GetMapping
    suspend fun list(): List<EntitlementDefinitionResponse> = definitions.list().map { it.toResponse() }
}