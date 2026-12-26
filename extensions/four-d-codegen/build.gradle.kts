plugins {
    alias(libs.plugins.kotlinJvm)
    `maven-publish`
    `java-gradle-plugin`
}

dependencies {
    implementation(project(":core:four-d-orda"))
    implementation(libs.kotlinpoet)
    implementation(gradleApi())
    testImplementation(libs.kotlin.test)
    testImplementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:2.1.0")
    testImplementation("org.jetbrains.kotlin:kotlin-serialization-compiler-plugin-embeddable:2.1.0")
}

gradlePlugin {
    plugins {
        create("fourDCodegen") {
            id = "io.github.miyako.fourd.codegen"
            displayName = "4D Kotlin SDK catalog code generation"
            description = "Generates typed Kotlin models and repositories from a 4D catalog snapshot."
            implementationClass = "io.github.miyako.fourd.codegen.FourDCodegenPlugin"
        }
    }
}
