package org.fasly.project.auth

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.fasly.project.api.ApiResource
import org.fasly.project.api.ApiRoute

enum class AppRole {
    USER,
    TEACHER,
    ADMIN,
    GENERAL_ADMIN,
    ABONA,
    SUPER_ADMIN,
    ASSISTANT,
    INVENTORY_ASSISTANT,
    UNKNOWN
}

/** Canonical role keys used by the React app and the backend assignment roles. */
val ROLE_LABELS = mapOf(
    "super_admin" to "أدمن عام",
    "general_admin" to "أمين مرحلة",
    "abona" to "أبونا الكنيسة",
    "admin" to "أمين فصل",
    "teacher" to "خادم",
    "user" to "ولد",
    "assistant" to "سكرتارية",
    "inventory_assistant" to "خادم وسائل الإيضاح"
)

/** Maps the API spellings (`BOY`, `ASSEST`, ...) onto one lowercase key. */
fun canonicalRoleKey(name: String?): String {
    val key = name?.trim()?.lowercase().orEmpty()
    return when (key) {
        "boy" -> "user"
        "assest" -> "assistant"
        "inventory" -> "inventory_assistant"
        else -> key
    }
}

fun roleFromKey(key: String): AppRole = when (canonicalRoleKey(key)) {
    "user" -> AppRole.USER
    "teacher" -> AppRole.TEACHER
    "admin" -> AppRole.ADMIN
    "general_admin" -> AppRole.GENERAL_ADMIN
    "abona" -> AppRole.ABONA
    "super_admin" -> AppRole.SUPER_ADMIN
    "assistant" -> AppRole.ASSISTANT
    "inventory_assistant" -> AppRole.INVENTORY_ASSISTANT
    else -> AppRole.UNKNOWN
}

data class UserAssignmentOption(
    val assignmentId: String,
    val personId: String?,
    val roleId: String?,
    val roleKey: String,
    val classId: String?,
    val className: String?,
    val isActive: Boolean
)

data class AccountProfile(
    val role: AppRole,
    val roleKey: String,
    val id: String?,
    val personId: String?,
    val displayName: String?,
    val phone: String?,
    val teacherId: String?,
    val boyId: String?,
    val churchId: String?,
    val managedClassIds: Set<String>,
    val accessibleClassIds: Set<String>,
    val availableRoles: List<String>,
    val assignments: List<UserAssignmentOption>,
    val activeAssignmentId: String? = null,
    val subscription: JsonObject? = null
) {
    /** The picked assignment, else the one matching the login's own role, else the first. */
    val activeAssignment: UserAssignmentOption?
        get() = activeAssignmentId?.let { id -> assignments.firstOrNull { it.assignmentId == id } }
            ?: assignments.firstOrNull { it.roleKey == roleKey }
            ?: assignments.firstOrNull()

    /** Copy of the profile acting as the given assignment (role + class scope). */
    fun withActiveAssignment(id: String?): AccountProfile {
        if (id == null) return this
        val next = assignments.firstOrNull { it.assignmentId == id } ?: return this
        return copy(
            role = roleFromKey(next.roleKey),
            roleKey = next.roleKey,
            activeAssignmentId = next.assignmentId,
            accessibleClassIds = if (next.classId != null) setOf(next.classId) else accessibleClassIds
        )
    }

    /** The servant assignment this login belongs to (needed by follow-ups). */
    val teacherAssignmentId: String?
        get() = activeAssignment?.takeIf { it.roleKey in VISITOR_ROLE_KEYS }?.assignmentId
            ?: assignments.firstOrNull { it.roleKey in VISITOR_ROLE_KEYS }?.assignmentId
}

data class ClassOption(
    val id: String,
    val name: String,
    val academicYear: String?,
    val churchId: String?,
    val rawId: JsonPrimitive
)

data class SignupCheck(
    val exists: Boolean,
    val needsSignup: Boolean,
    val displayName: String?
) {
    val canSignup: Boolean
        get() = exists && needsSignup

    fun message(): String = when {
        canSignup -> displayName?.let { "أهلاً $it، يمكنك إنشاء كلمة مرور." }
            ?: "الرقم مسجل ويمكنك إنشاء كلمة مرور."
        !exists -> "رقم الهاتف غير مسجل في الخدمة. تواصل مع المسؤول لإضافته أولاً."
        else -> "لديك حساب بالفعل. سجّل الدخول بدلاً من إنشاء حساب جديد."
    }
}

