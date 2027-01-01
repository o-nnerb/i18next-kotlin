// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

private const val PATH_CHARACTERS = "-._~!$&'()*+,;=:@"
private const val QUERY_CHARACTERS = "-._~"
private const val HEX = "0123456789ABCDEF"

/**
 * [template] over [baseUrl], with the language and namespace substituted and escaped so that each stays in the segment
 * or the query value it is put in. OkHttp does this on the JVM.
 */
internal fun expandUrl(
    baseUrl: String,
    template: String,
    language: String,
    namespace: String,
): String {
    fun fill(
        text: String,
        value: (String) -> String,
    ): String = text.replace("{{lng}}", value(language)).replace("{{ns}}", value(namespace))

    val path =
        template
            .substringBefore('?')
            .split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { segment -> fill(segment) { it.escaped(PATH_CHARACTERS) } }
    val query =
        template
            .substringAfter('?', "")
            .split('&')
            .filter { it.isNotEmpty() }
            .joinToString("&") { item ->
                val value = fill(item.substringAfter('=', "")) { it }
                item.substringBefore('=') + "=" + value.escaped(QUERY_CHARACTERS)
            }
    val base = if (path.isEmpty()) baseUrl else baseUrl.trimEnd('/') + "/" + path
    return if (query.isEmpty()) base else "$base?$query"
}

private fun String.escaped(allowed: String): String =
    buildString {
        for (byte in this@escaped.encodeToByteArray()) {
            val code = byte.toInt() and 0xFF
            val character = code.toChar()
            if (character in 'a'..'z' || character in 'A'..'Z' || character in '0'..'9' || character in allowed) {
                append(character)
            } else {
                append('%').append(HEX[code shr 4]).append(HEX[code and 0xF])
            }
        }
    }
