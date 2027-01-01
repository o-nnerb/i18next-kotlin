// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSLocale
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.preferredLanguages
import platform.Foundation.stringWithContentsOfFile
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

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal actual suspend fun readTextFile(path: String): String? =
    withContext(Dispatchers.IO) {
        NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
    }
