// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import java.io.File

/** A [FileSystemBackend] over [directory]. */
public fun FileSystemBackend(
    directory: File,
    loadPath: String = "{{lng}}/{{ns}}.json",
): FileSystemBackend = FileSystemBackend(directory.path, loadPath)
