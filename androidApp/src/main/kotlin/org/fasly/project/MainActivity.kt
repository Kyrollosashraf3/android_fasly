package org.fasly.project

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import org.fasly.project.initializePlatform

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        initializePlatform(applicationContext)

        setContent {
            App(initialBaseUrl = BuildConfig.API_BASE_URL)
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App(initialBaseUrl = BuildConfig.API_BASE_URL)
}