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
import org.fasly.project.data.boysOf
import org.fasly.project.data.loadDirectory

data class AttendMark(
    val present: Boolean = false,
    val liturgy: Boolean = false,
    val note: String = ""
)

data class AttendRecord(
    val id: String,
    val assignmentId: String,
    val present: Boolean,
    val liturgy: Boolean,
    val note: String
)

private fun parseAttendRows(data: kotlinx.serialization.json.JsonElement?): List<AttendRecord> =
    (data as? JsonArray)?.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val id = row["id"]?.let { (it as? JsonPrimitive)?.content } ?: return@mapNotNull null
        val assignmentId = (row["user_assignment_id"] as? JsonPrimitive)?.content
            ?: return@mapNotNull null
        AttendRecord(
            id = id,
            assignmentId = assignmentId,
            present = (row["present"] as? JsonPrimitive)?.booleanOrNull ?: false,
            liturgy = (row["liturgy"] as? JsonPrimitive)?.booleanOrNull ?: false,
            note = (row["note"] as? JsonPrimitive)?.content.orEmpty().takeIf { it != "null" }.orEmpty()
        )
    }.orEmpty()

private fun encodeMarks(marks: Map<String, AttendMark>): String =
    buildJsonObject {
        marks.forEach { (id, mark) ->
            put(
                id,
                buildJsonObject {
                    put("present", JsonPrimitive(mark.present))
                    put("liturgy", JsonPrimitive(mark.liturgy))
                    put("note", JsonPrimitive(mark.note))
                }
            )
        }
    }.toString()

private fun decodeMarks(text: String): Map<String, AttendMark> = try {
    val obj = Json.parseToJsonElement(text) as? JsonObject ?: JsonObject(emptyMap())
    obj.mapValues { (_, value) ->
        val row = value as? JsonObject ?: JsonObject(emptyMap())
        AttendMark(
            present = (row["present"] as? JsonPrimitive)?.booleanOrNull ?: false,
            liturgy = (row["liturgy"] as? JsonPrimitive)?.booleanOrNull ?: false,
            note = (row["note"] as? JsonPrimitive)?.content.orEmpty()
        )
    }
} catch (_: Exception) {
    emptyMap()
}

private fun numberOf(id: String): JsonPrimitive? = id.toLongOrNull()?.let(::JsonPrimitive)

/**
 * The Friday attendance sheet with auto-save every 10 seconds while there are
 * unsaved ticks, plus a local draft backup (restored if the app is reopened
 * before saving).
 */
