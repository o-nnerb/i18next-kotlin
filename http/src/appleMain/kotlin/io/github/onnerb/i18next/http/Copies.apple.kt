// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class)
internal actual fun readCopy(path: String): String? =
    NSData.dataWithContentsOfFile(path)?.toByteArray()?.decodeToString()

@OptIn(ExperimentalForeignApi::class)
internal actual fun writeCopy(
    directory: String,
    path: String,
    text: String,
) {
    NSFileManager.defaultManager.createDirectoryAtPath(directory, true, null, null)
    text.toData().writeToFile(path, atomically = true)
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun removeCopy(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, null)
}
