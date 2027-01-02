// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile
import platform.posix.getenv

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal actual fun fixture(name: String): String {
    val directory = checkNotNull(getenv("FIXTURES")) { "FIXTURES is not set" }.toKString()
    val path = "$directory/$name"
    return checkNotNull(NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)) { "no test data: $name" }
}
