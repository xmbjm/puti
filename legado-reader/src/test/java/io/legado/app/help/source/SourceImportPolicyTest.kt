package io.legado.app.help.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceImportPolicyTest {

    private val blockedHosts = SourceImportPolicy.normalizeBlockedHosts(
        listOf("Example.COM", "bücher.example")
    )!!

    @Test
    fun blocksExactDomainsAndAnyDepthOfSubdomain() {
        assertEquals(
            SourceImportPolicy.Decision.BLOCKED,
            SourceImportPolicy.decide("https://example.com/books", blockedHosts)
        )
        assertEquals(
            SourceImportPolicy.Decision.BLOCKED,
            SourceImportPolicy.decide("https://a.b.Example.COM:8443/books", blockedHosts)
        )
    }

    @Test
    fun normalizesCaseAndPortAndIgnoresTrailingDot() {
        assertEquals(
            SourceImportPolicy.Decision.BLOCKED,
            SourceImportPolicy.decide("HTTPS://SUB.EXAMPLE.COM.:443/path", blockedHosts)
        )
    }

    @Test
    fun respectsDomainBoundaries() {
        assertEquals(
            SourceImportPolicy.Decision.ALLOW,
            SourceImportPolicy.decide("https://notexample.com", blockedHosts)
        )
        assertEquals(
            SourceImportPolicy.Decision.ALLOW,
            SourceImportPolicy.decide("https://example.com.evil.net", blockedHosts)
        )
    }

    @Test
    fun matchesUnicodeAndPunycodeIdnForms() {
        assertEquals(
            SourceImportPolicy.Decision.BLOCKED,
            SourceImportPolicy.decide("https://BÜCHER.EXAMPLE:443/search", blockedHosts)
        )
        assertEquals(
            SourceImportPolicy.Decision.BLOCKED,
            SourceImportPolicy.decide("https://xn--bcher-kva.example/search", blockedHosts)
        )
    }

    @Test
    fun rejectsUnavailableOrInvalidBlocklists() {
        assertNull(SourceImportPolicy.normalizeBlockedHosts(emptyList()))
        assertNull(SourceImportPolicy.normalizeBlockedHosts(listOf("adult.example", "bad host")))
        assertEquals(
            SourceImportPolicy.Decision.BLOCKLIST_UNAVAILABLE,
            SourceImportPolicy.decide("https://safe.example", null)
        )
        assertEquals(
            SourceImportPolicy.Decision.BLOCKLIST_UNAVAILABLE,
            SourceImportPolicy.decide("https://safe.example", emptySet())
        )
    }

    @Test
    fun rejectsMissingMalformedAndUnsupportedUrls() {
        val invalidUrls = listOf(
            null,
            "",
            "   ",
            "javascript:alert(1)",
            "file:///tmp/source.json",
            "https://",
            "https://example.com:99999/path",
            "https://example.com:not-a-port/path",
            "https://[::1]/source",
            "/relative/path"
        )
        invalidUrls.forEach { url ->
            assertEquals(
                "URL should be rejected: $url",
                SourceImportPolicy.Decision.INVALID_URL,
                SourceImportPolicy.decide(url, blockedHosts)
            )
        }
    }
}