fun JsonElement?.toSignupCheck(): SignupCheck {
    val result = this as? JsonObject
        ?: throw IllegalStateException("استجابة فحص التسجيل غير صالحة.")
    val exists = (result["exists"] as? JsonPrimitive)?.booleanOrNull
        ?: throw IllegalStateException("استجابة فحص التسجيل لا تحتوي على exists صالح.")
    val needsSignup = (result["needs_signup"] as? JsonPrimitive)?.booleanOrNull
        ?: throw IllegalStateException("استجابة فحص التسجيل لا تحتوي على needs_signup صالح.")
    return SignupCheck(
        exists = exists,
        needsSignup = needsSignup,
        displayName = result["display_name"].primitiveContent()
    )
}

private fun JsonElement?.toStringSet(): Set<String> =
    (this as? JsonArray)?.mapNotNull { it.primitiveContent() }?.toSet().orEmpty()

fun JsonElement?.toAccountProfile(): AccountProfile? {
    val user = this as? JsonObject ?: return null
    val roleKey = canonicalRoleKey(user["role"].primitiveContent())
    val assignments = (user["assignments"] as? JsonArray)
        ?.mapNotNull { item ->
            val row = item as? JsonObject ?: return@mapNotNull null
            val id = row["id"].primitiveContent() ?: return@mapNotNull null
            UserAssignmentOption(
                assignmentId = id,
                personId = row["person_id"].primitiveContent(),
                roleId = row["role_id"].primitiveContent(),
                roleKey = canonicalRoleKey(row["role_name"].primitiveContent()),
                classId = row["class_id"].primitiveContent(),
                className = row["class_name"].primitiveContent(),
                isActive = (row["is_active"] as? JsonPrimitive)?.booleanOrNull ?: true
            )
        }
        .orEmpty()
    val managed = user["managed_class_ids"].toStringSet()
    val accessible = user["accessible_class_ids"].toStringSet()
        .ifEmpty { assignments.mapNotNull { it.classId }.toSet() }
    val availableRoles = (user["available_roles"] as? JsonArray)
        ?.mapNotNull { it.primitiveContent() }
        ?.map(::canonicalRoleKey)
        .orEmpty()
    return AccountProfile(
        role = roleFromKey(roleKey),
        roleKey = roleKey,
        id = user["id"].primitiveContent(),
        personId = user["person_id"].primitiveContent(),
        displayName = user["display_name"].primitiveContent(),
        phone = user["phone"].primitiveContent(),
        teacherId = user["teacher_id"].primitiveContent(),
        boyId = user["boy_id"].primitiveContent(),
        churchId = user["church_id"].primitiveContent(),
        managedClassIds = managed,
        accessibleClassIds = accessible,
        availableRoles = availableRoles,
        assignments = assignments,
        subscription = user["subscription"] as? JsonObject
    )
}

fun JsonElement?.toClassOptions(): List<ClassOption> {
    val rows = this as? JsonArray
        ?: throw IllegalStateException("استجابة /classes ليست قائمة JSON متوقعة.")
    return rows.mapIndexed { index, item ->
        val row = item as? JsonObject
            ?: throw IllegalStateException("بيانات الفصل رقم ${index + 1} غير صالحة.")
        val rawId = row["id"] as? JsonPrimitive
            ?: throw IllegalStateException("معرّف الفصل غير موجود في استجابة /classes.")
        val id = rawId.contentOrNull
            ?: throw IllegalStateException("معرّف الفصل غير صالح في استجابة /classes.")
        val name = row["name"].primitiveContent()
            ?: throw IllegalStateException("اسم الفصل غير موجود في استجابة /classes.")
        ClassOption(
            id = id,
            name = name,
            academicYear = row["academic_year"].primitiveContent(),
            churchId = row["church_id"].primitiveContent(),
            rawId = rawId
        )
    }
}

/** Which classes this login may open. */
fun scopedClasses(profile: AccountProfile, classes: List<ClassOption>): List<ClassOption> =
    when (profile.roleKey) {
        "general_admin" -> {
            val allowed = profile.managedClassIds.ifEmpty { profile.accessibleClassIds }
            classes.filter { it.id in allowed }
        }
        "super_admin", "abona", "assistant", "inventory_assistant" -> classes
        "admin", "teacher", "user" -> {
            val assignmentClass = profile.activeAssignment?.classId
            if (!assignmentClass.isNullOrBlank()) {
                classes.filter { it.id == assignmentClass }
            } else {
                val allowed = profile.accessibleClassIds
                if (allowed.isEmpty()) classes else classes.filter { it.id in allowed }
            }
        }
        else -> emptyList()
    }

