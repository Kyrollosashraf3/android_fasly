package org.fasly.project.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.fasly.project.api.ApiClient
import org.fasly.project.auth.primitiveContent

/**
 * One person + assignment row the way the screens think of "boys" and
 * "servants": the id every request uses is the assignment id.
 */
data class DirectoryRow(
    val assignmentId: String,
    val personId: String,
    val roleKey: String,
    val classId: String?,
    val className: String,
    val isActive: Boolean,
    val fullName: String,
    val gender: String,
    val phone: String,
    val phone2: String,
    val zone: String,
    val birthDate: String,
    val note: String,
    val issueFlag: Boolean,
    val latitude: Double? = null,
    val longitude: Double? = null
)

val SEED_ROLE_NAMES = mapOf(
    "1" to "user",
    "2" to "teacher",
    "3" to "admin",
    "4" to "general_admin",
    "5" to "abona",
    "6" to "super_admin",
    "7" to "assistant",
    "8" to "inventory_assistant"
)

fun canonicalRole(raw: String?): String {
    val key = raw?.trim()?.lowercase().orEmpty()
    return when (key) {
        "boy" -> "user"
        "assest" -> "assistant"
        "inventory" -> "inventory_assistant"
        else -> key
    }
}

/** `/roles` -> { id -> canonical role key }. Falls back to the seed order. */
fun roleNamesFrom(roles: JsonElement?): Map<String, String> {
    val map = SEED_ROLE_NAMES.toMutableMap()
    (roles as? JsonArray)?.forEach { item ->
        val row = item as? JsonObject ?: return@forEach
        val id = row["id"].primitiveContent() ?: return@forEach
        val name = row["name"].primitiveContent() ?: return@forEach
        map[id] = canonicalRole(name)
    }
    return map
}

fun buildDirectory(
    persons: JsonElement?,
    assignments: JsonElement?,
    roles: JsonElement?,
    classes: List<Pair<String, String>> = emptyList()
): List<DirectoryRow> {
    val roleNames = roleNamesFrom(roles)
    val classNames = classes.toMap()
    val personById = mutableMapOf<String, JsonObject>()
    (persons as? JsonArray)?.forEach { item ->
        val row = item as? JsonObject ?: return@forEach
        val id = row["id"].primitiveContent() ?: return@forEach
        personById[id] = row
    }
    val rows = mutableListOf<DirectoryRow>()
    (assignments as? JsonArray)?.forEach { item ->
        val row = item as? JsonObject ?: return@forEach
        val assignmentId = row["id"].primitiveContent() ?: return@forEach
        val personId = row["person_id"].primitiveContent() ?: return@forEach
        val person = personById[personId] ?: return@forEach
        val roleId = row["role_id"].primitiveContent().orEmpty()
        val classId = row["class_id"].primitiveContent()
        rows.add(
            DirectoryRow(
                assignmentId = assignmentId,
                personId = personId,
                roleKey = roleNames[roleId] ?: "",
                classId = classId,
                className = classId?.let { classNames[it] }.orEmpty(),
                isActive = (row["is_active"] as? JsonPrimitive)?.booleanOrNull ?: true,
                fullName = person["full_name"].primitiveContent().orEmpty(),
                gender = person["gender"].primitiveContent().orEmpty(),
                phone = person["phone"].primitiveContent().orEmpty(),
                phone2 = person["phone_2"].primitiveContent().orEmpty(),
                zone = person["zone"].primitiveContent().orEmpty(),
                birthDate = person["birth_date"].primitiveContent().orEmpty(),
                note = person["note"].primitiveContent().orEmpty(),
                issueFlag = (person["issue_flag"] as? JsonPrimitive)?.booleanOrNull ?: false,
                latitude = person["latitude"].primitiveContent()?.toDoubleOrNull(),
                longitude = person["longitude"].primitiveContent()?.toDoubleOrNull()
            )
        )
    }
    return rows
}

/** Loads persons + assignments + roles and joins them into directory rows. */
suspend fun loadDirectory(
    api: ApiClient,
    classes: List<Pair<String, String>> = emptyList()
): List<DirectoryRow> {
    val persons = api.request("GET", "/persons").data
    val assignments = api.request("GET", "/user-assignments").data
    val roles = runCatching { api.request("GET", "/roles").data }.getOrNull()
    return buildDirectory(persons, assignments, roles, classes)
}

/** Active boys (role USER) of one class, sorted by name. */
fun List<DirectoryRow>.boysOf(classId: String?): List<DirectoryRow> =
    filter { it.isActive && it.roleKey == "user" && (classId == null || it.classId == classId) }
        .sortedBy { it.fullName }

/** Active servants (TEACHER / ADMIN assignments) of one class. */
fun List<DirectoryRow>.servantsOf(classId: String?): List<DirectoryRow> =
    filter {
        it.isActive && it.roleKey in setOf("teacher", "admin") &&
            (classId == null || it.classId == classId)
    }.sortedBy { it.fullName }

fun JsonElement?.asObject(): JsonObject? = this as? JsonObject
fun JsonElement?.asArray(): JsonArray? = this as? JsonArray
fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
