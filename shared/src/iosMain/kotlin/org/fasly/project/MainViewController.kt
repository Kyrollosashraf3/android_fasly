package org.fasly.project

import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController(apiBaseUrl: String) = ComposeUIViewController {
    App(initialBaseUrl = apiBaseUrl)
}