@Composable
fun AttendanceScreen(
    api: ApiClient,
    classes: List<ClassOption>,
    selectedClassId: String?,
    onClassSelected: (String) -> Unit,
    canWrite: Boolean
) {
    val scope = rememberCoroutineScope()
    var dateInput by remember { mutableStateOf(lastFridayIso()) }
    var date by remember { mutableStateOf(lastFridayIso()) }
    var boys by remember { mutableStateOf<List<DirectoryRow>>(emptyList()) }
    var saved by remember { mutableStateOf<Map<String, AttendRecord>>(emptyMap()) }
    var marks by remember { mutableStateOf<Map<String, AttendMark>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var autoSavedAt by remember { mutableStateOf<String?>(null) }
    var autoSaveFailed by remember { mutableStateOf(false) }
    var autoNotified by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }

    val draftKey = if (!selectedClassId.isNullOrBlank() && date.isNotBlank()) {
        "attendance:$selectedClassId:$date"
    } else {
        ""
    }

    suspend fun reload() {
        if (selectedClassId.isNullOrBlank()) {
            boys = emptyList()
            saved = emptyMap()
            marks = emptyMap()
            return
        }
        loading = true
        error = null
        try {
            val directory = loadDirectory(api, classes.map { it.id to it.name })
            val list = directory.boysOf(selectedClassId)
            val attendData = api.request(
                "GET",
                "/attendance",
                mapOf("class_id" to selectedClassId, "action_date" to date)
            ).data
            val records = parseAttendRows(attendData)
                .filter { record -> list.any { it.assignmentId == record.assignmentId } }
            val byAssignment = records.associateBy { it.assignmentId }
            val seeded = list.associate { boy ->
                val record = byAssignment[boy.assignmentId]
                boy.assignmentId to AttendMark(
                    present = record?.present ?: false,
                    liturgy = record?.liturgy ?: false,
                    note = record?.note.orEmpty()
                )
            }
            boys = list
            saved = byAssignment
            val draft = readDraftValue(draftKey)?.let(::decodeMarks).orEmpty()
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
            if (differs) notice = "تم استرجاع حضور لسه متحفظش — هيتحفظ تلقائياً."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "تعذر تحميل كشف الحضور."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(selectedClassId, date, revision) {
        reload()
    }

    val selectedClass = classes.firstOrNull { it.id == selectedClassId }
    val dirty = boys.any { boy ->
        val mark = marks[boy.assignmentId] ?: AttendMark()
        val record = saved[boy.assignmentId]
        if (record == null) mark.present
        else record.present != mark.present || record.liturgy != mark.liturgy || record.note != mark.note
    }

    fun save(silent: Boolean) {
        if (saving || !dirty || selectedClassId.isNullOrBlank()) return
        scope.launch {
            saving = true
            try {
                val items = boys.mapNotNull { boy ->
                    if (saved[boy.assignmentId] != null) return@mapNotNull null
                    val mark = marks[boy.assignmentId] ?: AttendMark()
                    if (!mark.present) return@mapNotNull null
                    val assignmentNumber = numberOf(boy.assignmentId) ?: return@mapNotNull null
                    buildJsonObject {
                        put("user_assignment_id", assignmentNumber)
                        put("present", JsonPrimitive(true))
                        put("liturgy", if (mark.liturgy) JsonPrimitive(true) else JsonNull)
                        put(
                            "note",
                            mark.note.takeIf { it.isNotBlank() }?.let(::JsonPrimitive) ?: JsonNull
                        )
                    }
                }
                if (items.isNotEmpty()) {
                    api.request(
                        "POST",
                        "/attendance/bulk",
                        body = buildJsonObject {
                            put("date", JsonPrimitive(date))
                            put("items", JsonArray(items))
                        }
                    )
                }
                for (boy in boys) {
                    val record = saved[boy.assignmentId] ?: continue
                    val mark = marks[boy.assignmentId] ?: AttendMark()
                    if (record.present == mark.present &&
                        record.liturgy == mark.liturgy &&
                        record.note == mark.note
                    ) continue
                    if (mark.present) {
                        api.request(
                            "PATCH",
                            "/attendance/${record.id}",
                            body = buildJsonObject {
                                put("present", JsonPrimitive(true))
                                put("liturgy", if (mark.liturgy) JsonPrimitive(true) else JsonNull)
                                put(
                                    "note",
                                    mark.note.takeIf { it.isNotBlank() }?.let(::JsonPrimitive) ?: JsonNull
                                )
                            }
                        )
                    } else {
                        api.request("DELETE", "/attendance/${record.id}")
                    }
                }
                if (draftKey.isNotBlank()) writeDraftValue(draftKey, null)
                autoSaveFailed = false
                autoNotified = false
                autoSavedAt = clockNow()
                if (!silent) notice = "تم حفظ حضور $date."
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
                    error = failure.message ?: "تعذر حفظ الحضور."
                }
            } finally {
                saving = false
            }
        }
    }

    // Keep an unsaved working copy on the device.
    LaunchedEffect(marks, dirty, draftKey) {
        if (draftKey.isNotBlank() && dirty && !loading) {
            delay(300)
            writeDraftValue(draftKey, encodeMarks(marks))
        }
    }

    // Auto-save every 10 seconds while there are unsaved ticks.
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
        Text("الحضور", style = MaterialTheme.typography.headlineSmall, color = Navy)
        Text(
            "كشف حضور يوم الجمعة — الحفظ التلقائي كل 10 ثواني.",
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
                Text("جاري تحميل الكشف...", color = Info)
            }
        } else {
            val presentCount = boys.count { marks[it.assignmentId]?.present == true }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${selectedClass?.name ?: ""} · $date",
                        style = MaterialTheme.typography.titleSmall,
                        color = Navy
                    )
                    Text(
                        "الحاضرون: $presentCount من ${boys.size}",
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
                ) { Text(if (saving) "جاري الحفظ..." else "حفظ الحضور") }
            } else {
                Text("هذا الحساب للعرض فقط ولا يملأ كشف الحضور.", color = Info)
            }
            if (boys.isEmpty()) {
                Text("لا يوجد أولاد في هذا الفصل.", color = Info)
            }
            boys.forEach { boy ->
                val mark = marks[boy.assignmentId] ?: AttendMark()
                val record = saved[boy.assignmentId]
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                boy.fullName,
                                style = MaterialTheme.typography.titleSmall,
                                color = Navy
                            )
                            if (record != null) {
                                Text(
                                    "محفوظ${if (record.liturgy) " · قداس" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Success
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = mark.present,
                                    enabled = canWrite && !saving,
                                    onCheckedChange = { checked ->
                                        marks = marks + (
                                            boy.assignmentId to
                                                if (checked) mark.copy(present = true)
                                                else mark.copy(present = false, liturgy = false)
                                            )
                                    }
                                )
                                Text("حضور")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = mark.liturgy,
                                    enabled = canWrite && !saving,
                                    onCheckedChange = { checked ->
                                        marks = marks + (
                                            boy.assignmentId to
                                                if (checked) mark.copy(liturgy = true, present = true)
                                                else mark.copy(liturgy = false)
                                            )
                                    }
                                )
                                Text("قداس")
                            }
                        }
                    }
                }
            }
        }
    }
}
