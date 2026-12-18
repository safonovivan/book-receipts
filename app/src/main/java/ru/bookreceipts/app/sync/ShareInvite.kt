package ru.bookreceipts.app.sync

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

data class ShareInvite(
    val host: String,
    val port: Int,
    val token: String,
    val libraryId: String
) {

    fun toUri(): String {
        val query = buildString {
            append("v=").append(VERSION)
            append("&host=").append(encode(host))
            append("&port=").append(port)
            append("&token=").append(encode(token))
            if (libraryId.isNotBlank()) append("&lib=").append(encode(libraryId))
        }
        return "$SCHEME://$AUTHORITY?$query"
    }

    companion object {
        const val SCHEME = "bookreceipts"
        const val AUTHORITY = "share"
        const val VERSION = 1

        private val TOKEN = Regex("^[0-9a-fA-F]{32}$")

        fun parse(raw: String): ShareInvite? {
            val text = raw.trim()
            if (!text.startsWith("$SCHEME://")) return null
            val uri = runCatching { URI(text) }.getOrNull() ?: return null
            if (!AUTHORITY.equals(uri.host, ignoreCase = true)) return null
            val query = uri.rawQuery ?: return null
            val params = parseQuery(query)

            if (params["v"]?.toIntOrNull() != VERSION) return null

            val host = params["host"].orEmpty().trim()
            val port = params["port"]?.toIntOrNull() ?: return null
            val token = params["token"].orEmpty().trim()

            if (host.isBlank()) return null
            if (port !in 1..65535) return null
            if (!TOKEN.matches(token)) return null

            return ShareInvite(
                host = host,
                port = port,
                token = token,
                libraryId = params["lib"].orEmpty()
            )
        }

        private fun parseQuery(raw: String): Map<String, String> {
            if (raw.isBlank()) return emptyMap()
            val result = mutableMapOf<String, String>()
            raw.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val key = pair.substringBefore('=')
                val value = pair.substringAfter('=', "")
                result[key] = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
            }
            return result
        }

        private fun encode(value: String): String =
            runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)
    }
}
