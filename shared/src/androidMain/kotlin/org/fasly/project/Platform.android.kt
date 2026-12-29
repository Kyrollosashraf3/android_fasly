package org.fasly.project

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class AndroidPlatform : Platform {
    override val name: String = "Android ${Build.VERSION.SDK_INT}"
}

actual fun getPlatform(): Platform = AndroidPlatform()

actual fun createPlatformHttpClient(): HttpClient = HttpClient(OkHttp)

private const val TOKEN_PREFERENCES = "fasly_secure"
private const val TOKEN_KEY = "access_token"

private val tokenPreferences by lazy {
    val context = requireNotNull(AppContextHolder.context) {
        "Android context must be initialized before accessing secure token storage."
    }
    val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()
    EncryptedSharedPreferences.create(
        context,
        TOKEN_PREFERENCES,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
}

internal object AppContextHolder {
    var context: Context? = null
}

actual fun initializePlatform(context: Any?) {
    require(context is Context) { "Android context is required for secure token storage." }
    AppContextHolder.context = context.applicationContext
}

actual fun readStoredToken(): String? =
    AppContextHolder.context?.let { tokenPreferences.getString(TOKEN_KEY, null) }

actual fun storeToken(token: String) {
    tokenPreferences.edit().putString(TOKEN_KEY, token).apply()
}

actual fun clearStoredToken() {
    AppContextHolder.context?.let { tokenPreferences.edit().remove(TOKEN_KEY).apply() }
}

private fun isoFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

actual fun todayIso(): String = isoFormat().format(Date())

actual fun clockNow(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())

actual fun shareAppFile(): Boolean {
    val context = AppContextHolder.context ?: return false
    return try {
        val source = java.io.File(context.applicationInfo.sourceDir)
        val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
        val target = java.io.File(dir, "Fasly.apk")
        source.inputStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "حمّل تطبيق فصلي لمتابعة الخدمة.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val targets = listOf("com.whatsapp", "com.whatsapp.w4b")
        val sent = targets.any { pkg ->
            try {
                val direct = Intent(send).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(direct)
                true
            } catch (_: Exception) {
                false
            }
        }
        if (!sent) {
            val chooser = Intent.createChooser(send, "مشاركة التطبيق").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
        true
    } catch (_: Exception) {
        false
    }
}

actual fun lastFridayIso(): String {
    val calendar = Calendar.getInstance()
    val delta = (calendar.get(Calendar.DAY_OF_WEEK) - Calendar.FRIDAY + 7) % 7
    calendar.add(Calendar.DAY_OF_MONTH, -delta)
    return isoFormat().format(calendar.time)
}

private const val DRAFT_PREFERENCES = "fasly_drafts"

private fun draftPreferences() =
    AppContextHolder.context?.getSharedPreferences(DRAFT_PREFERENCES, Context.MODE_PRIVATE)

actual fun readDraftValue(key: String): String? = draftPreferences()?.getString(key, null)

actual fun writeDraftValue(key: String, value: String?) {
    val prefs = draftPreferences() ?: return
    if (value == null) prefs.edit().remove(key).apply()
    else prefs.edit().putString(key, value).apply()
}