// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement

/** How many creations are remembered before starting over, so that generated keys can't pile up. */
private const val MAXIMUM_REMEMBERED = 10_000

/**
 * Loads bundles from a [Backend] into the [ResourceStore].
 *
 * - Concurrent requests for the same bundle share one read.
 * - Bundles already in the store are not read again.
 * - A bundle whose read failed is not retried by later loads (so `pt-BR` isn't requested on every language switch when
 *   only `pt` exists), which still report the failure. `force` reads it again.
 * - A forced load never takes what a read that had already started brings: it reads again once that one is done.
 * - A missing key is created once. It is only sent again if creating it failed.
 */
internal class BackendConnector(
    private val backend: Backend,
    private val store: ResourceStore,
    private val options: BackendOptions,
) {
    private sealed class Outcome {
        data object Available : Outcome()

        data class Loaded(
            val key: ResourceKey,
        ) : Outcome()

        data class Failed(
            val failure: LoadFailure,
        ) : Outcome()

        /** An earlier read failed and nothing was read now. */
        data class StillFailed(
            val failure: LoadFailure,
        ) : Outcome()
    }

    private class Read(
        val id: Int,
        val force: Boolean,
    ) {
        var hasStarted = false
        lateinit var outcome: Deferred<Outcome>
    }

    private data class Creation(
        val languages: List<String>,
        val namespace: String,
        val key: String,
        val fallbackValue: String?,
        val isUpdate: Boolean,
    )

    // Reads are shared between callers, so they run here: cancelling one caller never cancels them.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val readSlots = Semaphore(maxOf(1, options.maxParallelReads))
    private val createSlots = Semaphore(maxOf(1, options.maxParallelCreates))

    private val lock = newLock()
    private val inflight = HashMap<ResourceKey, Read>()
    private var reads = 0
    private val failed = HashMap<ResourceKey, LoadFailure>()
    private val created = HashSet<Creation>()

    /** Every caller that asked for a bundle is told how it went, also when another caller's read served it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun load(
        languages: List<String>,
        namespaces: List<String>,
        force: Boolean = false,
        onEvent: (I18nextEvent) -> Unit,
    ): LoadReport {
        val keys = languages.flatMap { language -> namespaces.map { ResourceKey(language, it) } }.distinct()
        val reads = mutableListOf<Deferred<Outcome>>()
        val outcomes =
            try {
                coroutineScope {
                    // Undispatched, so that every read is asked for even if the caller is cancelled right away.
                    keys.mapTo(reads) {
                        async(start = CoroutineStart.UNDISPATCHED) { ensureLoaded(it, force, onEvent) }
                    }
                    reads.awaitAll()
                }
            } catch (cancellation: CancellationException) {
                // What was already read is in the store: it is still reported.
                report(reads.filter { it.isCompleted && !it.isCancelled }.map { it.getCompleted() }, onEvent)
                throw cancellation
            }
        return report(outcomes, onEvent)
    }

    private fun report(
        outcomes: List<Outcome>,
        onEvent: (I18nextEvent) -> Unit,
    ): LoadReport {
        val loaded = outcomes.filterIsInstance<Outcome.Loaded>().map { it.key }.sortedBy { it.toString() }
        val newFailures = outcomes.filterIsInstance<Outcome.Failed>().map { it.failure }
        val oldFailures = outcomes.filterIsInstance<Outcome.StillFailed>().map { it.failure }
        loaded.forEach { onEvent(I18nextEvent.Loaded(it)) }
        newFailures.forEach { onEvent(I18nextEvent.FailedLoading(it)) }
        return LoadReport(loaded, (newFailures + oldFailures).sortedBy { it.key.toString() })
    }

    /** A load for [key] has finished, successfully or not, and none is running. */
    fun isSettled(key: ResourceKey): Boolean {
        val (running, hasFailed) = lock.withLock { (key in inflight) to (key in failed) }
        return !running && (hasFailed || store.hasResourceBundle(key.language, key.namespace))
    }

    /** Asks the backend to create a key `t` could not find. Fire and forget, as in i18next. */
    fun create(missing: MissingKey) {
        val creation =
            Creation(missing.languages, missing.namespace, missing.key, missing.fallbackValue, missing.isUpdate)
        lock.withLock {
            if (created.size >= MAXIMUM_REMEMBERED) created.clear()
            if (!created.add(creation)) return
        }
        scope.launch {
            try {
                createSlots.withPermit {
                    withDeadline(creation.languages.firstOrNull().orEmpty(), creation.namespace) {
                        backend.create(
                            creation.languages,
                            creation.namespace,
                            creation.key,
                            creation.fallbackValue,
                            creation.isUpdate,
                        )
                    }
                }
            } catch (_: Throwable) {
                lock.withLock { created.remove(creation) }
                ensureActive()
            }
        }
    }

    private suspend fun ensureLoaded(
        key: ResourceKey,
        force: Boolean,
        onEvent: (I18nextEvent) -> Unit,
    ): Outcome {
        if (!force) {
            if (store.hasResourceBundle(key.language, key.namespace)) return Outcome.Available
            lock.withLock { failed[key] }?.let { return Outcome.StillFailed(it) }
        }

        val outcome =
            lock.withLock {
                val previous = inflight[key]
                // A forced load may only share a forced read that hasn't asked the backend yet.
                if (previous != null && (!force || (previous.force && !previous.hasStarted))) {
                    previous.outcome
                } else {
                    val read = Read(++reads, force)
                    read.outcome = scope.async { readAndStore(key, read, previous?.outcome) }
                    inflight[key] = read
                    read.outcome
                }
            }
        return try {
            outcome.await()
        } catch (cancellation: CancellationException) {
            // The caller leaves now, and is still told how the read went when it ends.
            scope.launch {
                when (val late = outcome.await()) {
                    is Outcome.Loaded -> onEvent(I18nextEvent.Loaded(late.key))
                    is Outcome.Failed -> onEvent(I18nextEvent.FailedLoading(late.failure))
                    else -> Unit
                }
            }
            throw cancellation
        }
    }

    private suspend fun readAndStore(
        key: ResourceKey,
        read: Read,
        previous: Deferred<Outcome>?,
    ): Outcome {
        // One at a time for each bundle, so that the older answer can't be stored over the newer.
        previous?.await()
        val outcome = readWithRetry(key, read)
        lock.withLock {
            if (inflight[key] === read) inflight.remove(key)
            if (outcome is Outcome.Failed) failed[key] = outcome.failure else failed.remove(key)
        }
        return outcome
    }

    private suspend fun readWithRetry(
        key: ResourceKey,
        read: Read,
    ): Outcome {
        var wait = maxOf(0, options.retryDelayMillis)
        var attempt = 0

        while (true) {
            try {
                val bundle =
                    readSlots.withPermit {
                        lock.withLock { read.hasStarted = true }
                        withDeadline(key.language, key.namespace) { backend.read(key.language, key.namespace) }
                    }
                store(key, bundle, read.force)
                return Outcome.Loaded(key)
            } catch (error: Throwable) {
                // A backend that throws its own cancellation has failed; only ours stops the read.
                currentCoroutineContext().ensureActive()
                if (error !is RetryableBackendError || attempt >= options.maxRetries) {
                    return Outcome.Failed(LoadFailure(key, error))
                }
                attempt++
                delay(wait)
                wait *= 2
            }
        }
    }

    private fun store(
        key: ResourceKey,
        bundle: JsonElement,
        force: Boolean,
    ) {
        if (force) {
            store.setResourceBundle(key.language, key.namespace, bundle)
        } else {
            store.addResourceBundle(key.language, key.namespace, bundle)
        }
    }

    // A backend may ignore cancellation, so the call is left behind instead, and what it returns later is dropped.
    private suspend fun <T : Any> withDeadline(
        language: String,
        namespace: String,
        operation: suspend () -> T,
    ): T {
        val limit = options.readTimeoutMillis
        if (limit <= 0) return operation()

        val running = scope.async { operation() }
        return withTimeoutOrNull(limit) { running.await() } ?: run {
            running.cancel()
            throw BackendTimeoutException(language, namespace)
        }
    }
}
