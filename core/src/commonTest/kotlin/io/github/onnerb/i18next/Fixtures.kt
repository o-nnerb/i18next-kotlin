// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next

/** The directory of the test data, which on Apple platforms is where the files are read from. */
internal expect val fixtureDirectory: String

/** The text of a file of `src/testData`. */
internal expect fun fixture(name: String): String
