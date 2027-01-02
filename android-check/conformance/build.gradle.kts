// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

// Every i18next scenario on Android's runtime, whose regular expressions and Unicode data differ from the JDK's,
// against the published artifact. Only the scenarios are compiled here.
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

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
        kotlin.directories.add("../../core/src/conformance/kotlin")
        kotlin.directories.add("src/fixtures/kotlin")
        resources.directories.add("../../core/src/testData")
    }
}

// The scenarios reach what is internal to the library, which Kotlin allows to its friends.
val library: Configuration by configurations.creating {
    isTransitive = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
    }
}

tasks.withType<KotlinCompile>().configureEach {
    friendPaths.from(library)
    compilerOptions.optIn.add("io.github.onnerb.i18next.InternalI18nextApi")
}

dependencies {
    library("io.github.o-nnerb:i18next-core-jvm:0.1.0-SNAPSHOT")
    androidTestImplementation("io.github.o-nnerb:i18next-core:0.1.0-SNAPSHOT")
    androidTestImplementation(libs.serialization.json)
    androidTestImplementation(libs.coroutines.core)
    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(libs.android.test.junit)
}
