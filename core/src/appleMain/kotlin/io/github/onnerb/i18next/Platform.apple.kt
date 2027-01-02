// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSLocale
import platform.Foundation.NSRecursiveLock
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.preferredLanguages
import platform.posix.memcpy
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference

internal actual fun newLock(): Lock =
    object : Lock {
        private val lock = NSRecursiveLock()

        override fun lock() = lock.lock()

        override fun unlock() = lock.unlock()
    }

@OptIn(ExperimentalNativeApi::class)
internal actual fun <T : Any> weakly(value: T): () -> T? {
    val reference = WeakReference(value)
    return { reference.get() }
}

internal actual fun systemLanguageTags(): List<String> = NSLocale.preferredLanguages.filterIsInstance<String>()

@OptIn(ExperimentalForeignApi::class)
internal actual suspend fun readFile(path: String): ByteArray? =
    withContext(Dispatchers.IO) {
        NSData.dataWithContentsOfFile(path)?.let { data ->
            val bytes = ByteArray(data.length.toInt())
            if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
            bytes
        }
    }
