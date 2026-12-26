pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "4d-kotlin"

include(
    ":core:four-d-core",
    ":core:four-d-transport",
    ":core:four-d-rest",
    ":core:four-d-session",
    ":core:four-d-orda",
    ":extensions:four-d-compose",
    ":extensions:four-d-offline",
    ":extensions:four-d-codegen",
    ":extensions:four-d-push",
    ":platform:four-d-secure-storage",
    ":platform:four-d-platform",
    ":samples:desktop",
    ":samples:compose-multiplatform",
    ":test:reference-server",
    ":test:contract",
    ":test:integration",
)
