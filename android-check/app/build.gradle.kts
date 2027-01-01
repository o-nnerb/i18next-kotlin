// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

// An app that uses the published library, shrunk by R8 as a release build is.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "check.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "check.app"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            testProguardFiles("proguard-test-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    testBuildType = "release"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("io.github.o-nnerb:i18next-formatters:0.1.0-SNAPSHOT")
    implementation("io.github.o-nnerb:i18next-http:0.1.0-SNAPSHOT")
    implementation("io.github.o-nnerb:i18next-icu:0.1.0-SNAPSHOT")
    // The test runner needs it in the app.
    implementation(libs.android.tracing)

    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(libs.android.test.junit)
}
