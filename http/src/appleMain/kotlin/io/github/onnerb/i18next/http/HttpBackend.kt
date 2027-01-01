// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.Backend
import io.github.onnerb.i18next.BackendException
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLCache
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLRequestReturnCacheDataDontLoad
import platform.Foundation.NSURLRequestUseProtocolCachePolicy
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseCancel
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val MEMORY_CACHE_BYTES = 5L * 1024 * 1024

// A response is only kept when it is under a twentieth of this.
private const val DISK_CACHE_BYTES = 50L * 1024 * 1024

/**
 * Loads bundles over HTTP with `URLSession`. It behaves as [httpBackend] describes.
 *
 * Make one and keep it: its session lives as long as the process.
 *
 * @param baseUrl an `http` or `https` URL, with an optional path and no query. An app needs an App Transport Security
 * exception for `http`.
 * @param loadPath relative to [baseUrl]; `{{lng}}` and `{{ns}}` are substituted in the path and in query values, and
 * escaped so that they stay where they are put.
 * @param addPath where missing keys are posted, written as [loadPath]. Null turns sending off.
 * @param headers sent with every request. A redirect to another origin (scheme, host or port) doesn't get them, since
 * any of them may hold a credential.
 * @param cacheDirectory where responses are kept. Null keeps none.
 * @param timeoutMillis the longest one request may take from start to end.
 * @param maximumResponseBytes the largest bundle accepted, after decompression.
 */
