plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.androidApplication) apply false
}

val enableAndroid = (providers.gradleProperty("fourd.android").orNull
    ?: System.getenv("ANDROID_HOME")?.let { "true" }
    ?: "false").toBoolean()
if (enableAndroid) apply(plugin = "com.android.application")

kotlin {
    jvm()
    iosArm64()
    iosSimulatorArm64 {
        binaries.framework {
            baseName = "FourDComposeSample"
            isStatic = true
        }
    }
    if (enableAndroid) androidTarget()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":extensions:four-d-compose"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.kotlinx.coroutines.core)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
        }
        if (enableAndroid) {
            getByName("androidMain").dependencies {
                implementation("androidx.activity:activity-compose:1.9.3")
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "io.github.miyako.fourd.sample.MainKt"
    }
}

if (enableAndroid) {
    configure<com.android.build.api.dsl.ApplicationExtension> {
        namespace = "io.github.miyako.fourd.sample"
        compileSdk = 35
        defaultConfig {
            applicationId = "io.github.miyako.fourd.sample"
            minSdk = 24
            targetSdk = 35
            versionCode = 1
            versionName = "0.1.0"
        }
    }
}
