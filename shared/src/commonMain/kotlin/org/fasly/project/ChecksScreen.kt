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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import org.fasly.project.api.ApiClient
import org.fasly.project.auth.ClassOption
import org.fasly.project.data.DirectoryRow
import org.fasly.project.data.loadDirectory
import org.fasly.project.data.servantsOf

val CHECK_FLAGS = listOf(
    Triple("attend", "حضور", "الحضور"),
    Triple("prepare", "تحضير", "تحضير الدرس"),
    Triple("liturgy", "قداس", "القداس"),
    Triple("follow", "افتقاد", "الافتقاد"),
    Triple("teachers_meeting", "اجتماع", "اجتماع الخدام")
)

data class CheckMark(
    val attend: Boolean = false,
    val prepare: Boolean = false,
    val liturgy: Boolean = false,
    val follow: Boolean = false,
    val teachers_meeting: Boolean = false,
    val note: String = ""
)

data class CheckRecord(
    val id: String,
    val assignmentId: String,
    val mark: CheckMark
)

private fun parseCheckRows(data: kotlinx.serialization.json.JsonElement?): List<CheckRecord> =
    (data as? JsonArray)?.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val id = (row["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
        val assignmentId = (row["teacher_assignment_id"] as? JsonPrimitive)?.content
            ?: (row["teacher_id"] as? JsonPrimitive)?.content
            ?: return@mapNotNull null
        CheckRecord(
            id = id,
            assignmentId = assignmentId,
            mark = CheckMark(
                attend = (row["attend"] as? JsonPrimitive)?.booleanOrNull ?: false,
                prepare = (row["prepare"] as? JsonPrimitive)?.booleanOrNull ?: false,
                liturgy = (row["liturgy"] as? JsonPrimitive)?.booleanOrNull ?: false,
                follow = (row["follow"] as? JsonPrimitive)?.booleanOrNull ?: false,
                teachers_meeting = (row["teachers_meeting"] as? JsonPrimitive)?.booleanOrNull ?: false,
                note = (row["note"] as? JsonPrimitive)?.content.orEmpty().takeIf { it != "null" }.orEmpty()
            )
        )
    }.orEmpty()

private fun encodeChecks(marks: Map<String, CheckMark>): String =
    buildJsonObject {
        marks.forEach { (id, mark) ->
            put(
                id,
                buildJsonObject {
                    put("attend", JsonPrimitive(mark.attend))
                    put("prepare", JsonPrimitive(mark.prepare))
                    put("liturgy", JsonPrimitive(mark.liturgy))
                    put("follow", JsonPrimitive(mark.follow))
                    put("teachers_meeting", JsonPrimitive(mark.teachers_meeting))
                    put("note", JsonPrimitive(mark.note))
                }
            )
        }
    }.toString()

private fun decodeChecks(text: String): Map<String, CheckMark> = try {
    val obj = Json.parseToJsonElement(text) as? JsonObject ?: JsonObject(emptyMap())
    obj.mapValues { (_, value) ->
        val row = value as? JsonObject ?: JsonObject(emptyMap())
        fun flag(key: String) = (row[key] as? JsonPrimitive)?.booleanOrNull ?: false
        CheckMark(
            attend = flag("attend"),
            prepare = flag("prepare"),
            liturgy = flag("liturgy"),
            follow = flag("follow"),
            teachers_meeting = flag("teachers_meeting"),
            note = (row["note"] as? JsonPrimitive)?.content.orEmpty()
        )
    }
} catch (_: Exception) {
    emptyMap()
}

/** متابعة الخدام — the weekly servant check sheet with auto-save and drafts. */
@Composable
fun ChecksScreen(
    api: ApiClient,
    classes: List<ClassOption>,
    selectedClassId: String?,
    onClassSelected: (String) -> Unit,
    canWrite: Boolean
) {
    val scope = rememberCoroutineScope()
    var dateInput by remember { mutableStateOf(lastFridayIso()) }
    var date by remember { mutableStateOf(lastFridayIso()) }
    var teachers by remember { mutableStateOf<List<DirectoryRow>>(emptyList()) }
    var saved by remember { mutableStateOf<Map<String, CheckRecord>>(emptyMap()) }
    var marks by remember { mutableStateOf<Map<String, CheckMark>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var autoSavedAt by remember { mutableStateOf<String?>(null) }
    var autoSaveFailed by remember { mutableStateOf(false) }
    var autoNotified by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }

    val draftKey = if (!selectedClassId.isNullOrBlank() && date.isNotBlank()) {
        "checks:$selectedClassId:$date"
    } else {
        ""
    }

    suspend fun reload() {
        if (selectedClassId.isNullOrBlank()) {
            teachers = emptyList()
            saved = emptyMap()
            marks = emptyMap()
            return
        }
        loading = true
        error = null
        try {
            val directory = loadDirectory(api, classes.map { it.id to it.name })
            val list = directory.servantsOf(selectedClassId)
            val checksData = api.request(
                "GET",
                "/teacher-checks",
                mapOf("class_id" to selectedClassId, "action_date" to date)
            ).data
            val records = parseCheckRows(checksData)
                .filter { record -> list.any { it.assignmentId == record.assignmentId } }
            val byAssignment = records.associateBy { it.assignmentId }
            val seeded = list.associate { teacher ->
                teacher.assignmentId to (byAssignment[teacher.assignmentId]?.mark ?: CheckMark())
            }
            teachers = list
            saved = byAssignment
            val draft = readDraftValue(draftKey)?.let(::decodeChecks).orEmpty()
            val known = list.map { it.assignmentId }.toSet()
            val restored = seeded.toMutableMap()
            var differs = false
            draft.forEach { (id, mark) ->
                if (id in known && seeded[id] != mark) {
                    restored[id] = mark
                    differs = true
                }
            }
            marks = if (differs) restored else seeded
            if (differs) notice = "تم استرجاع متابعة لسه متحفظتش — هتتحفظ تلقائياً."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "تعذر تحميل متابعة الخدام."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(selectedClassId, date, revision) {
        reload()
    }

    val selectedClass = classes.firstOrNull { it.id == selectedClassId }
    val dirty = teachers.any { teacher ->
        val mark = marks[teacher.assignmentId] ?: CheckMark()
        val record = saved[teacher.assignmentId]?.mark
        if (record == null) {
            mark.attend || mark.prepare || mark.liturgy || mark.follow ||
                mark.teachers_meeting || mark.note.isNotBlank()
        } else {
            record != mark
        }
    }

    fun save(silent: Boolean) {
        if (saving || !dirty || selectedClassId.isNullOrBlank()) return
        scope.launch {
            saving = true
            try {
                val items = teachers.mapNotNull { teacher ->
                    val number = teacher.assignmentId.toLongOrNull() ?: return@mapNotNull null
                    val mark = marks[teacher.assignmentId] ?: CheckMark()
                    fun flag(value: Boolean) = if (value) JsonPrimitive(true) else JsonNull
                    buildJsonObject {
                        put("teacher_id", JsonPrimitive(number))
                        put("teacher_assignment_id", JsonPrimitive(number))
                        put("attend", flag(mark.attend))
                        put("prepare", flag(mark.prepare))
                        put("liturgy", flag(mark.liturgy))
                        put("follow", flag(mark.follow))
                        put("teachers_meeting", flag(mark.teachers_meeting))
                        put(
                            "note",
                            mark.note.takeIf { it.isNotBlank() }?.let(::JsonPrimitive) ?: JsonNull
                        )
                    }
                }
                if (items.isNotEmpty()) {
                    api.request(
                        "POST",
                        "/teacher-checks/bulk",
                        body = buildJsonObject {
                            put("date", JsonPrimitive(date))
                            put("items", JsonArray(items))
                        }
                    )
                }
                if (draftKey.isNotBlank()) writeDraftValue(draftKey, null)
                autoSaveFailed = false
                autoNotified = false
                autoSavedAt = clockNow()
                if (!silent) notice = "تم حفظ متابعة $date."
                revision += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (silent) {
                    autoSaveFailed = true
                    if (!autoNotified) {
                        autoNotified = true
                        error = failure.message ?: "تعذر الحفظ التلقائي."
                    }
                } else {
                    error = failure.message ?: "تعذر حفظ المتابعة."
                }
            } finally {
                saving = false
            }
        }
    }

    LaunchedEffect(marks, dirty, draftKey) {
        if (draftKey.isNotBlank() && dirty && !loading) {
            delay(300)
            writeDraftValue(draftKey, encodeChecks(marks))
        }
    }

    LaunchedEffect(dirty, saving, canWrite, selectedClassId, date) {
        if (canWrite && dirty && !saving) {
            delay(10_000)
            save(silent = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("متابعة الخدام", style = MaterialTheme.typography.headlineSmall, color = Navy)
        Text(
            "تقييم أسبوعي للخدام — الحفظ التلقائي كل 10 ثواني.",
            style = MaterialTheme.typography.bodySmall,
            color = Info
        )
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
                label = { Text("تاريخ الجمعة (YYYY-MM-DD)") },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                date = dateInput.trim().ifBlank { lastFridayIso() }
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
                Text("جاري تحميل المتابعة...", color = Info)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${selectedClass?.name ?: ""} · $date",
                        style = MaterialTheme.typography.titleSmall,
                        color = Navy
                    )
                    Text(
                        "${teachers.size} خادم",
                        style = MaterialTheme.typography.bodySmall,
                        color = Info
                    )
                }
                if (autoSaveFailed) {
                    Text("تعذر الحفظ التلقائي — بنعيد المحاولة", color = Danger)
                } else if (autoSavedAt != null) {
                    Text("اتحفظ تلقائياً $autoSavedAt", color = Success)
                }
            }
            if (canWrite) {
                Button(
                    onClick = { save(silent = false) },
                    enabled = dirty && !saving,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (saving) "جاري الحفظ..." else "حفظ المتابعة") }
            }
            if (teachers.isEmpty()) {
                Text("لا يوجد خدام في هذا الفصل.", color = Info)
            }
            teachers.forEach { teacher ->
                val mark = marks[teacher.assignmentId] ?: CheckMark()
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            teacher.fullName,
                            style = MaterialTheme.typography.titleSmall,
                            color = Navy
                        )
                        CHECK_FLAGS.chunked(2).forEach { pair ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                pair.forEach { (key, short, _) ->
                                    Checkbox(
                                        checked = when (key) {
                                            "attend" -> mark.attend
                                            "prepare" -> mark.prepare
                                            "liturgy" -> mark.liturgy
                                            "follow" -> mark.follow
                                            else -> mark.teachers_meeting
                                        },
                                        enabled = canWrite && !saving,
                                        onCheckedChange = { checked ->
                                            val updated = when (key) {
                                                "attend" -> mark.copy(attend = checked)
                                                "prepare" -> mark.copy(prepare = checked)
                                                "liturgy" -> mark.copy(liturgy = checked)
                                                "follow" -> mark.copy(follow = checked)
                                                else -> mark.copy(teachers_meeting = checked)
                                            }
                                            marks = marks + (teacher.assignmentId to updated)
                                        }
                                    )
                                    Text(short, modifier = Modifier.padding(end = 12.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
