package com.johancarrion.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.IDN
import java.util.Locale

/** Filtra dominios y subdominios. Las reglas de excepción tienen prioridad. */
class ContentBlocker(rules: Collection<String>) {
    private val blocked = defaults + rules.filterNot { it.startsWith("@") }
    private val allowed = rules.filter { it.startsWith("@") }.map { it.drop(1) }.toSet()

    fun blocks(host: String): Boolean {
        val domain = normalize(host) ?: return false
        val suffixes = generateSequence(domain) { value ->
            value.substringAfter('.', "").takeIf { it.contains('.') }
        }
        return suffixes.none { it in allowed } && suffixes.any { it in blocked }
    }

    companion object {
        private val defaults = setOf(
            "adnxs.com", "adsrvr.org", "amazon-adsystem.com", "casalemedia.com",
            "criteo.com", "criteo.net", "doubleclick.net", "googlesyndication.com",
            "googleadservices.com", "google-analytics.com", "adsafeprotected.com",
            "outbrain.com", "pubmatic.com", "rubiconproject.com", "scorecardresearch.com",
            "taboola.com"
        )
        private val domainRule = Regex("""^(@@)?\|\|([^\s^]+)\^$""")
        private val domainName = Regex("""(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z][a-z0-9-]{1,62}""")

        fun readRules(input: InputStream): Set<String> {
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                require(bytes.size() + count <= 2_000_000) { "El límite por archivo es 2 MB." }
                bytes.write(buffer, 0, count)
            }
            val rules = linkedSetOf<String>()
            val hostsAddresses = setOf("0.0.0.0", "127.0.0.1", "::", "::1")
            val whitespace = Regex("\\s+")
            for (line in bytes.toByteArray().toString(Charsets.UTF_8).trimStart('\uFEFF').lineSequence()) {
                val rule = line.substringBefore('#').trim()
                if (rule.isEmpty() || rule.startsWith("!")) continue
                val match = domainRule.matchEntire(rule)
                if (match != null) {
                    normalize(match.groupValues[2])?.let {
                        rules += if (match.groupValues[1].isEmpty()) it else "@$it"
                    }
                } else {
                    val fields = rule.split(whitespace)
                    val domains = when {
                        fields.size == 1 -> fields
                        fields[0] in hostsAddresses -> fields.drop(1)
                        else -> emptyList()
                    }
                    domains.mapNotNullTo(rules, ::normalize)
                }
            }
            return rules
        }

        private fun normalize(domain: String): String? =
            runCatching { IDN.toASCII(domain.trimEnd('.')).lowercase(Locale.ROOT) }
                .getOrNull()?.takeIf { it.length <= 253 && domainName.matches(it) }
    }
}
