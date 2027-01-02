// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.Backend
import io.github.onnerb.i18next.BackendException
import io.github.onnerb.i18next.BackendNotFoundException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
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

private const val DEFAULT_CACHE_BYTES = 10L * 1024 * 1024

// Told apart from a client of the caller's, whose own timeouts are kept.
private val DEFAULT_CLIENT = OkHttpClient()

/**
 * Loads bundles over HTTP with OkHttp.
 *
 * ```
 * val backend = HttpBackend("https://cdn.example.com/app", cacheDirectory = File(context.cacheDir, "i18n"))
 * // GET https://cdn.example.com/app/locales/pt/translation.json
 * ```
 *
 * A 2xx response is read as JSON; 404 and 410 are [io.github.onnerb.i18next.BackendNotFoundException]; 408, 425, 429, 5xx and network errors are
 * [HttpTransientException], which the instance tries again; anything else is final.
 *
 * With a [cacheDirectory], responses are kept as their `Cache-Control` and `ETag` headers allow. The last bundle that
 * could be read is also kept, and is used when the server can't be reached or answers with a transient status, however
 * old it is and even if `Cache-Control` asks to revalidate it; only `no-store` keeps it from being written. One backend
 * per directory, and one per user when the answers differ between users: a copy is found by its URL alone.
 *
 * With `saveMissing`, keys `t` could not find are posted to [addPath].
 *
 * @param baseUrl an `http` or `https` URL, with an optional path and no query.
 * @param loadPath relative to [baseUrl]; `{{lng}}` and `{{ns}}` are substituted in the path and in query values, and
 * escaped so that they stay where they are put.
 * @param addPath where missing keys are posted, written as [loadPath]. Null turns sending off.
 * @param headers sent with every request. A redirect to another origin (scheme, host or port) doesn't get them, since
 * any of them may hold a credential. Values are printable ASCII; anything else, such as a line break, is refused with
 * an [IllegalArgumentException].
 * @param client the client to build on, with its interceptors and connection pool. Its cache and timeouts are kept
 * unless the parameters here replace them.
 * @param cacheDirectory where responses are kept. Null keeps none, unless [client] has a cache of its own.
 * @param timeoutMillis the longest one request may take from start to end. Without a [client], it is also the limit
 * to connect and for each read and write.
 * @param maximumResponseBytes the largest bundle accepted, after decompression.
 */
