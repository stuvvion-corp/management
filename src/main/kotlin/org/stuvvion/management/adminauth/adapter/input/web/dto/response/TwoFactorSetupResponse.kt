package org.stuvvion.management.adminauth.adapter.input.web.dto.response

data class TwoFactorSetupResponse(val secret: String, val otpauthUri: String)
