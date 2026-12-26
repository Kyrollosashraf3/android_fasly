package org.fasly.project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * iOS photo picking is not wired yet. The shared screen still works and shows
 * a no-op button until a PHPicker implementation is added on a Mac.
 */
@Composable
actual fun rememberImagePicker(onPicked: (List<PickedImage>) -> Unit): () -> Unit =
    remember { { } }
