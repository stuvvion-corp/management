package org.stuvvion.management

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NoSqlInjectionRiskTest {
    private val root = Path.of("src/main/kotlin")
    private val constant = Regex("[A-Z][A-Z0-9_]*")
    private val interpolation = Regex("""\$(\{[^}]*\}|[A-Za-z_]\w*)""")
    private val stringLiteral = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"")
    private val constantChoice = Regex("""if \([^()]*\) [A-Z][A-Z0-9_]* else [A-Z][A-Z0-9_]*""")
    private val reviewedCalls = setOf(
        "R2dbcPaymentRepository.kt: \"\" + where.joinToString(\"\") + \"\"",
        "R2dbcInstallRepository.kt: sql",
        "R2dbcInstallEventStore.kt: sql",
        "R2dbcIncidentRepository.kt: sql",
        "R2dbcMetricsReader.kt: sql",
    )
    private val reviewedDefinitions = setOf(
        "SELECT + (if (where.isEmpty()) \"\" else \"\" + where.joinToString(\"\")) + \"\"",
        "SELECT + (if (after != null && afterId != null) \"\" else \"\") + \"\"",
    )

    private fun persistenceFiles(): List<Path> =
        Files.walk(root).use { paths ->
            paths.filter { it.extension == "kt" && it.invariantSeparatorsPathString.contains("/adapter/output/persistence/") }
                .toList()
        }

    /** Returns the argument of every sql(...) call, with string literals replaced by "". */
    private fun sqlArguments(source: String): List<String> {
        val code = source.replace(stringLiteral, "\"\"")
        return Regex("""\.sql\(""").findAll(code).map { match ->
            val start = match.range.last + 1
            var depth = 1
            var end = start
            while (end < code.length) {
                if (code[end] == '(') depth++
                if (code[end] == ')') depth--
                if (depth == 0) break
                end++
            }
            code.substring(start, end).trim().removeSuffix(",")
        }.toList()
    }

    private fun isSafePart(part: String): Boolean {
        val value = part.trim().removeSuffix(".trimIndent()").removeSuffix(".trimMargin()")
        return value == "\"\"" || constant.matches(value) || constantChoice.matches(value)
    }

    @Test
    fun `finds persistence adapters to inspect`() =
        assertTrue(persistenceFiles().isNotEmpty())

    @Test
    fun `persistence code interpolates only constants`() {
        val offenders = persistenceFiles().flatMap { file ->
            interpolation.findAll(file.readText())
                .filterNot { constant.matches(it.groupValues[1].removeSurrounding("{", "}")) }
                .map { "${file.fileName}: ${it.value}" }
                .toList()
        }
        assertEquals(emptyList<String>(), offenders)
    }

    @Test
    fun `sql receives only literals, constants or reviewed expressions`() {
        val offenders = persistenceFiles().flatMap { file ->
            sqlArguments(file.readText())
                .filterNot { argument -> argument.split("+").all(::isSafePart) }
                .map { "${file.fileName}: $it" }
                .filterNot { it in reviewedCalls }
        }
        assertEquals(emptyList<String>(), offenders)
    }

    @Test
    fun `dynamic sql is built only from reviewed fragments`() {
        val definition = Regex("""(?:val|var) sql\s*=\s*(.+)""")
        val unsafeAppend = Regex("""where\s*\+=(?!\s*"")|where\.add""")
        val offenders = persistenceFiles().flatMap { file ->
            val code = file.readText().replace(stringLiteral, "\"\"")
            val definitions = definition.findAll(code)
                .map { it.groupValues[1].trim() }
                .filterNot { it in reviewedDefinitions }
            val appends = unsafeAppend.findAll(code).map { it.value }
            (definitions + appends).map { "${file.fileName}: $it" }.toList()
        }
        assertEquals(emptyList<String>(), offenders)
    }
}