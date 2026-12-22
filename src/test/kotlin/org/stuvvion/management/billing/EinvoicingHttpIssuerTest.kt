package org.stuvvion.management.billing

import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jwt.SignedJWT
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.math.BigDecimal
import java.net.InetSocketAddress
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.billing.adapter.output.einvoicing.EinvoicingHttpIssuer
import org.stuvvion.management.billing.application.result.EmissionRefused
import org.stuvvion.management.billing.application.result.EmissionRequest
import org.stuvvion.management.billing.application.result.EmissionUnavailable
import org.stuvvion.management.billing.application.result.IssuedInvoice
import org.stuvvion.management.billing.domain.model.TaxBreakdown
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxIdType
import org.stuvvion.management.serviceauth.adapter.output.security.NimbusOrganizationTokens

/** Contrato con `einvoicing`: POST/GET /api/v1/invoices, organización en el token y clave de idempotencia. */
class EinvoicingHttpIssuerTest {
    private val keys = JwtKeys.ephemeral()
    private val org = UUID.randomUUID()
    private val point = UUID.randomUUID()
    private var status = 202
    private var reply = ""
    private var pdf = ByteArray(0)
    private var auth: String? = null
    private var key: String? = null
    private var sent: String? = null

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x: HttpExchange ->
            auth = x.requestHeaders.getFirst("Authorization"); key = x.requestHeaders.getFirst("Idempotency-Key"); sent = x.requestBody.readBytes().decodeToString()
            val isPdf = x.requestURI.path.endsWith(".pdf")
            val body = if (isPdf) pdf else reply.toByteArray()
            x.responseHeaders.add("Content-Type", if (isPdf) "application/pdf" else "application/json")
            x.sendResponseHeaders(status, body.size.toLong().let { if (it == 0L) -1 else it }); x.responseBody.use { if (body.isNotEmpty()) it.write(body) }
        }
        start()
    }
    private val issuer = EinvoicingHttpIssuer(
        WebClient.builder().baseUrl("http://127.0.0.1:${server.address.port}").codecs { it.defaultCodecs().maxInMemorySize(EinvoicingHttpIssuer.MAX_BODY_BYTES) }.build(),
        NimbusOrganizationTokens(keys, "stuvvion-management-service", "stuvvion-management", "management-billing", Clock.systemUTC()), org, point, BigDecimal("15.00"),
    )

    @AfterEach fun stop() = server.stop(0)

    private val request = EmissionRequest("inv-1", LocalDate.parse("2026-12-05"),
        TaxBuyer.of(TaxIdType.RUC, "1790016919001", "Empresa S.A.", "Quito", "pagos@empresa.ec"), "cms", "Suscripción", TaxBreakdown(10000, 1500), "19", emptyMap())

    @Test
    fun `the request carries the fiscal data, the key and a token of the issuing organization without permissions`() = runBlocking<Unit> {
        val id = UUID.randomUUID()
        reply = """{"id":"$id","accessKey":"K","state":"SIGNED","taxStatus":"NONE","total":115.00}"""
        val r = issuer.emit(request)
        assertEquals(IssuedInvoice(id, "K", IssuedInvoice.Outcome.IN_PROGRESS, null, null, null), r)
        assertEquals("inv-1", key)
        val body = Json.parseToJsonElement(sent!!).jsonObject
        assertEquals(point.toString(), body["emissionPointId"]!!.jsonPrimitive.content)
        assertEquals("04", body["buyer"]!!.jsonObject["idType"]!!.jsonPrimitive.content)
        val line = body["lines"]!!.jsonArray.single().jsonObject
        assertEquals("100.00", line["unitPrice"]!!.jsonPrimitive.content); assertEquals("FIFTEEN", line["vat"]!!.jsonPrimitive.content)
        assertEquals("115.00", body["payments"]!!.jsonArray.single().jsonObject["total"]!!.jsonPrimitive.content)
        val jwt = SignedJWT.parse(auth!!.removePrefix("Bearer "))
        assertTrue(jwt.verify(RSASSAVerifier(keys.publicKey)))
        assertEquals(org.toString(), jwt.jwtClaimsSet.getStringClaim("org_id"))
        assertEquals("stuvvion-management-service", jwt.jwtClaimsSet.issuer)
        assertNull(jwt.jwtClaimsSet.getClaim("scope")); assertNull(jwt.jwtClaimsSet.getClaim("role"))
    }

    @Test
    fun `states and errors are told apart`() = runBlocking<Unit> {
        val id = UUID.randomUUID()
        status = 200
        for ((state, outcome) in mapOf("AUTHORIZED" to IssuedInvoice.Outcome.AUTHORIZED, "RETURNED" to IssuedInvoice.Outcome.REJECTED, "SUBMISSION_UNCERTAIN" to IssuedInvoice.Outcome.IN_PROGRESS)) {
            reply = """{"id":"$id","state":"$state"}"""; assertEquals(outcome, issuer.status(id).outcome)
        }
        status = 422; reply = """{"detail":"buyer.id vacío"}"""
        val invalid = assertFailsWith<EmissionRefused> { issuer.emit(request) }
        assertTrue(invalid.invalidData); assertEquals("einvoicing_http_422: buyer.id vacío", invalid.code)
        status = 409; reply = "{}"
        assertFalse(assertFailsWith<EmissionRefused> { issuer.emit(request) }.invalidData)
        status = 503; assertFailsWith<EmissionUnavailable> { issuer.emit(request) }
        status = 200; reply = "<html>"; assertFailsWith<EmissionUnavailable> { issuer.emit(request) }
    }

    @Test
    fun `a PDF larger than the default limit is downloaded`() = runBlocking<Unit> {
        status = 200; pdf = ByteArray(600_000) { 7 }
        assertArrayEquals(pdf, issuer.pdf(UUID.randomUUID()))
    }
}
