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
            api(project(":core:four-d-core"))
            api(libs.ktor.client.core)
            implementation(libs.kotlinx.coroutines.core)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.cio)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        if (enableAndroid) {
            getByName("androidMain").dependencies {
                implementation(libs.ktor.client.okhttp)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "io.github.miyako.fourd.transport"
        compileSdk = 35
        defaultConfig { minSdk = 24 }
    }
}
