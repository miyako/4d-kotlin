plugins {
    alias(libs.plugins.kotlinJvm)
}

dependencies {
    implementation(project(":core:four-d-core"))
    implementation(project(":core:four-d-transport"))
    implementation(project(":core:four-d-rest"))
    implementation(project(":core:four-d-session"))
    implementation(project(":core:four-d-orda"))

    testImplementation(project(":test:reference-server"))
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
}
