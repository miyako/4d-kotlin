plugins {
    alias(libs.plugins.kotlinMultiplatform)
    `maven-publish`
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidLibrary) apply false
}

val enableAndroid = (providers.gradleProperty("fourd.android").orNull
    ?: System.getenv("ANDROID_HOME")?.let { "true" }
    ?: "false").toBoolean()

if (enableAndroid) apply(plugin = "com.android.library")

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    if (enableAndroid) androidTarget()

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "io.github.miyako.fourd.core"
        compileSdk = 35
        defaultConfig { minSdk = 24 }
    }
}
