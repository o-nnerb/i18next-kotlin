// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

// Two FNV-1a hashes with different starting points name a file: the URL itself, which may hold a token, isn't written.
private const val FNV_PRIME = 0x100000001b3uL

private fun hash(
    text: String,
    start: ULong,
): String {
    var hash = start
    for (byte in text.encodeToByteArray()) hash = (hash xor byte.toUByte().toULong()) * FNV_PRIME
    return hash.toString(16).padStart(16, '0')
}

/**
 * The last bundle of each URL that could be read, apart from the HTTP cache: that one may not give a response back
 * while the server is down, and takes any 2xx, readable or not.
 */
internal class LastGoodCopies(
    cacheDirectory: String,
) {
    private val directory = "$cacheDirectory/last-good"

    private fun path(url: String): String =
        "$directory/${hash(url, 0xcbf29ce484222325uL)}${hash(url, 0x84222325cbf29ce4uL)}.json"

    fun read(url: String): String? = readCopy(path(url))

    /** A failure to write is not a failure to load. */
    fun keep(
        url: String,
        bundle: String,
    ) {
        val path = path(url)
        if (readCopy(path) != bundle) writeCopy(directory, path, bundle)
    }

    fun drop(url: String) = removeCopy(path(url))
}

internal expect fun readCopy(path: String): String?

internal expect fun writeCopy(
    directory: String,
    path: String,
    text: String,
)

internal expect fun removeCopy(path: String)
