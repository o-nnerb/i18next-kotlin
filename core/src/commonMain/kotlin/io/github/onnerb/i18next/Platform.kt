// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/** A reentrant lock. */
internal interface Lock {
    fun lock()

    fun unlock()
}

internal expect fun newLock(): Lock

internal inline fun <T> Lock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}

/** A reference that doesn't keep [value] alive: it returns null once it is gone. */
internal expect fun <T : Any> weakly(value: T): () -> T?

/** The BCP 47 tags of the languages the system is set to, the most wanted first. */
internal expect fun systemLanguageTags(): List<String>

/** The UTF-8 text of the file at [path], or null when it can't be read. Doesn't block the caller. */
internal expect suspend fun readTextFile(path: String): String?
