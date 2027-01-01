// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import io.github.onnerb.i18next.RetryableBackendError
import java.io.IOException

/**
 * A failure worth trying again: a network error, or a 408, 425, 429 or 5xx response. Its message leaves out the URL,
 * which may carry a token.
 */
public class HttpTransientException(
    /** The status of the response, or null when none arrived. */
    public val statusCode: Int?,
    cause: Throwable? = null,
) : IOException(statusCode?.let { "HTTP $it" } ?: "Network error", cause),
    RetryableBackendError

/** A status that trying again won't change. */
public class HttpStatusException(
    /** The status of the response. */
    public val statusCode: Int,
) : IOException("HTTP $statusCode")

/** A bundle larger than [HttpBackend] accepts. */
public class HttpResponseTooLargeException(
    /** The limit that was passed. */
    public val maximumBytes: Long,
) : IOException("The response is larger than $maximumBytes bytes")

/** A successful response whose body is not JSON. */
public class HttpInvalidResponseException(
    cause: Throwable,
) : IOException("The response is not JSON", cause)
