// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock

internal actual fun newLock(): Lock =
    object : Lock {
        private val lock = ReentrantLock()

        override fun lock() = lock.lock()

        override fun unlock() = lock.unlock()
    }

internal actual fun <T : Any> weakly(value: T): () -> T? {
    val reference = WeakReference(value)
    return reference::get
}

internal actual fun systemLanguageTags(): List<String> =
    listOf(Locale.getDefault().toLanguageTag()).filter { it != "und" }

internal actual suspend fun readTextFile(path: String): String? =
    withContext(Dispatchers.IO) {
        try {
            File(path).readText()
        } catch (_: IOException) {
            null
        }
    }
