package org.fasly.project

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.ktor.client.HttpClient

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
expect fun createPlatformHttpClient(): HttpClient
expect fun initializePlatform(context: Any?)
expect fun readStoredToken(): String?
expect fun storeToken(token: String)
expect fun clearStoredToken()

/** Today and last Friday as `YYYY-MM-DD` (the app records attendance on Fridays). */
expect fun todayIso(): String
expect fun lastFridayIso(): String
expect fun clockNow(): String

/** Share the app itself through WhatsApp (APK on Android, text on iOS). */
expect fun shareAppFile(): Boolean

/** Open a link, phone dialer or WhatsApp outside the app. */
expect fun openExternalUrl(url: String): Boolean

/** Save a downloaded file (Excel sheet) and open the system share/save sheet. */
expect fun shareBytesFile(filename: String, bytes: ByteArray, mime: String): Boolean

/** Intercepts the system back button (Android); no-op on other platforms. */
@Composable
expect fun HandleBack(enabled: Boolean, onBack: () -> Unit)

/** Ask for location permission if needed and return the device's last known coordinates. */
@Composable
expect fun rememberLocationFetcher(onResult: (Double?, Double?) -> Unit): () -> Unit

/** Local draft backup for unsaved sheets (key -> JSON text, null removes it). */
expect fun readDraftValue(key: String): String?
expect fun writeDraftValue(key: String, value: String?)

/** One image chosen from the device gallery, ready for a multipart upload. */
data class PickedImage(
    val name: String,
    val contentType: String,
    val bytes: ByteArray
)

/**
 * Returns a function that opens the device picker for multiple images.
 * The picked images go to [onPicked] in one batch.
 */
@Composable
expect fun rememberImagePicker(onPicked: (List<PickedImage>) -> Unit): () -> Unit

/**
 * Live rear-camera preview for face attendance. While [paused] is false the
 * platform sends one JPEG frame at a time to [onFrame] for matching.
 */
@Composable
expect fun FaceScanCamera(
    modifier: Modifier,
    paused: Boolean,
    onFrame: (PickedImage) -> Unit,
    onError: (String) -> Unit
)

/** Opens the device camera and returns the captured photo, or an error. */
@Composable
expect fun rememberCameraPhoto(
    onCaptured: (PickedImage) -> Unit,
    onError: (String) -> Unit
): () -> Unit
