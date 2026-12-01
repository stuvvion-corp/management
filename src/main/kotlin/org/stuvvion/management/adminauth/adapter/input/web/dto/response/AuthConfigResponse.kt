package org.stuvvion.management.adminauth.adapter.input.web.dto.response

data class AuthConfigResponse(val loginUrl: String, val twoFactorChallengeUrl: String, val refreshUrl: String, val logoutUrl: String, val forgotPasswordUrl: String, val resetPasswordUrl: String, val mfaMethods: List<String>)
