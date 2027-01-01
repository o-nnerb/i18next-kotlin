// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

/** A message is parsed once. Cleared when it grows past the limit, so that generated texts can't pile up. */
internal class MessageCache {
    private val lock = newLock()
    private val parsed = HashMap<String, Result<List<MessageNode>>>()

    fun nodes(
        message: String,
        requiresOtherClause: Boolean,
    ): List<MessageNode> {
        lock.withLock { parsed[message] }?.let { return it.getOrThrow() }
        val result =
            try {
                Result.success(MessageParser.parse(message, requiresOtherClause))
            } catch (error: IcuMessageError) {
                Result.failure(error)
            }
        lock.withLock {
            if (parsed.size >= LIMIT) parsed.clear()
            parsed[message] = result
        }
        return result.getOrThrow()
    }

    private companion object {
        const val LIMIT = 1000
    }
}

internal interface Lock {
    fun lock()

    fun unlock()
}

internal expect fun newLock(): Lock

private inline fun <T> Lock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}
