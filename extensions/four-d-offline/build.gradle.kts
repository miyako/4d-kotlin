plugins {
    alias(libs.plugins.kotlinMultiplatform)
    `maven-publish`
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.sqldelight)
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
            implementation(libs.sqldelight.runtime)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

sqldelight {
    databases {
        create("FourDOfflineDatabase") {
            packageName.set("io.github.miyako.fourd.offline.db")
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "io.github.miyako.fourd.offline"
        compileSdk = 35
        defaultConfig { minSdk = 24 }
    }
}