@OptIn(ExperimentalForeignApi::class)
public class HttpBackend(
    private val baseUrl: String,
    private val loadPath: String = "locales/{{lng}}/{{ns}}.json",
    private val addPath: String? = "locales/add/{{lng}}/{{ns}}",
    headers: Map<String, String> = emptyMap(),
    cacheDirectory: String? = null,
    private val timeoutMillis: Long = 30_000,
    private val maximumResponseBytes: Long = DEFAULT_MAXIMUM_BYTES,
) : Backend {
    private val headers: Map<String, String> = headers.toMap()
    private val isCaching = cacheDirectory != null
    private val delegate: Delegate
    private val session: NSURLSession

    init {
        val base = NSURL.URLWithString(baseUrl)
        val isHttp = base?.scheme?.lowercase() in listOf("http", "https") && !base?.host.isNullOrEmpty()
        require(isHttp && '?' !in baseUrl && '#' !in baseUrl) { "Not an http or https URL without a query" }
        require(timeoutMillis > 0) { "timeoutMillis must be positive" }
        require(maximumResponseBytes > 0) { "maximumResponseBytes must be positive" }

        val configuration = NSURLSessionConfiguration.defaultSessionConfiguration
        configuration.timeoutIntervalForResource = timeoutMillis / 1000.0
        configuration.URLCache =
            cacheDirectory?.let {
                NSURLCache(
                    memoryCapacity = MEMORY_CACHE_BYTES.convert(),
                    diskCapacity = DISK_CACHE_BYTES.convert(),
                    directoryURL = NSURL.fileURLWithPath(it, isDirectory = true),
                )
            }
        delegate = Delegate(checkNotNull(base), this.headers, maximumResponseBytes)
        session = NSURLSession.sessionWithConfiguration(configuration, delegate, null)
    }

    /** The bundle of [namespace] in [language], from the server or from the cache. */
    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement {
        val url = url(loadPath, language, namespace)
        return try {
            bundle(execute(request(url)), language, namespace)
        } catch (error: HttpTransientException) {
            cached(url, language, namespace) ?: throw error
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
        val body = missingKeyPayload(key, fallbackValue).toData()
        val requests =
            languages.map {
                val request = request(url(path, it, namespace))
                request.setHTTPMethod("POST")
                request.setHTTPBody(body)
                request.setValue("application/json", forHTTPHeaderField = "Content-Type")
                request
            }
        val failures =
            coroutineScope {
                requests
                    .map { request ->
                        async {
                            try {
                                checkStatus(execute(request).status)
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
    ): NSURL {
        requireSafeComponents(language, namespace)
        return checkNotNull(NSURL.URLWithString(expandUrl(baseUrl, template, language, namespace))) {
            "The path template doesn't make a URL"
        }
    }

    private fun request(
        url: NSURL,
        cachePolicy: ULong = NSURLRequestUseProtocolCachePolicy,
    ): NSMutableURLRequest {
        val request = NSMutableURLRequest(url, cachePolicy, timeoutMillis / 1000.0)
        request.setValue("application/json", forHTTPHeaderField = "Accept")
        headers.forEach { (name, value) -> request.setValue(value, forHTTPHeaderField = name) }
        return request
    }

    private fun bundle(
        response: Answer,
        language: String,
        namespace: String,
    ): JsonElement {
        checkBundleStatus(response.status, language, namespace)
        return parseBundle(response.body.decodeToString())
    }

    // The copy in the cache, however stale, or null when there is none.
    private suspend fun cached(
        url: NSURL,
        language: String,
        namespace: String,
    ): JsonElement? {
        if (!isCaching) return null
        return try {
            bundle(execute(request(url, NSURLRequestReturnCacheDataDontLoad)), language, namespace)
        } catch (_: BackendException) {
            null
        }
    }

    /** Runs [request]. Cancelling the coroutine cancels it. */
    private suspend fun execute(request: NSURLRequest): Answer =
        suspendCancellableCoroutine { continuation ->
            val task = session.dataTaskWithRequest(request)
            delegate.expect(task) { result ->
                result.fold(continuation::resume, continuation::resumeWithException)
            }
            continuation.invokeOnCancellation { task.cancel() }
            task.resume()
        }

    private class Answer(
        val status: Int,
        val body: ByteArray,
    )

    private class Exchange(
        val done: (Result<Answer>) -> Unit,
    ) {
        var status: Int? = null
        val chunks = mutableListOf<ByteArray>()
        var size = 0L
        var isTooLarge = false
    }

    // The session calls it on a queue of its own, one call at a time.
    private class Delegate(
        private val base: NSURL,
        private val headers: Map<String, String>,
        private val maximumResponseBytes: Long,
    ) : NSObject(),
        NSURLSessionDataDelegateProtocol {
        private val lock = NSRecursiveLock()
        private val exchanges = mutableMapOf<ULong, Exchange>()

        fun expect(
            task: NSURLSessionTask,
            done: (Result<Answer>) -> Unit,
        ) {
            locked { exchanges[task.taskIdentifier] = Exchange(done) }
        }

        override fun URLSession(
            session: NSURLSession,
            dataTask: NSURLSessionDataTask,
            didReceiveResponse: NSURLResponse,
            completionHandler: (NSURLSessionResponseDisposition) -> Unit,
        ) {
            val exchange = locked { exchanges[dataTask.taskIdentifier] }
            exchange?.status = (didReceiveResponse as? NSHTTPURLResponse)?.statusCode?.toInt()
            if (exchange != null && didReceiveResponse.expectedContentLength > maximumResponseBytes) {
                exchange.isTooLarge = true
                completionHandler(NSURLSessionResponseCancel)
            } else {
                completionHandler(NSURLSessionResponseAllow)
            }
        }

        override fun URLSession(
            session: NSURLSession,
            dataTask: NSURLSessionDataTask,
            didReceiveData: NSData,
        ) {
            val exchange = locked { exchanges[dataTask.taskIdentifier] } ?: return
            exchange.size += didReceiveData.length.toLong()
            if (exchange.size > maximumResponseBytes) {
                exchange.isTooLarge = true
                exchange.chunks.clear()
                dataTask.cancel()
            } else {
                exchange.chunks.add(didReceiveData.toByteArray())
            }
        }

        override fun URLSession(
            session: NSURLSession,
            task: NSURLSessionTask,
            willPerformHTTPRedirection: NSHTTPURLResponse,
            newRequest: NSURLRequest,
            completionHandler: (NSURLRequest?) -> Unit,
        ) {
            val next = newRequest.mutableCopy() as NSMutableURLRequest
            val isSameOrigin = newRequest.URL?.let { origin(it) == origin(base) } == true
            headers.forEach { (name, value) ->
                next.setValue(if (isSameOrigin) value else null, forHTTPHeaderField = name)
            }
            completionHandler(next)
        }

        override fun URLSession(
            session: NSURLSession,
            task: NSURLSessionTask,
            didCompleteWithError: NSError?,
        ) {
            val exchange = locked { exchanges.remove(task.taskIdentifier) } ?: return
            val status = exchange.status
            val result =
                when {
                    exchange.isTooLarge -> {
                        Result.failure(HttpResponseTooLargeException(maximumResponseBytes))
                    }

                    didCompleteWithError != null || status == null -> {
                        // Not the description of the error, which may quote the URL, and with it a token.
                        val reason = didCompleteWithError?.let { "${it.domain} ${it.code}" } ?: "not an HTTP response"
                        Result.failure(HttpTransientException(null, Exception(reason)))
                    }

                    else -> {
                        Result.success(Answer(status, join(exchange)))
                    }
                }
            exchange.done(result)
        }

        private fun join(exchange: Exchange): ByteArray {
            val body = ByteArray(exchange.size.toInt())
            var offset = 0
            for (chunk in exchange.chunks) {
                chunk.copyInto(body, offset)
                offset += chunk.size
            }
            return body
        }

        private fun origin(url: NSURL): Triple<String?, String?, Int> {
            val scheme = url.scheme?.lowercase()
            val port = url.port?.intValue ?: if (scheme == "https") 443 else 80
            return Triple(scheme, url.host?.lowercase(), port)
        }

        private fun <T> locked(block: () -> T): T {
            lock.lock()
            try {
                return block()
            } finally {
                lock.unlock()
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val result = ByteArray(size)
    if (size > 0) result.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return result
}

@OptIn(BetaInteropApi::class)
private fun String.toData(): NSData =
    checkNotNull(NSString.create(string = this).dataUsingEncoding(NSUTF8StringEncoding))

/** An [HttpBackend] with `URLSession`. */
public actual fun httpBackend(
    baseUrl: String,
    loadPath: String,
    addPath: String?,
    headers: Map<String, String>,
    cacheDirectory: String?,
    timeoutMillis: Long,
    maximumResponseBytes: Long,
): Backend = HttpBackend(baseUrl, loadPath, addPath, headers, cacheDirectory, timeoutMillis, maximumResponseBytes)