public class HttpBackend(
    baseUrl: String,
    private val loadPath: String = "locales/{{lng}}/{{ns}}.json",
    private val addPath: String? = "locales/add/{{lng}}/{{ns}}",
    headers: Map<String, String> = emptyMap(),
    client: OkHttpClient = DEFAULT_CLIENT,
    cacheDirectory: File? = null,
    timeoutMillis: Long = 30_000,
    private val maximumResponseBytes: Long = DEFAULT_MAXIMUM_BYTES,
) : Backend {
    private val base: HttpUrl =
        requireNotNull(baseUrl.toHttpUrlOrNull()?.takeIf { it.query == null && it.fragment == null }) {
            "Not an http or https URL without a query"
        }

    private val client: OkHttpClient
    private val headers: Map<String, String> = headers.toMap()
    private val copies = cacheDirectory?.let { LastGoodCopies(it.path) }

    init {
        require(timeoutMillis > 0) { "timeoutMillis must be positive" }
        require(maximumResponseBytes > 0) { "maximumResponseBytes must be positive" }

        requireValidHeaders(this.headers)

        val builder = client.newBuilder().callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        if (client === DEFAULT_CLIENT) {
            // Its ten seconds for each step would cut a longer timeout short.
            builder.connectTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
            builder.readTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
            builder.writeTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        }
        if (cacheDirectory != null) builder.cache(Cache(cacheDirectory, DEFAULT_CACHE_BYTES))
        // The headers are on the request, where the cache sees them for `Vary`. A network interceptor sees every hop of
        // a redirect, and takes them off a request to another origin.
        if (this.headers.isNotEmpty()) builder.addNetworkInterceptor(headersForOrigin(this.headers.keys))
        this.client = builder.build()
    }

    /** The bundle of [namespace] in [language], from the server or from the cache. */
    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement {
        val request = request(url(loadPath, language, namespace)).header("Accept", "application/json").build()
        val url = request.url.toString()
        return try {
            val loaded = execute(request) { bundle(it, language, namespace) }
            copies?.let { if (loaded.isStorable) it.keep(url, loaded.text) else it.drop(url) }
            loaded.bundle
        } catch (error: HttpTransientException) {
            copy(url) ?: cached(request, language, namespace) ?: throw error
        } catch (error: BackendNotFoundException) {
            copies?.drop(url)
            throw error
        } catch (error: HttpInvalidResponseException) {
            // Or it would be read again from the HTTP cache for as long as it is fresh.
            forget(url)
            throw error
        }
    }

    private fun request(url: HttpUrl): Request.Builder {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) -> builder.header(name, value) }
        return builder
    }

    private suspend fun copy(url: String): JsonElement? {
        val copies = copies ?: return null
        val text = withContext(Dispatchers.IO) { copies.read(url) } ?: return null
        return try {
            parseBundle(text)
        } catch (_: HttpInvalidResponseException) {
            null
        }
    }

    private fun forget(url: String) {
        try {
            val urls = client.cache?.urls() ?: return
            while (urls.hasNext()) {
                if (urls.next() == url) urls.remove()
            }
        } catch (_: IOException) {
            // It expires by itself.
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
        val payload = missingKeyPayload(key, fallbackValue)
        val requests =
            languages.map {
                val body = payload.toRequestBody("application/json".toMediaType())
                request(url(path, it, namespace))
                    .post(body)
                    .build()
            }
        val failures =
            coroutineScope {
                requests
                    .map { request ->
                        async {
                            try {
                                execute(request) { checkStatus(it.code) }
                                null
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (error: BackendException) {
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
        requireSafeComponents(language, namespace)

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

    private fun headersForOrigin(names: Set<String>): Interceptor =
        Interceptor { chain ->
            val request = chain.request()
            val url = request.url
            if (url.scheme == base.scheme && url.host == base.host && url.port == base.port) {
                return@Interceptor chain.proceed(request)
            }
            val builder = request.newBuilder()
            names.forEach(builder::removeHeader)
            chain.proceed(builder.build())
        }

    private class Loaded(
        val bundle: JsonElement,
        val text: String,
        val isStorable: Boolean,
    )

    private fun bundle(
        response: Response,
        language: String,
        namespace: String,
    ): Loaded {
        checkBundleStatus(response.code, language, namespace)

        val body = response.body
        if (body.contentLength() > maximumResponseBytes) throw HttpResponseTooLargeException(maximumResponseBytes)
        val source = body.source()
        // Asks for one byte more than the limit, so that an answer that never ends is not read whole.
        if (source.request(minOf(maximumResponseBytes, Long.MAX_VALUE - 1) + 1)) {
            throw HttpResponseTooLargeException(maximumResponseBytes)
        }
        val text = source.readUtf8()
        return Loaded(parseBundle(text), text, !forbidsStoring(response.header("Cache-Control")))
    }

    // Without a directory, the cache of the caller's client may still have a copy.
    private suspend fun cached(
        request: Request,
        language: String,
        namespace: String,
    ): JsonElement? {
        if (copies != null || client.cache == null) return null
        val stale =
            CacheControl
                .Builder()
                .onlyIfCached()
                .maxStale(Int.MAX_VALUE, TimeUnit.SECONDS)
                .build()
        return try {
            execute(request.newBuilder().cacheControl(stale).build()) { bundle(it, language, namespace).bundle }
        } catch (_: IOException) {
            null
        } catch (_: BackendException) {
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
                            error is IOException -> {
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
}

/** An [HttpBackend] with OkHttp. */
public actual fun httpBackend(
    baseUrl: String,
    loadPath: String,
    addPath: String?,
    headers: Map<String, String>,
    cacheDirectory: String?,
    timeoutMillis: Long,
    maximumResponseBytes: Long,
): Backend =
    HttpBackend(
        baseUrl = baseUrl,
        loadPath = loadPath,
        addPath = addPath,
        headers = headers,
        cacheDirectory = cacheDirectory?.let(::File),
        timeoutMillis = timeoutMillis,
        maximumResponseBytes = maximumResponseBytes,
    )
