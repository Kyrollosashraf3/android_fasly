package org.fasly.project

import io.ktor.client.request.HttpRequestBuilder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import org.fasly.project.api.ApiClient
import org.fasly.project.api.ApiException

/* ======================================================================
 * Tolerant JSON helpers. The backend answers in snake_case with legacy
 * aliases here and there, so every read takes a list of candidate keys
 * and falls back to the next one.
 * ==================================================================== */

fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
fun JsonElement?.asArr(): JsonArray? = this as? JsonArray

fun JsonObject?.s(vararg keys: String): String = sOrNull(*keys).orEmpty()

fun JsonObject?.sOrNull(vararg keys: String): String? {
    val obj = this ?: return null
    for (key in keys) {
        val raw = obj[key] as? JsonPrimitive ?: continue
        if (raw is JsonNull) continue
        val text = raw.contentOrNull ?: continue
        if (text.isNotBlank() && text != "null") return text
    }
    return null
}

fun JsonObject?.n(vararg keys: String): Double? {
    val obj = this ?: return null
    for (key in keys) {
        val raw = obj[key] as? JsonPrimitive ?: continue
        raw.doubleOrNull?.let { return it }
        raw.contentOrNull?.toDoubleOrNull()?.let { return it }
    }
    return null
}

fun JsonObject?.i(vararg keys: String): Int = (n(*keys) ?: 0.0).toInt()

fun JsonObject?.b(vararg keys: String): Boolean {
    val obj = this ?: return false
    for (key in keys) {
        val raw = obj[key] as? JsonPrimitive ?: continue
        raw.booleanOrNull?.let { return it }
        val text = raw.contentOrNull?.lowercase()
        if (text == "true" || text == "1") return true
        if (text == "false" || text == "0") return false
    }
    return false
}

fun JsonObject?.o(vararg keys: String): JsonObject? {
    val obj = this ?: return null
    for (key in keys) (obj[key] as? JsonObject)?.let { return it }
    return null
}

fun JsonObject?.list(vararg keys: String): List<JsonObject> {
    val obj = this ?: return emptyList()
    for (key in keys) {
        val rows = (obj[key] as? JsonArray)?.objects()
        if (rows != null) return rows
    }
    return emptyList()
}

fun JsonElement?.objects(): List<JsonObject> =
    (this as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

fun JsonObject?.ids(vararg keys: String): List<String> {
    val obj = this ?: return emptyList()
    for (key in keys) {
        val arr = obj[key] as? JsonArray ?: continue
        return arr.mapNotNull { item -> (item as? JsonPrimitive)?.contentOrNull }
    }
    return emptyList()
}

/** Numeric JSON value for an id (null when blank / not numeric). */
fun jNum(value: String?): JsonElement {
    val text = value?.trim().orEmpty()
    return text.toLongOrNull()?.let { JsonPrimitive(it) } ?: JsonNull
}

fun jOptNum(value: String?): JsonElement {
    val text = value?.trim().orEmpty()
    return if (text.isEmpty()) JsonNull else (text.toLongOrNull()?.let { JsonPrimitive(it) } ?: JsonNull)
}

fun jBool(value: Boolean): JsonPrimitive = JsonPrimitive(value)
fun jStr(value: String?): JsonElement = if (value == null) JsonNull else JsonPrimitive(value)
fun jStrOpt(value: String?): JsonElement =
    if (value.isNullOrBlank()) JsonNull else JsonPrimitive(value.trim())

fun jsonObjectOf(vararg pairs: Pair<String, JsonElement?>): JsonObject =
    buildJsonObject {
        pairs.forEach { (key, value) -> if (value != null) put(key, value) }
    }

fun jsonArrayOf(items: List<JsonElement>): JsonArray = buildJsonArray { items.forEach { add(it) } }

/* ----------------------------------------------------------- API sugar */

private fun joinQuery(query: Map<String, String>): String = ""

suspend fun ApiClient.listOf(path: String, query: Map<String, String> = emptyMap()): List<JsonObject> {
    val clean = query.filterValues { it.isNotBlank() }
    val data = request("GET", path, clean).data
    return when (data) {
        is JsonArray -> data.objects()
        is JsonObject -> data.list("rows", "items", "data", "results").ifEmpty { listOf(data) }
        else -> emptyList()
    }
}

suspend fun ApiClient.objOf(path: String, query: Map<String, String> = emptyMap()): JsonObject? {
    val clean = query.filterValues { it.isNotBlank() }
    return request("GET", path, clean).data.asObj()
}

suspend fun ApiClient.mutate(
    method: String,
    path: String,
    body: JsonElement? = null,
    query: Map<String, String> = emptyMap()
): JsonElement? {
    val clean = query.filterValues { it.isNotBlank() }
    return request(method, path, clean, body).data
}

/** Downloads an Excel sheet through the API and opens the save/share sheet. */
suspend fun exportExcelToDevice(
    api: org.fasly.project.api.ApiClient,
    path: String,
    query: Map<String, String>,
    filename: String
): String? {
    return try {
        val bytes = api.downloadBytes(path, query)
        if (bytes.isEmpty()) return "الملف فاضي."
        val shown = shareBytesFile(filename, bytes, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        if (!shown) "تعذر فتح الملف." else null
    } catch (error: Throwable) {
        error.fsMessage("تعذر تصدير الملف.")
    }
}

/** Turns a backend error into a short Arabic line the user can read. */
fun Throwable.fsMessage(fallback: String = "حدث خطأ أثناء الاتصال بالخادم."): String {
    if (this is ApiException) {
        val detail = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(responseBody)
                .asObj()?.let { obj ->
                    obj.sOrNull("detail", "message")
                        ?: (obj["detail"] as? JsonArray)?.objects()?.firstOrNull()?.sOrNull("msg")
                }
        }.getOrNull()
        if (!detail.isNullOrBlank()) return detail
        return when (statusCode) {
            401, 403 -> "ليس لديك صلاحية لهذا الإجراء."
            404 -> "العنصر المطلوب غير موجود."
            else -> "خطأ من الخادم ($statusCode)."
        }
    }
    return message?.takeIf { it.isNotBlank() } ?: fallback
}

/* ------------------------------------------------------- display helpers */

/** First letters of a name, used inside avatars. */
fun initialsOf(name: String): String {
    val parts = name.trim().split(" ").filter { it.isNotBlank() }
    if (parts.isEmpty()) return "?"
    val first = parts.first().firstOrNull()?.toString().orEmpty()
    val second = parts.getOrNull(1)?.firstOrNull()?.toString().orEmpty()
    return (first + second).ifBlank { "?" }
}

fun formatNumber(value: Double?): String {
    val number = value ?: return "—"
    val rounded = kotlin.math.round(number)
    return if (kotlin.math.abs(number - rounded) < 0.001) rounded.toLong().toString() else number.toString()
}

fun formatNumber(value: Int): String = value.toString()

/** Simple phone normaliser for WhatsApp links and calls. */
fun phoneDigits(raw: String): String = raw.filter { it.isDigit() }

fun whatsappLink(phone: String): String {
    val digits = phoneDigits(phone)
    val withCountry = if (digits.startsWith("0")) "2$digits" else digits
    return "https://wa.me/$withCountry"
}
