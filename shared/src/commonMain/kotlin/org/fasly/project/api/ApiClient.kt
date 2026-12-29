package org.fasly.project.api

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import org.fasly.project.PickedImage
import org.fasly.project.clearStoredToken
import org.fasly.project.createPlatformHttpClient
import org.fasly.project.readStoredToken
import org.fasly.project.storeToken

class ApiException(
    val statusCode: Int,
    val responseBody: String
) : Exception(
    if (responseBody.isBlank()) "HTTP $statusCode" else "HTTP $statusCode: $responseBody"
)

data class ApiResponse(
    val statusCode: Int,
    val data: JsonElement?
)

interface TokenStore {
    fun read(): String?
    fun write(token: String)
    fun clear()
}

private object PlatformTokenStore : TokenStore {
    override fun read(): String? = readStoredToken()
    override fun write(token: String) = storeToken(token)
    override fun clear() = clearStoredToken()
}

class ApiClient(
    baseUrl: String,
    private val churchIdProvider: () -> String? = { null },
    private val assignmentIdProvider: () -> String? = { null },
    private val httpClient: HttpClient = createPlatformHttpClient(),
    private val tokenStore: TokenStore = PlatformTokenStore
) {
    var baseUrl: String = baseUrl.trim().trimEnd('/')

    var token: String? = tokenStore.read()
        private set

    fun updateToken(value: String) {
        tokenStore.write(value)
        token = value
    }

    fun logout() {
        tokenStore.clear()
        token = null
    }

    suspend fun request(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        authenticated: Boolean = true
    ): ApiResponse {
        val requestUrl = url(path, query, addChurchQuery = method.equals("GET", ignoreCase = true))
        return execute(requestUrl, method, authenticated) {
            if (body != null) {
                contentType(io.ktor.http.ContentType.Application.Json)
                setBody(Json.encodeToString(JsonElement.serializer(), body))
            }
        }
    }

    suspend fun login(phone: String, password: String): JsonElement? {
        val encoded = "username=${phone.encodeURLParameter()}&password=${password.encodeURLParameter()}"
        val response = execute(url("/auth/login", emptyMap(), addChurchQuery = false), "POST", authenticated = false) {
            contentType(io.ktor.http.ContentType.Application.FormUrlEncoded)
            setBody(encoded)
        }
        updateToken(extractAccessToken(response))
        return response.data
    }

    suspend fun signup(phone: String, password: String, passwordConfirm: String): JsonElement? {
        val response = request(
            method = "POST",
            path = "/auth/signup",
            authenticated = false,
            body = kotlinx.serialization.json.buildJsonObject {
                put("phone", JsonPrimitive(phone))
                put("password", JsonPrimitive(password))
                put("password_confirm", JsonPrimitive(passwordConfirm))
            }
        )
        updateToken(extractAccessToken(response))
        return response.data
    }

    /** Upload one or more files as multipart `files` (+ optional `note`). */
    suspend fun uploadFiles(
        path: String,
        files: List<PickedImage>,
        note: String? = null
    ): JsonElement? {
        if (baseUrl.isBlank()) {
            throw IllegalStateException("Server URL is required. Set FASLY_API_BASE_URL before building the app.")
        }
        val response = httpClient.request(url(path, emptyMap(), addChurchQuery = false)) {
            method = HttpMethod.Post
            header(HttpHeaders.Accept, "application/json")
            token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            churchIdProvider()?.takeIf(String::isNotBlank)?.let {
                header("X-Church-Id", it)
            }
            assignmentIdProvider()?.takeIf(String::isNotBlank)?.let {
                header("X-Assignment-Id", it)
            }
            setBody(MultiPartFormDataContent(formData {
                files.forEach { file ->
                    val safeName = file.name.replace("\"", "").ifBlank { "image.jpg" }
                    append(
                        key = "files",
                        value = file.bytes,
                        headers = Headers.build {
                            append(HttpHeaders.ContentType, file.contentType)
                            append(HttpHeaders.ContentDisposition, "filename=\"$safeName\"")
                        }
                    )
                }
                if (!note.isNullOrBlank()) append("note", note)
            }))
        }
        val responseText = response.bodyAsText()
        if (response.status.value == 401) logout()
        if (response.status.value !in 200..299) {
            throw ApiException(response.status.value, responseText)
        }
        if (response.status.value == 204 || responseText.isBlank()) return null
        return try {
            Json.parseToJsonElement(responseText)
        } catch (_: SerializationException) {
            JsonPrimitive(responseText)
        }
    }

    /** Upload one file under a custom multipart field name (face API uses `file`). */
    suspend fun uploadField(path: String, field: String, file: PickedImage): JsonElement? {
        if (baseUrl.isBlank()) {
            throw IllegalStateException("Server URL is required. Set FASLY_API_BASE_URL before building the app.")
        }
        val response = httpClient.request(url(path, emptyMap(), addChurchQuery = false)) {
            method = HttpMethod.Post
            header(HttpHeaders.Accept, "application/json")
            token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            churchIdProvider()?.takeIf(String::isNotBlank)?.let {
                header("X-Church-Id", it)
            }
            assignmentIdProvider()?.takeIf(String::isNotBlank)?.let {
                header("X-Assignment-Id", it)
            }
            setBody(MultiPartFormDataContent(formData {
                val safeName = file.name.replace("\"", "").ifBlank { "image.jpg" }
                append(
                    key = field,
                    value = file.bytes,
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, file.contentType)
                        append(HttpHeaders.ContentDisposition, "filename=\"$safeName\"")
                    }
                )
            }))
        }
        val responseText = response.bodyAsText()
        if (response.status.value == 401) logout()
        if (response.status.value !in 200..299) {
            throw ApiException(response.status.value, responseText)
        }
        if (response.status.value == 204 || responseText.isBlank()) return null
        return try {
            Json.parseToJsonElement(responseText)
        } catch (_: SerializationException) {
            JsonPrimitive(responseText)
        }
    }

    /** Download a stored file (person photo) through the authenticated API. */
    suspend fun downloadBytes(path: String, query: Map<String, String> = emptyMap()): ByteArray {
        if (baseUrl.isBlank()) {
            throw IllegalStateException("Server URL is required. Set FASLY_API_BASE_URL before building the app.")
        }
        val clean = query.filterValues { it.isNotBlank() }
        val response = httpClient.request(url(path, clean, addChurchQuery = true)) {
            method = HttpMethod.Get
            token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            churchIdProvider()?.takeIf(String::isNotBlank)?.let {
                header("X-Church-Id", it)
            }
            assignmentIdProvider()?.takeIf(String::isNotBlank)?.let {
                header("X-Assignment-Id", it)
            }
        }
        if (response.status.value !in 200..299) {
            val text = response.bodyAsText()
            if (response.status.value == 401) logout()
            throw ApiException(response.status.value, text)
        }
        return response.bodyAsBytes()
    }

    private suspend fun execute(
        requestUrl: String,
        method: String,
        authenticated: Boolean,
        configure: HttpRequestBuilder.() -> Unit
    ): ApiResponse {
        if (baseUrl.isBlank()) {
            throw IllegalStateException("Server URL is required. Set FASLY_API_BASE_URL before building the app.")
        }

        val response = httpClient.request(requestUrl) {
            this.method = HttpMethod.parse(method)
            header(HttpHeaders.Accept, "application/json")
            header(HttpHeaders.ContentType, "application/json")
            if (authenticated) {
                token?.let { header(HttpHeaders.Authorization, "Bearer $it") }
                churchIdProvider()?.takeIf(String::isNotBlank)?.let {
                    header("X-Church-Id", it)
                }
                assignmentIdProvider()?.takeIf(String::isNotBlank)?.let {
                    header("X-Assignment-Id", it)
                }
            }

            configure()
        }

        val responseText = response.bodyAsText()
        if (response.status.value == 401) {
            logout()
        }
        if (response.status.value !in 200..299) {
            throw ApiException(response.status.value, responseText)
        }
        if (response.status.value == 204 || responseText.isBlank()) {
            return ApiResponse(response.status.value, null)
        }

        val parsed = try {
            Json.parseToJsonElement(responseText)
        } catch (_: SerializationException) {
            JsonPrimitive(responseText)
        }
        return ApiResponse(response.status.value, parsed)
    }

    private fun url(path: String, query: Map<String, String>, addChurchQuery: Boolean): String {
        val normalizedPath = if (path.startsWith('/')) path else "/$path"
        val params = query.toMutableMap()
        if (addChurchQuery && params["church_id"].isNullOrBlank()) {
            churchIdProvider()?.takeIf(String::isNotBlank)?.let { params["church_id"] = it }
        }
        if (addChurchQuery && params["assignment_id"].isNullOrBlank()) {
            assignmentIdProvider()?.takeIf(String::isNotBlank)?.let { params["assignment_id"] = it }
        }
        val queryString = params.entries.joinToString("&") { (key, value) ->
            "${key.encodeURLParameter()}=${value.encodeURLParameter()}"
        }
        return "$baseUrl$normalizedPath" + if (queryString.isEmpty()) "" else "?$queryString"
    }
}

private fun extractAccessToken(response: ApiResponse): String {
    val accessToken = (response.data as? JsonObject)
        ?.get("access_token")
        ?.let { it as? JsonPrimitive }
        ?.content
        ?.takeIf(String::isNotBlank)
    return accessToken
        ?: throw ApiException(response.statusCode, "The response did not contain access_token.")
}
