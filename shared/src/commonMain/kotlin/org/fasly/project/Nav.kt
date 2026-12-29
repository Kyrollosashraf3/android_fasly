package org.fasly.project

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import org.fasly.project.api.ApiClient
import org.fasly.project.auth.AccountProfile
import org.fasly.project.auth.ClassOption
import org.fasly.project.auth.canWriteAttendance
import org.fasly.project.auth.canWriteFollowUp

/** Every screen of the app. */
sealed interface Dest {
    data object Home : Dest
    data object More : Dest
    data object Attendance : Dest
    data object FollowUp : Dest
    data object Checks : Dest
    data object People : Dest
    data class Person(val personId: String? = null, val assignmentId: String? = null) : Dest
    data object Classes : Dest
    data object Churches : Dest
    data object Profile : Dest
    data object Boys : Dest
    data class BoyProfile(val assignmentId: String, val fullName: String = "") : Dest
    data object Reveal : Dest
    data object Groups : Dest
    data object Teams : Dest
    data class TeamDetail(val teamId: String, val teamName: String = "") : Dest
    data object Tasks : Dest
    data class TaskDetail(val taskId: String, val taskTitle: String = "") : Dest
    data object Trips : Dest
    data class TripDetail(val tripId: String, val tripTitle: String = "", val kind: String = "boys") : Dest
    data object Birthdays : Dest
    data object Tokens : Dest
    data object Promotions : Dest
    data object Visits : Dest
    data object Inventory : Dest
    data object Lessons : Dest
    data object References : Dest
    data object Subscription : Dest
    data object Notifications : Dest
    data object Inbox : Dest
    data object BoysDashboard : Dest
    data object TeachersDashboard : Dest
    data object FollowUpPerformance : Dest
    data object TodayCheck : Dest
    data object BoyAccount : Dest
    data object VisitMap : Dest
}

/**
 * Shared app context handed to every screen: the API client, the signed-in
 * account and classes, the back stack, and a one-line toast.
 */
class AppCtx(val api: ApiClient) {
    var profile by mutableStateOf<AccountProfile?>(null)
    var classes by mutableStateOf<List<ClassOption>>(emptyList())
    var classError by mutableStateOf<String?>(null)
    var selectedClassId by mutableStateOf<String?>(null)
    var churchId by mutableStateOf<String?>(null)
    var activeAssignmentId by mutableStateOf<String?>(null)
    var stack by mutableStateOf<List<Dest>>(listOf(Dest.Home))
    var toast by mutableStateOf<String?>(null)
    var reloadSession: suspend () -> Unit = {}
    var onLogout: () -> Unit = {}

    val current: Dest get() = stack.lastOrNull() ?: Dest.Home
    val selectedClass: ClassOption? get() = classes.firstOrNull { it.id == selectedClassId }
    val isRoot: Boolean get() = stack.size <= 1

    fun push(dest: Dest) { stack = stack + dest }
    fun pop(): Boolean {
        if (stack.size > 1) {
            stack = stack.dropLast(1)
            return true
        }
        return false
    }
    fun replaceTop(dest: Dest) { stack = stack.dropLast(1) + dest }
    fun resetTo(dest: Dest) { stack = listOf(dest) }
    fun say(message: String) { toast = message }

    /** Bottom-bar tabs available for the current account. */
    fun tabs(): List<Pair<String, Dest>> {
        val p = profile ?: return listOf("الرئيسية" to Dest.Home, "المزيد" to Dest.More)
        val out = mutableListOf<Pair<String, Dest>>()
        out.add("الرئيسية" to Dest.Home)
        if (p.roleKey == "user") {
            out.add("ملفي" to Dest.BoyAccount)
        } else {
            if (p.canWriteAttendance()) out.add("الحضور" to Dest.Attendance)
            if (p.canWriteFollowUp()) out.add("الافتقاد" to Dest.FollowUp)
            out.add("الأولاد" to Dest.Boys)
        }
        out.add("المزيد" to Dest.More)
        return out
    }
}

/** Result wrapper that never swallows coroutine cancellation. */
suspend fun <T> apiResult(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }
