// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.http

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal actual fun readCopy(path: String): String? =
    try {
        File(path).takeIf { it.isFile }?.readText()
    } catch (_: IOException) {
        null
    }

internal actual fun writeCopy(
    directory: String,
    path: String,
    text: String,
) {
    try {
        val parent = File(directory).apply { mkdirs() }
        // Written aside and moved, so that a reader never finds half a file.
        val temporary = File.createTempFile("copy", ".tmp", parent)
        temporary.writeText(text)
        Files.move(temporary.toPath(), File(path).toPath(), StandardCopyOption.REPLACE_EXISTING)
    } catch (_: IOException) {
        // The disk is full or read-only: there is no copy to fall back on.
    }
}

internal actual fun removeCopy(path: String) {
    File(path).delete()
}
