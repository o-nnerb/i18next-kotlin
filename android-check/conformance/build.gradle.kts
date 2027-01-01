// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

// Every i18next scenario on Android's runtime, whose regular expressions and Unicode data differ from the JDK's. The
// sources of the library are compiled here, as the scenarios use what is internal to it.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "check.conformance"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    sourceSets.named("androidTest") {
        kotlin.directories.add("../../core/src/main/kotlin")
        kotlin.directories.add("../../core/src/conformance/kotlin")
        resources.directories.add("../../core/src/main/resources")
        resources.directories.add("../../core/src/test/resources")
    }
}

dependencies {
    androidTestImplementation(libs.serialization.json)
    androidTestImplementation(libs.coroutines.core)
    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(libs.android.test.junit)
}