/* ----------------------------------------------------------- capabilities */

private val MANAGER_KEYS = setOf("admin", "general_admin", "abona", "super_admin")
private val VISITOR_ROLE_KEYS = setOf("teacher", "admin", "general_admin", "super_admin")
private val FOCUSED_KEYS = setOf("assistant", "inventory_assistant")
private val CLASS_KEEPER_KEYS = setOf("admin", "abona", "super_admin")
private val VISIT_STAFF_KEYS = setOf("abona", "assistant", "super_admin")

private fun AccountProfile.isManager(): Boolean = roleKey in MANAGER_KEYS
private fun AccountProfile.isStaffWork(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey !in FOCUSED_KEYS && roleKey != "abona"

fun AccountProfile.canWriteDirectory(): Boolean = isManager()

/**
 * A person photo may be deleted by whoever uploaded it, or by the class
 * servant, amin, abona or super admin — same rule as the backend.
 */
fun AccountProfile.canDeletePersonImage(uploaderId: String?): Boolean =
    canWriteDirectory() ||
        canWriteBoys() ||
        (uploaderId != null && id != null && uploaderId == id)
fun AccountProfile.canWriteBoys(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && isStaffWork()
fun AccountProfile.canManageClasses(): Boolean = roleKey in CLASS_KEEPER_KEYS
fun AccountProfile.canWriteAttendance(): Boolean = canWriteBoys()
fun AccountProfile.canWriteFollowUp(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && (isStaffWork() || roleKey == "abona")
fun AccountProfile.canWriteChecks(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && isStaffWork()
fun AccountProfile.canSeeChecks(): Boolean = canWriteChecks()
fun AccountProfile.canWriteGroups(): Boolean = isManager() && isStaffWork()
fun AccountProfile.canSeeServants(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey !in FOCUSED_KEYS
fun AccountProfile.canSeeGroups(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && isStaffWork()
fun AccountProfile.canSeeTeams(): Boolean = canSeeGroups()
fun AccountProfile.canWriteTeams(): Boolean = isManager() && isStaffWork()
fun AccountProfile.canSeeBoysDashboard(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey !in FOCUSED_KEYS
fun AccountProfile.canSeeTeachersDashboard(): Boolean = isManager() && isStaffWork()
fun AccountProfile.canSeeFollowUpPerformance(): Boolean = canSeeBoysDashboard()
fun AccountProfile.canSeeDashboards(): Boolean = isManager() && isStaffWork()
fun AccountProfile.canSeeBirthdays(): Boolean = canSeeBoysDashboard()
fun AccountProfile.canManageAccounts(): Boolean = isManager()
fun AccountProfile.canSeeTrips(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey !in FOCUSED_KEYS
fun AccountProfile.canManageTrips(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && isStaffWork()
fun AccountProfile.canManageServantTrips(): Boolean = isManager() && isStaffWork()
fun AccountProfile.canSeeTasks(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey !in FOCUSED_KEYS
fun AccountProfile.canManageTasks(): Boolean = isManager() && isStaffWork()
fun AccountProfile.canWriteRecitations(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && isStaffWork()
fun AccountProfile.canSeeTokens(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey !in FOCUSED_KEYS
fun AccountProfile.canWriteTokens(): Boolean = canWriteRecitations()
fun AccountProfile.canSetTokenBudget(): Boolean =
    roleKey in setOf("general_admin", "abona", "super_admin")
fun AccountProfile.canSendNotifications(): Boolean = isManager() && isStaffWork()
fun AccountProfile.canManageVisitSlots(): Boolean = roleKey in VISIT_STAFF_KEYS
fun AccountProfile.canRespondVisitRequests(): Boolean = roleKey in VISIT_STAFF_KEYS
fun AccountProfile.canRecordVisits(): Boolean = roleKey == "abona"
fun AccountProfile.canSeeVisitOverview(): Boolean = roleKey in VISIT_STAFF_KEYS
fun AccountProfile.canSeeInventory(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey != "abona" && roleKey != "assistant"
fun AccountProfile.canRequestInventory(): Boolean = canSeeInventory()
fun AccountProfile.canManageInventory(): Boolean =
    roleKey in setOf("inventory_assistant", "super_admin")
fun AccountProfile.canSeeLessons(): Boolean =
    roleKey in setOf("general_admin", "super_admin", "abona")
fun AccountProfile.canWriteLessons(): Boolean = roleKey in setOf("general_admin", "super_admin")
fun AccountProfile.canSeePlan(): Boolean =
    roleKey in setOf("admin", "general_admin", "super_admin", "abona")
fun AccountProfile.canWritePlan(): Boolean =
    roleKey in setOf("admin", "general_admin", "super_admin")
fun AccountProfile.canSeeMyMissions(): Boolean =
    roleKey.isNotEmpty() && roleKey != "user" && roleKey !in FOCUSED_KEYS
fun AccountProfile.canWriteReferences(): Boolean =
    roleKey in setOf("admin", "general_admin", "super_admin")
fun AccountProfile.canRunPromotions(): Boolean =
    roleKey in setOf("abona", "general_admin", "super_admin")

/** Whether the resource may appear in the menu at all. */
fun canViewResource(account: AccountProfile, resource: ApiResource): Boolean {
    val role = account.roleKey
    if (role.isEmpty()) return false
    return when (resource.key) {
        "persons", "user-assignments", "classes", "roles" -> role != "user"
        "churches" -> role == "super_admin"
        "users" -> account.canManageAccounts()
        "attendance" -> account.canWriteAttendance()
        "follow-ups" -> account.canWriteFollowUp()
        "teacher-checks" -> account.canSeeChecks()
        "groups" -> account.canSeeGroups()
        "teams", "team-members" -> account.canSeeTeams()
        "trips" -> account.canSeeTrips() || role == "user"
        "trip-attendance" -> account.canManageTrips() || role != "user"
        "subscriptions" -> account.canSeeTrips() || role == "user"
        "tasks" -> account.canSeeTasks() || role == "user"
        "task-values" -> account.canWriteRecitations() || role == "user"
        "visits", "visit-requests" -> true
        "visit-slots", "visit-fathers" -> true
        "inventory-items", "inventory-categories", "inventory-locations",
        "inventory-requests", "inventory-issues", "inventory-movements" -> account.canSeeInventory()
        "lessons", "reference-folders" -> account.canSeeLessons() || account.canSeeMyMissions() || role == "user"
        "service-years", "saas-plans" -> account.canRunPromotions() || account.roleKey == "super_admin"
        else -> role == "super_admin"
    }
}

fun canCreateResource(account: AccountProfile, resource: ApiResource): Boolean {
    if (!resource.supportsCreate || !canViewResource(account, resource)) return false
    return when (resource.key) {
        "churches" -> account.roleKey == "super_admin"
        "users", "roles", "saas-plans" -> account.canManageAccounts()
        "classes" -> account.canManageClasses()
        "persons", "user-assignments" -> account.canWriteBoys()
        "attendance" -> account.canWriteAttendance()
        "follow-ups" -> account.canWriteFollowUp()
        "teacher-checks" -> account.canWriteChecks()
        "teams", "team-members" -> account.canWriteTeams()
        "trips", "trip-attendance", "subscriptions" -> account.canManageTrips() || account.roleKey == "user" && resource.key == "subscriptions"
        "tasks" -> account.canManageTasks()
        "task-values" -> account.canWriteRecitations()
        "visits", "visit-requests", "visit-slots" -> true
        "inventory-requests" -> account.canRequestInventory()
        "inventory-items", "inventory-categories", "inventory-locations", "inventory-issues" ->
            account.canManageInventory() || account.canRequestInventory()
        "lessons" -> account.canWriteLessons()
        "reference-folders" -> account.canWriteReferences()
        "service-years" -> account.canRunPromotions()
        else -> false
    }
}

fun canUpdateResource(account: AccountProfile, resource: ApiResource): Boolean {
    if (!resource.supportsUpdate || !canViewResource(account, resource)) return false
    return when (resource.key) {
        "persons", "user-assignments" -> account.canWriteBoys()
        "classes" -> account.canManageClasses()
        "churches", "users", "roles", "saas-plans" -> account.canManageAccounts()
        "attendance" -> account.canWriteAttendance()
        "follow-ups" -> account.canWriteFollowUp()
        "teacher-checks" -> account.canWriteChecks()
        "teams", "team-members" -> account.canWriteTeams()
        "trips", "trip-attendance", "subscriptions" -> account.canManageTrips()
        "tasks", "task-values" -> account.canManageTasks() || account.canWriteRecitations()
        "visits" -> account.canRecordVisits()
        "visit-requests", "visit-slots" -> account.canRespondVisitRequests() || account.canManageVisitSlots()
        "inventory-items", "inventory-categories", "inventory-locations", "inventory-issues" ->
            account.canManageInventory()
        "inventory-requests" -> account.canRequestInventory()
        "lessons" -> account.canWriteLessons()
        "reference-folders" -> account.canWriteReferences()
        "service-years" -> account.canRunPromotions()
        else -> false
    }
}

fun canDeleteResource(account: AccountProfile, resource: ApiResource): Boolean {
    if (!resource.supportsDelete || !canViewResource(account, resource)) return false
    return when (account.roleKey) {
        "super_admin" -> true
        "admin" -> resource.key !in setOf("churches", "users", "roles")
        "general_admin", "abona" -> resource.key !in setOf(
            "churches", "users", "roles", "classes", "saas-plans"
        )
        "inventory_assistant" -> resource.key.startsWith("inventory-")
        else -> false
    }
}

/** Whether a catalog route may be called (read for GET, write otherwise). */
fun canRunRoute(account: AccountProfile, route: ApiRoute): Boolean {
    val role = account.roleKey
    if (role.isEmpty()) return false
    val isRead = route.method == "GET"
    if (role == "super_admin") return true
    if (route.path == "/seed") return false
    if (route.path.startsWith("/churches")) return false
    if (route.path.startsWith("/auth/users")) return role == "admin" && isRead
    if (route.path.startsWith("/saas")) return account.canManageAccounts() && isRead
    if (role == "admin") {
        if (!isRead && route.path.startsWith("/roles")) return false
        return true
    }
    if (role == "general_admin") {
        if (route.path.startsWith("/roles")) return isRead
        if (route.path in setOf("/classes", "/classes/{id}") && !isRead) return false
        return true
    }
    if (!isRead) return canRunMutation(account, route)
    return when (role) {
        "teacher" -> route.path.startsWith("/classes") ||
            route.path.startsWith("/persons") ||
            route.path.startsWith("/user-assignments") ||
            route.path == "/roles" ||
            route.path.startsWith("/attendance") ||
            route.path.startsWith("/follow-ups") ||
            route.path.startsWith("/teacher-checks") ||
            route.path.startsWith("/groups") ||
            route.path.startsWith("/teams") ||
            route.path.startsWith("/team-members") ||
            route.path.startsWith("/trips") ||
            route.path.startsWith("/trip-attendance") ||
            route.path.startsWith("/subscriptions") ||
            route.path.startsWith("/tasks") ||
            route.path.startsWith("/task-values") ||
            route.path.startsWith("/locations") ||
            route.path == "/notifications/inbox" ||
            route.path == "/notifications/inbox/unread" ||
            route.path == "/dashboard/my-performance" ||
            route.path == "/missions/mine" ||
            route.path == "/missions" ||
            route.path == "/plan" ||
            route.path == "/lessons" ||
            route.path.startsWith("/lessons/") ||
            route.path == "/lesson-types" ||
            route.path.startsWith("/reference-folders") ||
            route.path.startsWith("/visit-") ||
            route.path == "/visits"
        "user" -> route.path.startsWith("/trips") ||
            route.path.startsWith("/subscriptions") ||
            route.path.startsWith("/tasks") ||
            route.path.startsWith("/task-values") ||
            route.path == "/dashboard/my-performance" ||
            route.path == "/locations/boys/me" ||
            route.path.startsWith("/boy/me") ||
            route.path.startsWith("/visit-") ||
            route.path.startsWith("/lessons") ||
            route.path == "/lesson-types" ||
            route.path.startsWith("/reference-folders")
        "abona" -> route.path.startsWith("/dashboard") ||
            route.path == "/notifications/inbox" ||
            route.path == "/notifications/inbox/unread" ||
            route.path.startsWith("/persons") ||
            route.path.startsWith("/classes") ||
            route.path.startsWith("/follow-ups") ||
            route.path.startsWith("/promotions") ||
            route.path.startsWith("/service-years") ||
            route.path.startsWith("/lessons") ||
            route.path.startsWith("/lesson") ||
            route.path.startsWith("/plan") ||
            route.path.startsWith("/missions") ||
            route.path.startsWith("/reference-folders") ||
            route.path.startsWith("/visits") ||
            route.path.startsWith("/visit-") ||
            route.path.startsWith("/teacher-checks") ||
            route.path.startsWith("/attendance") ||
            route.path.startsWith("/groups") ||
            route.path.startsWith("/teams")
        "assistant" -> route.path.startsWith("/visit") ||
            route.path.startsWith("/visits") ||
            route.path == "/notifications/inbox" ||
            route.path == "/notifications/inbox/unread"
        "inventory_assistant" -> route.path.startsWith("/inventory") ||
            route.path.startsWith("/persons") ||
            route.path == "/notifications/inbox"
        else -> false
    }
}

fun canRunMutation(account: AccountProfile, route: ApiRoute): Boolean {
    val role = account.roleKey
    val path = route.path
    if (role.isEmpty() || path == "/seed") return false
    // Every login may upload a person photo; delete is decided per photo
    // (uploader or amin) by the backend and by canDeletePersonImage.
    if (path.startsWith("/persons/{person_id}/images") || path == "/images/{image_id}") return true
    if (path.startsWith("/face/")) {
        return role in setOf("teacher", "admin", "general_admin", "abona", "super_admin")
    }
    return when (role) {
        "super_admin" -> true
        "admin" -> !path.startsWith("/churches") &&
            !path.startsWith("/auth/users") &&
            !path.startsWith("/roles") &&
            !path.startsWith("/saas")
        "general_admin" -> !path.startsWith("/churches") &&
            !path.startsWith("/auth/users") &&
            !path.startsWith("/roles") &&
            !path.startsWith("/saas") &&
            path !in setOf("/classes", "/classes/{id}")
        "teacher" -> path in setOf(
            "/attendance/bulk", "/attendance", "/attendance/{id}",
            "/persons", "/persons/{id}", "/user-assignments", "/user-assignments/{id}",
            "/follow-ups", "/follow-ups/{id}",
            "/teacher-checks", "/teacher-checks/bulk", "/teacher-checks/{id}",
            "/groups/assign", "/groups/unassign",
            "/task-values/bulk",
            "/trips", "/trips/{id}", "/trip-attendance/{trip_id}/attendance",
            "/trip-attendance/{trip_id}/assign", "/trip-attendance/{trip_id}/unassign",
            "/subscriptions", "/subscriptions/{id}",
            "/locations/boys/me", "/locations/boys/{boy_id}", "/locations/teachers/{teacher_id}",
            "/visit-requests", "/visit-requests/{request_id}/cancel",
            "/notifications/inbox/{inbox_id}/read"
        )
        "user" -> path.startsWith("/boy/me") ||
            path.startsWith("/visit-requests") ||
            path == "/locations/boys/me" ||
            path == "/notifications/inbox/{inbox_id}/read"
        "abona" -> path.startsWith("/follow-ups") ||
            path.startsWith("/visits") ||
            path.startsWith("/visit-slots") ||
            path.startsWith("/visit-requests") ||
            path.startsWith("/promotions") ||
            path.startsWith("/service-years") ||
            path.startsWith("/reference-folders") ||
            path.startsWith("/persons/{person_id}/images") ||
            path == "/notifications/inbox/{inbox_id}/read"
        "assistant" -> path.startsWith("/visit-slots") ||
            path.startsWith("/visit-requests") ||
            path == "/notifications/inbox/{inbox_id}/read"
        "inventory_assistant" -> path.startsWith("/inventory")
        else -> false
    }
}

fun AccountProfile.canSeeReveal(): Boolean = canSeeBoysDashboard()
fun AccountProfile.canBookVisit(): Boolean = true
fun AccountProfile.canSeeReferences(): Boolean =
    roleKey in setOf("teacher", "admin", "general_admin", "abona", "super_admin")
fun AccountProfile.canSeeSubscription(): Boolean = canWriteDirectory()

fun JsonElement?.primitiveContent(): String? =
    (this as? JsonPrimitive)?.contentOrNull
