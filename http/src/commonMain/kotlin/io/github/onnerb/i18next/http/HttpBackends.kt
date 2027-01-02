// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.Backend
import io.github.onnerb.i18next.BackendNotFoundException
import io.github.onnerb.i18next.InvalidBackendKeyException
import io.github.onnerb.i18next.InvalidResourceJsonException
import io.github.onnerb.i18next.ResourceJson
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The largest bundle accepted unless a backend is told otherwise. */
internal const val DEFAULT_MAXIMUM_BYTES: Long = 10L * 1024 * 1024

/**
 * The HTTP backend of the platform, for common code: OkHttp on the JVM and Android, `URLSession` on Apple platforms.
 * Each platform also has an `HttpBackend` class, which takes what is specific to it.
 *
 * ```
 * val backend = httpBackend("https://cdn.example.com/app", cacheDirectory = cachePath)
 * // GET https://cdn.example.com/app/locales/pt/translation.json
 * ```
 *
 * A 2xx response is read as JSON; 404 and 410 are [io.github.onnerb.i18next.BackendNotFoundException]; 408, 425, 429,
 * 5xx and network errors are [HttpTransientException], which the instance tries again; anything else is final.
 *
 * With a [cacheDirectory], responses are kept as their `Cache-Control` and `ETag` headers allow. The last bundle that
 * could be read is also kept, and is used when the server can't be reached or answers with a transient status, even if
 * `Cache-Control` asks to revalidate it; only `no-store` keeps it from being written. One backend per directory, and
 * one per user when the answers differ between users: a copy is found by its URL alone.
 *
 * @param baseUrl an `http` or `https` URL, with an optional path and no query.
 * @param loadPath relative to [baseUrl]; `{{lng}}` and `{{ns}}` are substituted in the path and in query values.
 * @param addPath where missing keys are posted, written as [loadPath]. Null turns sending off.
 * @param headers sent with every request, but not to another origin a redirect leads to. Values are printable ASCII;
 * anything else, such as a line break, is refused with an [IllegalArgumentException].
 * @param cacheDirectory where responses are kept. Null keeps none.
 * @param timeoutMillis the longest one request may take from start to end.
 * @param maximumResponseBytes the largest bundle accepted, after decompression.
 */
public expect fun httpBackend(
    baseUrl: String,
    loadPath: String = "locales/{{lng}}/{{ns}}.json",
    addPath: String? = "locales/add/{{lng}}/{{ns}}",
    headers: Map<String, String> = emptyMap(),
    cacheDirectory: String? = null,
    timeoutMillis: Long = 30_000,
    maximumResponseBytes: Long = 10L * 1024 * 1024,
): Backend

// What RFC 9110 allows in the name of a header.
private const val NAME_SYMBOLS = "!#$%&'*+-.^_`|~"

/**
 * Refuses a header that couldn't be sent as it is, before any request is made. The message never quotes a value, which
 * may be a credential.
 */
internal fun requireValidHeaders(headers: Map<String, String>) {
    for ((name, value) in headers) {
        val isName =
            name.isNotEmpty() && name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in NAME_SYMBOLS }
        require(isName) { "A header name has characters HTTP doesn't allow" }
        require(value.all { it == '\t' || it in ' '..'~' }) {
            "The value of the header $name has a line break or another character HTTP doesn't allow"
        }
    }
}

/** Whether `Cache-Control` forbids writing the response down. */
internal fun forbidsStoring(cacheControl: String?): Boolean =
    cacheControl?.split(',')?.any { it.trim().equals("no-store", ignoreCase = true) } == true

/** Languages and namespaces come from callers: they must not move to another path. */
internal fun requireSafeComponents(vararg components: String) {
    for (component in components) {
        val isSafe = component.isNotEmpty() && '/' !in component && '\\' !in component && ".." !in component
        if (!isSafe || component == ".") throw InvalidBackendKeyException(component)
    }
}

/** Throws for a status that isn't a success. */
internal fun checkStatus(status: Int) {
    when {
        status in 200..299 -> return
        status == 408 || status == 425 || status == 429 || status >= 500 -> throw HttpTransientException(status)
        else -> throw HttpStatusException(status)
    }
}

/** Throws for a status under which there is no bundle to read. */
internal fun checkBundleStatus(
    status: Int,
    language: String,
    namespace: String,
) {
    if (status == 404 || status == 410) throw BackendNotFoundException(language, namespace)
    checkStatus(status)
}

internal fun parseBundle(text: String): JsonElement =
    try {
        ResourceJson.parse(text.removePrefix("\uFEFF"))
    } catch (error: InvalidResourceJsonException) {
        throw HttpInvalidResponseException(error)
    }

/** The body that sends a missing key, as `i18next-http-backend` writes it. */
internal fun missingKeyPayload(
    key: String,
    fallbackValue: String?,
): String = JsonObject(mapOf(key to JsonPrimitive(fallbackValue.orEmpty()))).toString()
