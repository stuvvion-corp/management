package org.stuvvion.management.adminauth.application.result

data class TwoFactorSetup(val secret: String, val otpauthUri: String)
