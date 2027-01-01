// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import platform.posix.getenv

@OptIn(ExperimentalForeignApi::class)
internal actual val fixtureDirectory: String
    get() = checkNotNull(getenv("FIXTURES")) { "FIXTURES is not set" }.toKString()

internal actual fun fixture(name: String): String =
    runBlocking { checkNotNull(readTextFile("$fixtureDirectory/$name")) { "no test data: $name" } }
