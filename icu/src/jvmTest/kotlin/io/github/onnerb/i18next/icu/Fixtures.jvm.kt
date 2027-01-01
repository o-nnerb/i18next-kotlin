// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

package io.github.onnerb.i18next.icu

import java.io.File

internal actual fun fixture(name: String): String = File(System.getProperty("fixtures"), name).readText()
