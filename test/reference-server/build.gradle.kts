plugins {
    alias(libs.plugins.kotlinJvm)
    application
}

dependencies {
    implementation(project(":core:four-d-core"))
}

application {
    mainClass.set("io.github.miyako.fourd.reference.MainKt")
}
