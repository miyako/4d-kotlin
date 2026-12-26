plugins {
    alias(libs.plugins.kotlinMultiplatform)
    `maven-publish`
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    if (providers.gradleProperty("fourd.android").isPresent || System.getenv("ANDROID_HOME") != null) {
        androidTarget()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core:four-d-core"))
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
