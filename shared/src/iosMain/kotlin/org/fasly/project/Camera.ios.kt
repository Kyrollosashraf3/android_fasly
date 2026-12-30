package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Camera attendance is wired for Android first; iOS keeps a calm placeholder. */
@Composable
actual fun FaceScanCamera(
    modifier: Modifier,
    paused: Boolean,
    onFrame: (PickedImage) -> Unit,
    onError: (String) -> Unit
) {
    Box(
        modifier = modifier.background(Color(0xFF0C1528)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "حضور البصمة بالكاميرا متاح على أندرويد.",
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier.padding(24.dp)
        )
    }
}

@Composable
actual fun rememberCameraPhoto(
    onCaptured: (PickedImage) -> Unit,
    onError: (String) -> Unit
): () -> Unit {
    val latestError by rememberUpdatedState(onError)
    return remember { { latestError("تصوير الوجه بالكاميرا متاح على أندرويد.") } }
}
