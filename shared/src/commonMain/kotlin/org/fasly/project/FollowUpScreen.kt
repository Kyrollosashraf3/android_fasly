package org.fasly.project

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.fasly.project.api.ApiClient
import org.fasly.project.auth.AccountProfile
import org.fasly.project.auth.ClassOption
import org.fasly.project.data.DirectoryRow
import org.fasly.project.data.boysOf
import org.fasly.project.data.loadDirectory
import org.fasly.project.data.servantsOf

val FOLLOW_STATUSES = listOf(
    "call" to "تليفون",
    "visit" to "زيارة",
    "whatsapp" to "واتساب",
    "no_answer" to "مفيش رد",
    "other" to "أخرى"
)

private fun followStatusLabel(value: String): String =
    FOLLOW_STATUSES.firstOrNull { it.first == value }?.second ?: value

data class FollowLog(
    val id: String,
    val targetAssignmentId: String,
    val teacherAssignmentId: String,
    val status: String,
    val note: String,
    val date: String
)

private fun parseFollowLogs(data: kotlinx.serialization.json.JsonElement?): List<FollowLog> =
    (data as? JsonArray)?.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val id = (row["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
        val target = (row["boy_assignment_id"] as? JsonPrimitive)?.content
            ?: (row["subject_teacher_id"] as? JsonPrimitive)?.content
            ?: (row["boy_id"] as? JsonPrimitive)?.content
            ?: return@mapNotNull null
        val teacher = (row["teacher_assignment_id"] as? JsonPrimitive)?.content
            ?: (row["teacher_id"] as? JsonPrimitive)?.content
            ?: return@mapNotNull null
        FollowLog(
            id = id,
            targetAssignmentId = target,
            teacherAssignmentId = teacher,
            status = (row["status"] as? JsonPrimitive)?.content.orEmpty(),
            note = (row["note"] as? JsonPrimitive)?.content.orEmpty().takeIf { it != "null" }.orEmpty(),
            date = (row["action_date"] as? JsonPrimitive)?.content.orEmpty()
        )
    }.orEmpty()

/**
 * الافتقاد — boys or servants: list the class roster with the logs recorded on
 * the chosen day and add a new follow-up through a quick dialog.
 */
@Composable
fun FollowUpScreen(
    api: ApiClient,
    account: AccountProfile?,
    classes: List<ClassOption>,
    selectedClassId: String?,
    onClassSelected: (String) -> Unit,
    canWrite: Boolean
) {
    val scope = rememberCoroutineScope()
    var subject by remember { mutableStateOf("boys") }
    var dateInput by remember { mutableStateOf(todayIso()) }
    var date by remember { mutableStateOf(todayIso()) }
    var targets by remember { mutableStateOf<List<DirectoryRow>>(emptyList()) }
    var logs by remember { mutableStateOf<List<FollowLog>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }
    var dialogTarget by remember { mutableStateOf<DirectoryRow?>(null) }

    suspend fun reload() {
        if (selectedClassId.isNullOrBlank()) {
            targets = emptyList()
            logs = emptyList()
            return
        }
        loading = true
        error = null
        try {
            val directory = loadDirectory(api, classes.map { it.id to it.name })
            val list = if (subject == "boys") directory.boysOf(selectedClassId)
            else directory.servantsOf(selectedClassId)
            val data = api.request(
                "GET",
                "/follow-ups",
                mapOf(
                    "class_id" to selectedClassId,
                    "action_date" to date,
                    "subject_type" to if (subject == "boys") "boy" else "servant"
                )
            ).data
            targets = list
            logs = parseFollowLogs(data)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "تعذر تحميل سجل الافتقاد."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(selectedClassId, subject, date, revision) {
        reload()
    }

    val selectedClass = classes.firstOrNull { it.id == selectedClassId }
    val logsByTarget = logs.groupBy { it.targetAssignmentId }
    val visitorAssignmentId = account?.let { profile ->
        val preferred = profile.assignments.firstOrNull {
            it.roleKey in setOf("teacher", "admin", "general_admin", "super_admin", "abona")
        }
        preferred?.assignmentId ?: profile.teacherAssignmentId ?: profile.activeAssignment?.assignmentId
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("الافتقاد", style = MaterialTheme.typography.headlineSmall, color = Navy)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (subject == "boys") {
                Button(onClick = { subject = "boys" }) { Text("افتقاد الأولاد") }
            } else {
                OutlinedButton(onClick = { subject = "boys" }) { Text("افتقاد الأولاد") }
            }
            if (subject == "servants") {
                Button(onClick = { subject = "servants" }) { Text("افتقاد الخدام") }
            } else {
                OutlinedButton(onClick = { subject = "servants" }) { Text("افتقاد الخدام") }
            }
        }
        if (classes.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                classes.forEach { option ->
                    if (option.id == selectedClassId) {
                        Button(onClick = { onClassSelected(option.id) }) { Text(option.name) }
                    } else {
                        OutlinedButton(onClick = { onClassSelected(option.id) }) { Text(option.name) }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = dateInput,
                onValueChange = { dateInput = it },
                label = { Text("التاريخ (YYYY-MM-DD)") },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                date = dateInput.trim().ifBlank { todayIso() }
                dateInput = date
                revision += 1
            }) { Text("تحميل") }
        }
        error?.let { MessageBanner(it, Danger) }
        notice?.let { MessageBanner(it, Success) }
        if (selectedClassId.isNullOrBlank()) {
            Text("اختر فصلاً من القائمة أولاً.", color = Info)
        } else if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Spacer(Modifier.width(10.dp))
                Text("جاري تحميل القائمة...", color = Info)
            }
        } else {
            Text(
                "${selectedClass?.name ?: ""} · $date",
                style = MaterialTheme.typography.titleSmall,
                color = Navy
            )
            if (targets.isEmpty()) {
                Text("لا توجد أسماء في هذا الفصل.", color = Info)
            }
            targets.forEach { target ->
                val targetLogs = logsByTarget[target.assignmentId].orEmpty()
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    target.fullName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Navy
                                )
                                if (target.phone.isNotBlank()) {
                                    Text(
                                        target.phone,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Info
                                    )
                                }
                            }
                            if (canWrite) {
                                OutlinedButton(onClick = { dialogTarget = target }) {
                                    Text(if (targetLogs.isEmpty()) "تسجيل افتقاد" else "افتقاد جديد")
                                }
                            }
                        }
                        if (targetLogs.isEmpty()) {
                            Text(
                                "لسه ماتسجلش افتقاد",
                                style = MaterialTheme.typography.bodySmall,
                                color = Info
                            )
                        } else {
                            targetLogs.forEach { log ->
                                Text(
                                    "✓ ${followStatusLabel(log.status)}" +
                                        if (log.note.isNotBlank()) " — ${log.note}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Success
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val target = dialogTarget
    if (target != null) {
        var status by remember(target.assignmentId) { mutableStateOf("") }
        var note by remember(target.assignmentId) { mutableStateOf("") }
        var logDate by remember(target.assignmentId) { mutableStateOf(date) }
        var saving by remember { mutableStateOf(false) }
        var dialogError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!saving) dialogTarget = null },
            title = { Text(target.fullName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("طريقة الافتقاد", color = Navy)
                    FOLLOW_STATUSES.toList().chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { (value, label) ->
                                if (status == value) {
                                    Button(onClick = { status = value }) { Text(label) }
                                } else {
                                    OutlinedButton(onClick = { status = value }) { Text(label) }
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = logDate,
                        onValueChange = { logDate = it },
                        label = { Text("التاريخ (YYYY-MM-DD)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("ملاحظات") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    dialogError?.let { Text(it, color = Danger) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !saving && status.isNotBlank(),
                    onClick = {
                        val visitorNumber = visitorAssignmentId?.toLongOrNull()
                        val targetNumber = target.assignmentId.toLongOrNull()
                        if (visitorNumber == null || targetNumber == null) {
                            dialogError = "الحساب غير مرتبط بتعيين خادم صالح لتسجيل الافتقاد."
                            return@TextButton
                        }
                        scope.launch {
                            saving = true
                            dialogError = null
                            try {
                                api.request(
                                    "POST",
                                    "/follow-ups",
                                    body = buildJsonObject {
                                        put("teacher_assignment_id", JsonPrimitive(visitorNumber))
                                        put("boy_assignment_id", JsonPrimitive(targetNumber))
                                        put("status", JsonPrimitive(status))
                                        put("action_date", JsonPrimitive(logDate.trim().ifBlank { date }))
                                        if (note.isNotBlank()) put("note", JsonPrimitive(note.trim()))
                                    }
                                )
                                notice = "تم تسجيل افتقاد ${target.fullName}."
                                dialogTarget = null
                                revision += 1
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                dialogError = failure.message ?: "تعذر تسجيل الافتقاد."
                            } finally {
                                saving = false
                            }
                        }
                    }
                ) { Text(if (saving) "جاري الحفظ..." else "حفظ") }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { dialogTarget = null }) { Text("إلغاء") }
            }
        )
    }
}
