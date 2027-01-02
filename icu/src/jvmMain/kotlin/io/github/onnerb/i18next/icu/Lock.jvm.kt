// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import java.util.concurrent.locks.ReentrantLock

internal actual fun newLock(): Lock =
    object : Lock {
        private val lock = ReentrantLock()

        override fun lock() = lock.lock()

        override fun unlock() = lock.unlock()
    }
