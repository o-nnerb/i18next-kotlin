plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

dependencies {
    api(libs.coroutines.core)
    api(libs.serialization.json)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.junit.bom))
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// The scenario runner is also compiled by android-check, which runs it on a device.
kotlin.sourceSets.test {
    kotlin.srcDir("src/conformance/kotlin")
}

tasks.test {
    useJUnitPlatform()
}
