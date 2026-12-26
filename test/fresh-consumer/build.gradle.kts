plugins {
    kotlin("jvm") version "2.1.0"
    application
}

group = "com.example.fourdconsumer"
version = "1.0.0"

dependencies {
    // A consumer should only need the published artifact, not this repository's modules.
    implementation("io.github.miyako.fourd:four-d-orda:0.8.0-SNAPSHOT")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
}

application {
    mainClass.set("consumer.MainKt")
}


tasks.register<JavaExec>("real4dCheck") {
    group = "verification"
    description = "Runs the SDK compatibility pass against a real 4D REST server."
    mainClass.set("consumer.RealCheckKt")
    classpath = sourceSets["main"].runtimeClasspath
}
