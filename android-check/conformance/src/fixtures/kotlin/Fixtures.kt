// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/** The test data is packaged with the tests. */
internal fun fixture(name: String): String =
    checkNotNull(Conformance::class.java.getResource("/$name")) { "no test data: $name" }.readText()
