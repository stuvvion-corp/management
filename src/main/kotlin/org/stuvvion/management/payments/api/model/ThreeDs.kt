package org.stuvvion.management.payments.api.model

/** Datos del navegador que exige 3DS 2 para autenticar al titular. [termUrl] es a donde el banco devuelve el resultado del reto. */
data class ThreeDsBrowser(
    val termUrl: String,
    val ip: String?,
    val language: String,
    val javaEnabled: Boolean,
    val colorDepth: Int,
    val screenHeight: Int,
    val screenWidth: Int,
    val timezoneOffset: Int,
    val userAgent: String,
    val acceptHeader: String,
)

/** METHOD: el banco reconoce el navegador en un iframe oculto. CHALLENGE: el titular responde el reto de su banco. */
enum class ThreeDsStep { METHOD, CHALLENGE }

/** Lo que el navegador debe mostrar para seguir con la autenticación ([html] viene de Nuvei). */
data class ThreeDsAction(val step: ThreeDsStep, val html: String)
