package com.dynched.winlosedraw

/**
 * The TV shows a QR code with its address in this form:
 *
 *     guesstures://192.168.1.20:45678
 */
object Pairing {

    const val SCHEME = "guesstures://"

    /** Read a scanned QR code. Returns host + port, or null if it is not a TV code. */
    fun parse(text: String): Pair<String, Int>? {
        val trimmed = text.trim()
        if (!trimmed.startsWith(SCHEME, ignoreCase = true)) return null
        val rest = trimmed.substring(SCHEME.length)
        val colon = rest.lastIndexOf(':')
        if (colon <= 0 || colon == rest.length - 1) return null
        val host = rest.substring(0, colon)
        val port = rest.substring(colon + 1).toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        if (!host.matches(Regex("[A-Za-z0-9.\\-]+"))) return null
        return host to port
    }
}
