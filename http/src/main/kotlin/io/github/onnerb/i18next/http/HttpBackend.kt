// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.Backend
import io.github.onnerb.i18next.BackendNotFoundException
import io.github.onnerb.i18next.InvalidBackendKeyException
import io.github.onnerb.i18next.InvalidResourceJsonException
import io.github.onnerb.i18next.ResourceJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val DEFAULT_MAXIMUM_BYTES = 10L * 1024 * 1024
private const val DEFAULT_CACHE_BYTES = 10L * 1024 * 1024

/**
 * Loads bundles over HTTP with OkHttp.
 *
 * ```
 * val backend = HttpBackend("https://cdn.example.com/app", cacheDirectory = File(context.cacheDir, "i18n"))
 * // GET https://cdn.example.com/app/locales/pt/translation.json
 * ```
 *
 * A 2xx response is read as JSON; 404 and 410 are [BackendNotFoundException]; 408, 425, 429, 5xx and network errors are
 * [HttpTransientException], which the instance tries again; anything else is final.
 *
 * With a [cacheDirectory], responses are kept as their `Cache-Control` and `ETag` headers allow. When the server can't
 * be reached, or answers with a transient status, the last copy kept is used instead, however old it is. One backend
 * per directory.
 *
 * With `saveMissing`, keys `t` could not find are posted to [addPath].
 *
 * @param baseUrl an `http` or `https` URL, with an optional path and no query.
 * @param loadPath relative to [baseUrl]; `{{lng}}` and `{{ns}}` are substituted in the path and in query values, and
 * escaped so that they stay where they are put.
 * @param addPath where missing keys are posted, written as [loadPath]. Null turns sending off.
 * @param headers sent with every request. A redirect to another origin (scheme, host or port) doesn't get them, since
 * any of them may hold a credential.
 * @param client the client to build on, with its interceptors and connection pool. Its cache and timeouts are kept
 * unless the parameters here replace them.
 * @param cacheDirectory where responses are kept. Null keeps none, unless [client] has a cache of its own.
 * @param timeoutMillis the longest one request may take from start to end.
 * @param maximumResponseBytes the largest bundle accepted, after decompression.
 */
