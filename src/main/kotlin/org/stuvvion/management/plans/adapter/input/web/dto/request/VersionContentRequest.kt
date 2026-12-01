package org.stuvvion.management.plans.adapter.input.web.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.stuvvion.management.plans.application.command.GrantInput
import org.stuvvion.management.plans.application.command.PriceInput
import org.stuvvion.management.plans.application.command.VersionContentCommand

data class VersionContentRequest(
    @field:NotNull @field:Valid val price: PriceRequest?,
    @field:Size(max = 100) @field:Valid val grants: List<GrantRequest> = emptyList(),
) {
    fun toCommand() = VersionContentCommand(
        PriceInput(price!!.currency, price.amountMinor!!, price.chargeType, price.period),
        grants.map { GrantInput(it.key, it.intValue, it.boolValue) },
    )
}