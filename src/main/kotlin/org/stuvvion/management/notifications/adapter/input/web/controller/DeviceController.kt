package org.stuvvion.management.notifications.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.notifications.adapter.input.web.dto.request.RegisterDeviceRequest
import org.stuvvion.management.notifications.adapter.input.web.dto.response.DeviceResponse
import org.stuvvion.management.notifications.adapter.input.web.mapper.toResponse
import org.stuvvion.management.notifications.application.command.RegisterDeviceCommand
import org.stuvvion.management.notifications.application.port.input.ListDevices
import org.stuvvion.management.notifications.application.port.input.RegisterDevice
import org.stuvvion.management.notifications.application.port.input.UnregisterDevice
import org.stuvvion.management.shared.adapter.input.web.RequestContext

@RestController
@RequestMapping("/api/v1/me/devices")
class DeviceController(
    private val registerDevice: RegisterDevice,
    private val unregisterDevice: UnregisterDevice,
    private val listDevices: ListDevices,
) {
    @PostMapping
    suspend fun register(
        @Valid @RequestBody body: RegisterDeviceRequest,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<DeviceResponse> {
        val device = registerDevice.register(
            RegisterDeviceCommand(body.platform!!, body.token!!, body.label, body.minSeverity),
            RequestContext.actor(jwt), RequestContext.correlationId(correlationId),
        )
        return ResponseEntity.created(URI.create("/api/v1/me/devices/${device.id}")).body(device.toResponse())
    }

    @GetMapping
    suspend fun list(@AuthenticationPrincipal jwt: Jwt): List<DeviceResponse> =
        listDevices.list(RequestContext.actor(jwt)).map { it.toResponse() }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun unregister(
        @PathVariable id: UUID,
        @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ) = unregisterDevice.unregister(id, RequestContext.actor(jwt), RequestContext.correlationId(correlationId))
}
