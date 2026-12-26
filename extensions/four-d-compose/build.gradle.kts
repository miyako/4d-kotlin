plugins {
    alias(libs.plugins.kotlinMultiplatform)
    `maven-publish`
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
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
            api(project(":core:four-d-orda"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "io.github.miyako.fourd.compose"
        compileSdk = 35
        defaultConfig { minSdk = 24 }
    }
}
