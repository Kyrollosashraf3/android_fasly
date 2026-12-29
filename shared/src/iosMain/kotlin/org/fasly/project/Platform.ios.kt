@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.fasly.project

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.CFTypeRefVar
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitWeekday
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIApplication
import platform.UIKit.UIActivityViewController
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecSuccess
import platform.Security.errSecItemNotFound
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

class IOSPlatform: Platform {
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion
}

actual fun getPlatform(): Platform = IOSPlatform()

actual fun createPlatformHttpClient(): HttpClient = HttpClient(Darwin)

actual fun initializePlatform(context: Any?) = Unit

private const val TOKEN_SERVICE = "org.fasly.project"
private const val TOKEN_ACCOUNT = "access_token"

private fun tokenQuery(): Map<Any?, Any?> = mapOf(
    kSecClass to kSecClassGenericPassword,
    kSecAttrService to TOKEN_SERVICE,
    kSecAttrAccount to TOKEN_ACCOUNT
)

actual fun readStoredToken(): String? = memScoped {
    val query = tokenQuery() + mapOf(
        kSecReturnData to kCFBooleanTrue,
        kSecMatchLimit to kSecMatchLimitOne
    )
    val result = alloc<CFTypeRefVar>()
    val status = SecItemCopyMatching(query as CFDictionaryRef, result.ptr)
    if (status == errSecItemNotFound) return null
    check(status == errSecSuccess) { "Keychain read failed with status $status." }
    val data = result.value as? NSData ?: return null
    NSString.create(data = data, encoding = NSUTF8StringEncoding) as? String
}

actual fun storeToken(token: String) {
    val query = tokenQuery()
    val bytes = token.encodeToByteArray()
    memScoped {
        val buffer = allocArray<ByteVar>(bytes.size)
        bytes.forEachIndexed { index, byte -> buffer[index] = byte }
        val data = NSData.create(buffer, bytes.size.toULong())
        val attributes = mapOf(
            kSecValueData to data,
            kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        )
        val status = SecItemUpdate(query as CFDictionaryRef, attributes as CFDictionaryRef)
        if (status == errSecItemNotFound) {
            val newItem = query + attributes
            val addStatus = SecItemAdd(newItem as CFDictionaryRef, null)
            check(addStatus == errSecSuccess) { "Keychain write failed with status $addStatus." }
        } else {
            check(status == errSecSuccess) { "Keychain update failed with status $status." }
        }
    }
}

actual fun clearStoredToken() {
    val status = SecItemDelete(tokenQuery() as CFDictionaryRef)
    check(status == errSecSuccess || status == errSecItemNotFound) {
        "Keychain delete failed with status $status."
    }
}

private fun dateFormatter(pattern: String): NSDateFormatter = NSDateFormatter().apply {
    dateFormat = pattern
    locale = NSLocale(localeIdentifier = "en_US_POSIX")
}

actual fun todayIso(): String = dateFormatter("yyyy-MM-dd").stringFromDate(NSDate())

actual fun clockNow(): String = dateFormatter("HH:mm").stringFromDate(NSDate())

actual fun shareAppFile(): Boolean {
    val root = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return false
    val controller = UIActivityViewController(
        activityItems = listOf("حمّل تطبيق فصلي لمتابعة الخدمة."),
        applicationActivities = null
    )
    root.presentViewController(controller, animated = true, completion = null)
    return true
}

@Composable
actual fun HandleBack(enabled: Boolean, onBack: () -> Unit) {
    // iOS has no system back button; navigation is handled by the top bar.
}

actual fun shareBytesFile(filename: String, bytes: ByteArray, mime: String): Boolean = false

actual fun openExternalUrl(url: String): Boolean {
    val nsUrl = NSURL.URLWithString(url) ?: return false
    val app = UIApplication.sharedApplication
    if (!app.canOpenURL(nsUrl)) return false
    app.openURL(nsUrl, options = emptyMap<Any?, Any>(), completionHandler = null)
    return true
}

@Composable
actual fun rememberLocationFetcher(onResult: (Double?, Double?) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onResult)
    return remember { { callback(null, null) } }
}

actual fun lastFridayIso(): String {
    val calendar = NSCalendar.currentCalendar
    val units = NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitWeekday
    val weekday = calendar.components(units, fromDate = NSDate()).weekday.toInt()
    val delta = (weekday - 6 + 7) % 7
    val friday = NSDate().dateByAddingTimeInterval(-delta * 86400.0)
    return dateFormatter("yyyy-MM-dd").stringFromDate(friday)
}

actual fun readDraftValue(key: String): String? =
    NSUserDefaults.standardUserDefaults.stringForKey("fasly_draft_$key")

actual fun writeDraftValue(key: String, value: String?) {
    val defaults = NSUserDefaults.standardUserDefaults
    if (value == null) defaults.removeObjectForKey("fasly_draft_$key")
    else defaults.setObject(value, forKey = "fasly_draft_$key")
}