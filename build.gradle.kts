plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.kotlinAndroid) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.sqldelight) apply false
}

allprojects {
    group = "io.github.miyako.fourd"
    version = "0.8.0-SNAPSHOT"
}

val jvmPublishedModules = listOf(
    ":core:four-d-core",
    ":core:four-d-transport",
    ":core:four-d-rest",
    ":core:four-d-session",
    ":core:four-d-orda",
    ":extensions:four-d-compose",
    ":extensions:four-d-offline",
    ":extensions:four-d-push",
    ":platform:four-d-platform",
    ":platform:four-d-secure-storage",
)

tasks.register("publishJvmToMavenLocal") {
    group = "publishing"
    description = "Publishes JVM SDK artifacts and KMP root metadata to Maven Local."
    dependsOn(
        jvmPublishedModules.flatMap { module ->
            listOf(
                "$module:publishKotlinMultiplatformPublicationToMavenLocal",
                "$module:publishJvmPublicationToMavenLocal",
            )
        } + ":extensions:four-d-codegen:publishToMavenLocal",
    )
}
