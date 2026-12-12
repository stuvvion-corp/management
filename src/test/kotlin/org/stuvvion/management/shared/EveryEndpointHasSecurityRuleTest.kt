package org.stuvvion.management.shared

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * SecurityConfig ends with `anyExchange().denyAll()`: an endpoint without its own rule answers 403 to everyone
 * (that is how "Roles y permisos" broke). Every controller route must be covered by at least one pathMatchers pattern.
 */
class EveryEndpointHasSecurityRuleTest {
    private val root = Path.of("src/main/kotlin")
    private val security = root.resolve("org/stuvvion/management/config/SecurityConfig.kt").readText()

    // Only the arguments of pathMatchers(...) calls (not CORS or other path strings in the file).
    private val patterns: List<Regex> = Regex("pathMatchers\\(([^)]*)\\)").findAll(security)
        .flatMap { call -> Regex("\"(/[^\"]*)\"").findAll(call.groupValues[1]).map { it.groupValues[1] } }
        .filter { it.startsWith("/api/") || it.startsWith("/.well-known") }
        .map { p ->
            val sb = StringBuilder("^")
            var i = 0
            while (i < p.length) {
                when {
                    p.startsWith("/**", i) -> { sb.append("(/.*)?"); i += 3 }
                    p[i] == '*' -> { sb.append("[^/]+"); i++ }
                    else -> { sb.append(Regex.escape(p[i].toString())); i++ }
                }
            }
            Regex(sb.append("$").toString())
        }.toList()

    private fun routes(): List<String> = Files.walk(root).use { s -> s.filter { it.extension == "kt" && it.toString().contains("/controller/") }.toList() }
        .flatMap { file ->
            val src = file.readText()
            if (!src.contains("@RestController")) return@flatMap emptyList()
            val base = Regex("@RequestMapping\\(\"([^\"]*)\"\\)").find(src)?.groupValues?.get(1).orEmpty()
            val subs = Regex("@(Get|Post|Put|Patch|Delete)Mapping(\\((?:value = |path = )?\"([^\"]*)\"[^)]*\\))?").findAll(src)
                .map { it.groupValues[3] }.toList()
            subs.map { (base + it).replace(Regex("\\{[^}]+}"), "x").trimEnd('/').ifEmpty { "/" } }
        }.distinct()

    @Test
    fun `finds controllers`() = assertTrue(routes().size > 20)

    @Test
    fun `every controller route has an explicit security rule`() {
        val uncovered = routes().filter { r -> patterns.none { it.matches(r) } }
        assertEquals(emptyList(), uncovered, "routes that fall through to denyAll (HTTP 403 for everyone)")
    }
}
