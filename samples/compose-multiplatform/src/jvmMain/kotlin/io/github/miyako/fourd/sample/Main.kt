package io.github.miyako.fourd.sample

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "4D Employee Directory",
    ) {
        EmployeeDirectoryApp(
            baseUrl = System.getenv("FOURD_BASE_URL") ?: "http://127.0.0.1:19712",
        )
    }
}
