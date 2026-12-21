package com.vegavpn.core.diagnostics

import java.net.URI

/**
 * Mandatory secret redaction filter applied to EVERY log line, crash note,
 * and diagnostic export bundle before persistence or display.
 */
object SecretRedactor {
    private val pemPrivateKeyRegex = Regex(
        """-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----""",
        RegexOption.IGNORE_CASE,
    )
    private val pemGenericKeyBlockRegex = Regex(
        """<(?:key|tls-auth|tls-crypt|tls-crypt-v2|pkcs12)>[\s\S]*?</(?:key|tls-auth|tls-crypt|tls-crypt-v2|pkcs12)>""",
        RegexOption.IGNORE_CASE,
    )
    private val kvSecretRegex = Regex(
        """(?i)\b(password|passwd|passphrase|pass|secret|token|oauth[_-]?token|access[_-]?token|refresh[_-]?token|api[_-]?key|private[_-]?key|PrivateKey|PresharedKey|HeaderProtectionKey|auth|pbk|sid|id_token|sessionToken|fxa[_-]?token)\s*([=:])\s*("?)[^\s&,"';\r\n]+("?)""",
    )
    private val bearerRegex = Regex(
        """(?i)(Authorization\s*:\s*(?:Bearer|Basic|Digest)\s+)[^\s\r\n]+""",
    )
    private val uuidRegex = Regex(
        """\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b""",
    )
    private val proxyUriRegex = Regex(
        """(?i)\b(vless|vmess|trojan|ss|ssr|hy2|hysteria2|tuic|anytls|socks5?|http|https)://[^\s'"<>]+""",
    )
    private val tgProxyRegex = Regex(
        """(?i)(?:tg://proxy\?|https?://t\.me/proxy\?)[^\s'"<>]+""",
    )
    private val base64KeyRegex = Regex(
        """(?i)(PrivateKey|PresharedKey|HeaderProtectionKey)\s*=\s*[A-Za-z0-9+/=]{20,}""",
    )

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var out = input
        out = pemPrivateKeyRegex.replace(out, "[REDACTED_PRIVATE_KEY]")
        out = pemGenericKeyBlockRegex.replace(out, "[REDACTED_KEY_BLOCK]")
        out = base64KeyRegex.replace(out) { "${it.groupValues[1]}=[REDACTED]" }
        out = bearerRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
        out = tgProxyRegex.replace(out) { match ->
            val v = match.value
            val secretIdx = v.indexOf("secret=", ignoreCase = true)
            if (secretIdx >= 0) {
                v.substring(0, secretIdx) + "secret=[REDACTED]"
            } else {
                v
            }
        }
        out = proxyUriRegex.replace(out) { match ->
            redactUri(match.value)
        }
        out = kvSecretRegex.replace(out) { match ->
            val key = match.groupValues[1]
            val sep = match.groupValues[2]
            val q1 = match.groupValues[3]
            val q2 = match.groupValues[4]
            "$key$sep$q1[REDACTED]$q2"
        }
        out = uuidRegex.replace(out, "[REDACTED_UUID]")
        return out
    }

    fun maskSubscriptionUrl(rawUrl: String): String {
        return runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme ?: "https"
            val host = uri.host ?: "unknown"
            val portPart = if (uri.port in 1..65535 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
            val segments = (uri.path ?: "").split('/').filter { it.isNotEmpty() }
            val maskedPath = when {
                segments.isEmpty() -> ""
                segments.size == 1 -> "/[REDACTED]"
                else -> "/${segments.first()}/[REDACTED]"
            }
            val queryPart = if (!uri.rawQuery.isNullOrEmpty()) "?[REDACTED]" else ""
            "$scheme://$host$portPart$maskedPath$queryPart"
        }.getOrElse { "[REDACTED_URL]" }
    }

    private fun redactUri(uriText: String): String {
        val scheme = uriText.substringBefore("://", "").lowercase()
        if (scheme == "http" || scheme == "https") {
            return if (
                uriText.contains("@") ||
                uriText.contains("token=", ignoreCase = true) ||
                uriText.contains("sub", ignoreCase = true) ||
                uriText.contains("uuid=", ignoreCase = true) ||
                uriText.contains("secret=", ignoreCase = true) ||
                uriText.contains("key=", ignoreCase = true) ||
                uriText.contains("auth=", ignoreCase = true) ||
                uriText.contains("pass", ignoreCase = true) ||
                uriText.length > 64
            ) {
                maskSubscriptionUrl(uriText)
            } else {
                uriText
            }
        }
        if (scheme == "vmess") {
            return "vmess://[REDACTED_BASE64_PAYLOAD]"
        }
        val afterScheme = uriText.substringAfter("://")
        val atIdx = afterScheme.indexOf('@')
        if (atIdx >= 0) {
            val hostAndRest = afterScheme.substring(atIdx + 1)
            val hostOnly = hostAndRest.substringBefore('?').substringBefore('#')
            val hasQuery = hostAndRest.contains('?')
            return "$scheme://[REDACTED]@$hostOnly${if (hasQuery) "?[REDACTED]" else ""}"
        }
        return "$scheme://[REDACTED]"
    }
}
