// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.io.IOException

/**
 * Source of translation resources, read one `(language, namespace)` bundle at a time.
 *
 * Throw an exception that also implements [RetryableBackendError] for transient failures (network timeouts, 5xx); any
 * other exception is final for that bundle. Blocking work belongs in `withContext(Dispatchers.IO)`.
 */
public interface Backend {
    /** The bundle of [namespace] in [language]. */
    public suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement

    /** Stores a key that `t` could not find ([I18nextOptions.saveMissing]). The default does nothing. */
    public suspend fun create(
        languages: List<String>,
        namespace: String,
        key: String,
        fallbackValue: String?,
        isUpdate: Boolean,
    ) {
    }
}

/** Marks a backend exception as transient, so the read is tried again with exponential back-off. */
public interface RetryableBackendError

/** The backend has no bundle for the language and namespace. */
public class BackendNotFoundException(
    /** The language asked for. */
    public val language: String,
    /** The namespace asked for. */
    public val namespace: String,
) : IOException("No bundle for $language/$namespace")

/** A read or a creation that didn't finish within [BackendOptions.readTimeoutMillis]. It is not retried. */
public class BackendTimeoutException(
    /** The language asked for. */
    public val language: String,
    /** The namespace asked for. */
    public val namespace: String,
) : IOException("Timed out on $language/$namespace")

/** The language or namespace is not usable as a path component. */
public class InvalidBackendKeyException(
    /** The language or namespace that was refused. */
    public val component: String,
) : IOException("Not usable in a path: $component")

/** Limits of the reads and creations asked of a [Backend]. */
public data class BackendOptions(
    /** Reads running at the same time. */
    val maxParallelReads: Int = 10,
    /** Missing keys being created at the same time. */
    val maxParallelCreates: Int = 10,
    /** Extra attempts after the first for [RetryableBackendError]s. */
    val maxRetries: Int = 5,
    /** First back-off; doubles after every retry. */
    val retryDelayMillis: Long = 350,
    /**
     * How long one read or creation may take before it is given up with [BackendTimeoutException], so that a backend
     * which never answers can't hold its bundle for good. Zero or less waits forever.
     */
    val readTimeoutMillis: Long = 60_000,
)

/** What one read of a [Backend] asks for. */
public data class ResourceKey(
    /** The language of the bundle. */
    val language: String,
    /** The namespace of the bundle. */
    val namespace: String,
) {
    /** `language/namespace`. */
    override fun toString(): String = "$language/$namespace"
}

/** A bundle that couldn't be read. */
public data class LoadFailure(
    /** The bundle asked for. */
    val key: ResourceKey,
    /** What the backend threw. */
    val error: Throwable,
)

/** Result of a load. Failures never abort the call: translation falls through to the other languages. */
public data class LoadReport(
    /** Bundles read from the backend by this call (or by a read it joined), sorted. */
    val loaded: List<ResourceKey> = emptyList(),
    /** Bundles this call asked for that couldn't be read, also when the attempt was an earlier call's. Sorted. */
    val failures: List<LoadFailure> = emptyList(),
) {
    /** Whether every bundle asked for is there. */
    val isComplete: Boolean
        get() = failures.isEmpty()

    internal operator fun plus(other: LoadReport): LoadReport =
        LoadReport(
            (loaded + other.loaded).sortedBy { it.toString() },
            (failures + other.failures).sortedBy { it.key.toString() },
        )
}

/** Serves bundles from a map. Mostly useful for tests and previews. */
public class InMemoryBackend(
    private val resources: Resources,
) : Backend {
    /** The bundle of [namespace] in [language]. */
    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement = resources[language]?.get(namespace) ?: throw BackendNotFoundException(language, namespace)
}

/**
 * Reads `{{lng}}/{{ns}}.json` (configurable) from a directory.
 *
 * @property loadPath relative to [directory]; `{{lng}}` and `{{ns}}` are substituted.
 */
public class FileSystemBackend(
    private val directory: File,
    private val loadPath: String = "{{lng}}/{{ns}}.json",
) : Backend {
    /** The bundle of [namespace] in [language]. */
    override suspend fun read(
        language: String,
        namespace: String,
    ): JsonElement {
        // Languages and namespaces come from callers: they must not climb out of the directory.
        for (component in listOf(language, namespace)) {
            if (!isSafePathComponent(component)) throw InvalidBackendKeyException(component)
        }
        val file = File(directory, loadPath.replace("{{lng}}", language).replace("{{ns}}", namespace))
        val text =
            withContext(Dispatchers.IO) {
                try {
                    file.readText()
                } catch (_: IOException) {
                    throw BackendNotFoundException(language, namespace)
                }
            }
        return ResourceJson.parse(text)
    }

    private fun isSafePathComponent(value: String): Boolean =
        value.isNotEmpty() && '/' !in value && '\\' !in value && ".." !in value
}
