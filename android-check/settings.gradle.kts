// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT

// A separate build that runs the library on Android. It needs an emulator, so it is not part of CI.
pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        maven { url = uri("../build/consumer-repo") }
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "android-check"

include("app", "conformance")
