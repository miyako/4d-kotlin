package io.github.miyako.fourd.sample

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Entry point for the iOS host app (Swift: `MainViewControllerKt.MainViewController()`). */
fun MainViewController(): UIViewController = ComposeUIViewController {
    EmployeeDirectoryApp(
        baseUrl = "http://127.0.0.1:19712",
    )
}
