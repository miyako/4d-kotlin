plugins {
    alias(libs.plugins.kotlinJvm)
    application
}

dependencies {
    implementation(project(":core:four-d-core"))
    implementation(project(":core:four-d-transport"))
    implementation(project(":core:four-d-rest"))
    implementation(project(":core:four-d-session"))
    implementation(project(":core:four-d-orda"))
    implementation(libs.kotlinx.coroutines.core)
}

application {
    mainClass.set("io.github.miyako.fourd.sample.MainKt")
}
