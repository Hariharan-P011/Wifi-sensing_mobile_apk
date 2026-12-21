package com.example.wifisensemobile

import com.example.wifisensemobile.mode.Glossary
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every term passed to Explain("...") or LabelWithExplain(..., "..."), or term = "..." in the UI has a glossary entry. */
class GlossaryUsageTest {
    @Test fun everyExplainedTermExists() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val uses = Regex("""Explain\(\s*"([^"]+)"|LabelWithExplain\([^\n]*?"[^"]*"\s*,\s*"([^"]+)"|\bterm\s*=\s*"([^"]+)"""")
        val terms = root.walkTopDown().filter { it.extension == "kt" }
            .flatMap { f -> uses.findAll(f.readText()).map { m -> m.groupValues.drop(1).first { it.isNotEmpty() } } }.toSet()
        assertTrue("found no Explain uses: the pattern is stale", terms.size >= 4)
        val missing = terms.filter { Glossary.lookup(it) == null }
        assertTrue("terms without a glossary entry: $missing", missing.isEmpty())
    }
}
