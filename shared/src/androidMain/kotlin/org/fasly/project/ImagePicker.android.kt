package org.fasly.project

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberImagePicker(onPicked: (List<PickedImage>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentCallback by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val picked = uris.mapNotNull { uri -> readPickedImage(context, uri) }
        if (picked.isNotEmpty()) currentCallback(picked)
    }
    return remember(launcher) { { launcher.launch("image/*") } }
}

private fun readPickedImage(context: Context, uri: Uri): PickedImage? = try {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    if (bytes == null || bytes.isEmpty()) null
    else PickedImage(
        name = displayName(context, uri),
        contentType = context.contentResolver.getType(uri) ?: "image/jpeg",
        bytes = bytes
    )
} catch (_: Exception) {
    null
}

private fun displayName(context: Context, uri: Uri): String {
    context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)
                if (!name.isNullOrBlank()) return name
            }
        }
    return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "image.jpg" } ?: "image.jpg"
}
