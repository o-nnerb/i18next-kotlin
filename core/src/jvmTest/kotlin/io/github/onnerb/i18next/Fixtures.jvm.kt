// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

import java.io.File

private fun file(name: String): File =
    File(checkNotNull(Conformance::class.java.getResource("/$name")) { "no test data: $name" }.toURI())

internal actual val fixtureDirectory: String
    get() = file("bundles").parent

internal actual fun fixture(name: String): String = file(name).readText()
