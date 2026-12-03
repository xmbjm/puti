package io.legado.app.help.source

import java.net.IDN
import java.net.URI
import java.util.Locale

/**
 * Pure URL/domain policy for importing book and RSS sources.
 * A missing or invalid blocklist and an invalid URL are always rejected.
 */
internal object SourceImportPolicy {

    enum class Decision {
        ALLOW,
        BLOCKED,
        INVALID_URL,
        BLOCKLIST_UNAVAILABLE
    }

    fun normalizeBlockedHosts(hosts: Iterable<String>): Set<String>? {
        val normalized = mutableSetOf<String>()
        for (host in hosts) {
            normalized += normalizeHost(host) ?: return null
        }
        return normalized.takeIf { it.isNotEmpty() }
    }

    fun decide(url: String?, blockedHosts: Set<String>?): Decision {
        if (blockedHosts.isNullOrEmpty()) return Decision.BLOCKLIST_UNAVAILABLE
        val host = parseHttpHost(url) ?: return Decision.INVALID_URL
        return if (blockedHosts.any { host == it || host.endsWith(".$it") }) {
            Decision.BLOCKED
        } else {
            Decision.ALLOW
        }
    }

    private fun parseHttpHost(rawUrl: String?): String? {
        val value = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.scheme.equals("http", ignoreCase = true) &&
            !uri.scheme.equals("https", ignoreCase = true)
        ) {
            return null
        }

        val authority = uri.rawAuthority?.takeIf { it.isNotEmpty() } ?: return null
        val hostAndPort = authority.substringAfterLast('@').takeIf { it.isNotEmpty() } ?: return null
        // IPv6 literals are deliberately rejected: the domain denylist cannot safely
        // establish whether an address literal aliases a blocked hostname.
        if (hostAndPort.startsWith('[') || hostAndPort.contains(']')) return null

        val colon = hostAndPort.lastIndexOf(':')
        val rawHost = if (colon >= 0) {
            if (colon != hostAndPort.indexOf(':')) return null
            val port = hostAndPort.substring(colon + 1)
            val portNumber = port.toIntOrNull() ?: return null
            if (port.isEmpty() || port.any { !it.isDigit() } || portNumber !in 1..65535) return null
            hostAndPort.substring(0, colon)
        } else {
            hostAndPort
        }
        return normalizeHost(rawHost)
    }

    private fun normalizeHost(rawHost: String): String? {
        val host = rawHost.trim().removeSuffix(".")
        if (host.isEmpty() || host.any { it.isWhitespace() || it in "/\\:@[]" }) return null
        val ascii = runCatching {
            IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
        }.getOrNull() ?: return null
        if (ascii.length > 253) return null
        val labels = ascii.split('.')
        if (labels.any { label ->
                label.isEmpty() || label.length > 63 ||
                    label.startsWith('-') || label.endsWith('-')
            }
        ) {
            return null
        }
        return ascii
    }
}
