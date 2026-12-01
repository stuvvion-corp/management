package org.stuvvion.management.catalog.adapter.input.web.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.catalog.adapter.input.web.dto.response.ApplicationResponse
import org.stuvvion.management.catalog.application.port.input.ListApplications

@RestController
@RequestMapping("/api/v1/applications")
class CatalogController(private val listApplications: ListApplications) {
    @GetMapping
    suspend fun list(): List<ApplicationResponse> =
        listApplications.listAll().map { ApplicationResponse(it.id, it.key, it.name, it.kind.name, it.status.name) }
}