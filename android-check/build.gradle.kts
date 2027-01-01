// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

buildscript {
    dependencies {
        // The Android plugin brings an older Kotlin of its own; this is the one the library promises to work with.
        classpath(libs.kotlin.gradle.plugin.consumer)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
}