public class HttpBackend(
    baseUrl: String,
    private val loadPath: String = "locales/{{lng}}/{{ns}}.json",
    private val addPath: String? = "locales/add/{{lng}}/{{ns}}",
    headers: Map<String, String> = emptyMap(),
    client: OkHttpClient = OkHttpClient(),
    cacheDirectory: File? = null,
    timeoutMillis: Long = 30_000,
    private val maximumResponseBytes: Long = DEFAULT_MAXIMUM_BYTES,
) : Backend {
    private val base: HttpUrl =
        requireNotNull(baseUrl.toHttpUrlOrNull()?.takeIf { it.query == null && it.fragment == null }) {
            "Not an http or https URL without a query"
        }

    private val client: OkHttpClient

    init {
        require(timeoutMillis > 0) { "timeoutMillis must be positive" }
        require(maximumResponseBytes > 0) { "maximumResponseBytes must be positive" }

        val builder = client.newBuilder().callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        if (cacheDirectory != null) builder.cache(Cache(cacheDirectory, DEFAULT_CACHE_BYTES))
        // A network interceptor sees every hop of a redirect, and only the requests to the origin get the headers.
        val kept = headers.toMap()
        if (kept.isNotEmpty()) builder.addNetworkInterceptor(headersForOrigin(kept))
        this.client = builder.build()
    }

    /** The bundle of [namespace] in [language], from the server or from the cache. */
    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement {
        val request =
            Request
                .Builder()
                .url(url(loadPath, language, namespace))
                .header("Accept", "application/json")
                .build()
        return try {
            execute(request) { bundle(it, language, namespace) }
        } catch (error: HttpTransientException) {
            cached(request, language, namespace) ?: throw error
        }
    }

    /**
     * Posts a missing key once per language, as `{"<key>": "<fallbackValue>"}` (an empty text without one), like
     * `i18next-http-backend`. Every language is attempted, and the first failure is thrown afterwards. [isUpdate] is
     * not sent.
     */
    override suspend fun create(
        languages: List<String>,
        namespace: String,
        key: String,
        fallbackValue: String?,
        isUpdate: Boolean,
    ) {
        val path = addPath ?: return
        val payload = JsonObject(mapOf(key to JsonPrimitive(fallbackValue.orEmpty()))).toString()
        val requests =
            languages.map {
                val body = payload.toRequestBody("application/json".toMediaType())
                Request
                    .Builder()
                    .url(url(path, it, namespace))
                    .post(body)
                    .build()
            }
        val failures =
            coroutineScope {
                requests
                    .map { request ->
                        async {
                            try {
                                execute(request) { check(it) }
                                null
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (error: IOException) {
                                error
                            }
                        }
                    }.awaitAll()
            }
        failures.firstNotNullOfOrNull { it }?.let { throw it }
    }

    private fun url(
        template: String,
        language: String,
        namespace: String,
    ): HttpUrl {
        for (component in listOf(language, namespace)) {
            val isSafe = component.isNotEmpty() && '/' !in component && '\\' !in component && ".." !in component
            if (!isSafe || component == ".") throw InvalidBackendKeyException(component)
        }

        fun fill(text: String) = text.replace("{{lng}}", language).replace("{{ns}}", namespace)

        val url = base.newBuilder()
        val path = template.substringBefore('?').split('/').filter { it.isNotEmpty() }
        // The base URL may end in a slash, which is an empty last segment.
        if (path.isNotEmpty() && base.pathSegments.last().isEmpty()) url.removePathSegment(base.pathSize - 1)
        path.forEach { url.addPathSegment(fill(it)) }
        for (item in template.substringAfter('?', "").split('&').filter { it.isNotEmpty() }) {
            url.addQueryParameter(item.substringBefore('='), fill(item.substringAfter('=', "")))
        }
        return url.build()
    }

    private fun headersForOrigin(headers: Map<String, String>): Interceptor =
        Interceptor { chain ->
            val request = chain.request()
            val url = request.url
            if (url.scheme != base.scheme || url.host != base.host || url.port != base.port) {
                return@Interceptor chain.proceed(request)
            }
            val builder = request.newBuilder()
            headers.forEach { (name, value) -> builder.header(name, value) }
            chain.proceed(builder.build())
        }

    private fun check(response: Response) {
        val status = response.code
        when {
            response.isSuccessful -> return
            status == 408 || status == 425 || status == 429 || status >= 500 -> throw HttpTransientException(status)
            else -> throw HttpStatusException(status)
        }
    }

    private fun bundle(
        response: Response,
        language: String,
        namespace: String,
    ): JsonElement {
        if (response.code == 404 || response.code == 410) throw BackendNotFoundException(language, namespace)
        check(response)

        val body = response.body
        if (body.contentLength() > maximumResponseBytes) throw HttpResponseTooLargeException(maximumResponseBytes)
        val source = body.source()
        // Asks for one byte more than the limit, so that an answer that never ends is not read whole.
        if (source.request(maximumResponseBytes + 1)) throw HttpResponseTooLargeException(maximumResponseBytes)
        val text = source.readUtf8()
        return try {
            ResourceJson.parse(text)
        } catch (error: InvalidResourceJsonException) {
            throw HttpInvalidResponseException(error)
        }
    }

    // The copy in the cache, however stale, or null when there is none.
    private suspend fun cached(
        request: Request,
        language: String,
        namespace: String,
    ): JsonElement? {
        if (client.cache == null) return null
        val stale =
            CacheControl
                .Builder()
                .onlyIfCached()
                .maxStale(Int.MAX_VALUE, TimeUnit.SECONDS)
                .build()
        return try {
            execute(request.newBuilder().cacheControl(stale).build()) { bundle(it, language, namespace) }
        } catch (_: IOException) {
            null
        }
    }

    /** Runs [request] and hands the response to [read]. Cancelling the coroutine cancels the request. */
    private suspend fun <T> execute(
        request: Request,
        read: (Response) -> T,
    ): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        continuation.resumeWithException(HttpTransientException(null, e))
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        val result = runCatching { response.use(read) }
                        val error = result.exceptionOrNull()
                        when {
                            error == null -> {
                                continuation.resume(result.getOrThrow())
                            }

                            // The connection broke while the body was being read.
                            error.isNetworkError() -> {
                                continuation.resumeWithException(HttpTransientException(null, error))
                            }

                            else -> {
                                continuation.resumeWithException(error)
                            }
                        }
                    }
                },
            )
        }

    private fun Throwable.isNetworkError(): Boolean =
        this is IOException &&
            this !is HttpTransientException &&
            this !is HttpStatusException &&
            this !is HttpResponseTooLargeException &&
            this !is HttpInvalidResponseException &&
            this !is BackendNotFoundException
}
