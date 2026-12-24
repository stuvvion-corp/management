package org.stuvvion.management.payments.adapter.input.web.controller

import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange

/**
 * Páginas del reto 3DS. Son públicas (una la llama el banco) y por eso no leen ni tocan ningún cobro.
 * - `3ds-frame`: marco que muestra lo que envía el banco. Vive en este dominio, no en el portal, para que ese HTML ajeno no alcance la sesión del cliente.
 * - `3ds-return` (`term_url`): el banco deja aquí su respuesta (`cres`) y se entrega a la página del portal, que la envía con la sesión del cliente.
 */
@RestController
class ThreeDsReturnController(@Value("\${management.tenantauth.portal-url:http://localhost:3100}") portalUrl: String) {
    private val portal: String = URI(portalUrl).let { it.scheme + "://" + it.rawAuthority }
    private val random = SecureRandom()

    @GetMapping("/api/v1/payments/nuvei/3ds-frame")
    fun frame(): ResponseEntity<String> = page(
        """<style>html,body,iframe{margin:0;width:100%;height:100%;border:0}</style><script>
addEventListener("message",function(e){
  if(e.origin!=="$portal"||e.source!==parent||!e.data||e.data.type!=="stuvvion-3ds-html")return;
  document.querySelectorAll("iframe").forEach(function(f){f.remove()});
  var f=document.createElement("iframe");f.srcdoc=String(e.data.html);document.body.appendChild(f);
});
parent.postMessage({type:"stuvvion-3ds-ready"},"$portal");</script>""",
        // El HTML del banco trae scripts y formularios hacia su propio dominio, que no se conoce de antemano.
        "default-src https: data:; script-src 'unsafe-inline' https:; style-src 'unsafe-inline' https:; form-action 'self' https:; frame-src 'self' https:; frame-ancestors $portal",
    )

    @PostMapping("/api/v1/payments/nuvei/3ds-return")
    suspend fun returned(exchange: ServerWebExchange): ResponseEntity<String> {
        // El banco puede anidar esta página en marcos de su dominio: se admite cualquiera, porque solo habla con el portal.
        // CRES solo admite base64: no puede cerrar la cadena ni la etiqueta.
        val cres = exchange.formData.awaitSingle().getFirst("cres")?.takeIf { CRES.matches(it) }.orEmpty()
        val nonce = Base64.getEncoder().encodeToString(ByteArray(16).also(random::nextBytes))
        return page("""<script nonce="$nonce">top.postMessage({type:"stuvvion-3ds-cres",cres:"$cres"},"$portal")</script>""",
            "default-src 'none'; script-src 'nonce-$nonce'; frame-ancestors *")
    }

    /** `frame-ancestors` prevalece sobre el X-Frame-Options que añade Spring Security. */
    private fun page(body: String, csp: String): ResponseEntity<String> = ResponseEntity.ok()
        .contentType(MediaType("text", "html", Charsets.UTF_8)).cacheControl(CacheControl.noStore()).header("Content-Security-Policy", csp)
        .body("<!doctype html><meta charset=\"utf-8\"><body>$body</body>")

    private companion object { val CRES = Regex("^[A-Za-z0-9+/_=-]{1,20000}$") }
}
