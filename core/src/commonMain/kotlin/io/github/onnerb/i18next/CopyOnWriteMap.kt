// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlin.concurrent.Volatile

/** A map read without locking and copied on every write, for what is written seldom and read on every lookup. */
internal class CopyOnWriteMap<K, V>(
    initial: Map<K, V> = emptyMap(),
) {
    private val lock = newLock()

    @Volatile
    private var entries: Map<K, V> = HashMap(initial)

    val size: Int
        get() = entries.size

    operator fun get(key: K): V? = entries[key]

    operator fun set(
        key: K,
        value: V,
    ) {
        lock.withLock { entries = entries + (key to value) }
    }

    fun clear() {
        lock.withLock { entries = emptyMap() }
    }
}
