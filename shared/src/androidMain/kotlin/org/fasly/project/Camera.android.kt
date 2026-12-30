package org.fasly.project

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors

/* ------------------------------------------------------------------ scan */

@Composable
actual fun FaceScanCamera(
    modifier: Modifier,
    paused: Boolean,
    onFrame: (PickedImage) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestPaused by rememberUpdatedState(paused)
    val latestOnFrame by rememberUpdatedState(onFrame)
    val latestOnError by rememberUpdatedState(onError)

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        granted = ok
        if (!ok) latestOnError("محتاج إذن الكاميرا عشان تسجّل الحضور بالبصمة.")
    }
    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    if (!granted) {
        Box(
            modifier = modifier.background(Color(0xFF0C1528)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "محتاج إذن الكاميرا عشان تسجّل الحضور بالبصمة.",
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier.padding(24.dp)
            )
        }
        return
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner, granted) {
        val executor = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        var provider: ProcessCameraProvider? = null
        var analysis: ImageAnalysis? = null
        var lastFrameAt = 0L
        val future = ProcessCameraProvider.getInstance(context)

        val bindListener = Runnable {
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analyzer = ImageAnalysis.Analyzer { proxy ->
                    val now = SystemClock.elapsedRealtime()
                    if (latestPaused) {
                        proxy.close()
                        return@Analyzer
                    }
                    if (now - lastFrameAt < FRAME_INTERVAL_MS) {
                        proxy.close()
                        return@Analyzer
                    }
                    lastFrameAt = now
                    try {
                        val bitmap = proxy.toBitmap()
                        val rotation = proxy.imageInfo.rotationDegrees
                        val upright = if (rotation != 0) {
                            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                        } else {
                            bitmap
                        }
                        val bytes = compressBitmap(upright, maxSide = 960, quality = 78)
                        main.post {
                            latestOnFrame(
                                PickedImage(
                                    name = "face_${System.currentTimeMillis()}.jpg",
                                    contentType = "image/jpeg",
                                    bytes = bytes
                                )
                            )
                        }
                    } catch (_: Exception) {
                        // One bad frame does not stop the camera.
                    } finally {
                        proxy.close()
                    }
                }
                analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(executor, analyzer) }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            } catch (_: Exception) {
                main.post { latestOnError("تعذر تشغيل الكاميرا الخلفية.") }
            }
        }
        future.addListener(bindListener, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { analysis?.clearAnalyzer() }
            runCatching { provider?.unbindAll() }
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

private const val FRAME_INTERVAL_MS = 1100L

/* ------------------------------------------------------------ single shot */

@Composable
actual fun rememberCameraPhoto(
    onCaptured: (PickedImage) -> Unit,
    onError: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val latestCaptured by rememberUpdatedState(onCaptured)
    val latestError by rememberUpdatedState(onError)
    var targetFile by remember { mutableStateOf<File?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val file = targetFile
        targetFile = null
        if (!ok || file == null) return@rememberLauncherForActivityResult
        try {
            val bytes = if (file.exists() && file.length() > 0) decodeCameraPhoto(file) else null
            if (bytes != null && bytes.isNotEmpty()) {
                latestCaptured(
                    PickedImage(
                        name = "face_${System.currentTimeMillis()}.jpg",
                        contentType = "image/jpeg",
                        bytes = bytes
                    )
                )
            } else {
                latestError("الصورة لم تُحفظ. جرّب تاني.")
            }
        } catch (_: Exception) {
            latestError("تعذر قراءة الصورة.")
        } finally {
            runCatching { file.delete() }
        }
    }

    return remember(launcher) {
        {
            try {
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                val file = File(dir, "face_capture_${System.currentTimeMillis()}.jpg")
                val uri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                targetFile = file
                launcher.launch(uri)
            } catch (_: Exception) {
                latestError("تعذر فتح الكاميرا.")
            }
        }
    }
}

/* ------------------------------------------------------------ image utils */

private fun compressBitmap(bitmap: Bitmap, maxSide: Int, quality: Int): ByteArray {
    val largest = maxOf(bitmap.width, bitmap.height)
    val scaled = if (largest > maxSide) {
        val ratio = maxSide.toFloat() / largest
        Bitmap.createScaledBitmap(
            bitmap,
            maxOf(1, (bitmap.width * ratio).toInt()),
            maxOf(1, (bitmap.height * ratio).toInt()),
            true
        )
    } else {
        bitmap
    }
    val stream = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
    return stream.toByteArray()
}

/** Decode a camera photo, fix its EXIF rotation and shrink it for upload. */
private fun decodeCameraPhoto(file: File): ByteArray? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        val upright = if (!matrix.isIdentity) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        } else {
            decoded
        }
        compressBitmap(upright, maxSide = 1280, quality = 85)
    } catch (_: Exception) {
        null
    }
}
