package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
    val date: String = "",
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
            date = (row["date"] as? JsonPrimitive)?.content.orEmpty(),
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

/* --------------------------------------------------------- date helpers */

private val AR_MONTHS = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)

private val AR_DAYS = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")

internal fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = year - if (month <= 2) 1 else 0
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val doy = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146097L + doe - 719468L
}

internal fun isoToMillis(iso: String): Long? {
    val parts = iso.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
    val d = parts.getOrNull(2)?.toIntOrNull() ?: return null
    return daysFromCivil(y, m, d) * 86_400_000L
}

internal fun millisToIso(millis: Long): String {
    val z = millis / 86_400_000L + 719468L
    val era = (if (z >= 0) z else z - 146096) / 146097
    val doe = z - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = mp + if (mp < 10) 3 else -9
    val year = y + if (m <= 2) 1 else 0
    return "${year.toString().padStart(4, '0')}-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
}

internal fun formatDateAr(iso: String): String {
    val parts = iso.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: return iso
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return iso
    val d = parts.getOrNull(2)?.toIntOrNull() ?: return iso
    val days = daysFromCivil(y, m, d)
    val dow = (((days + 4) % 7 + 7) % 7).toInt()
    val month = AR_MONTHS.getOrNull(m - 1) ?: ""
    return "${AR_DAYS.getOrNull(dow) ?: ""} $d $month $y"
}

/* ------------------------------------------------------------- widgets */

@Composable
private fun AttendChip(label: String, checked: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val activeColor = Color(0xFF15803D)
    val bg = if (checked) Color(0xFFDCF3E6) else Color.Transparent
    val fg = when {
        checked && !enabled -> activeColor.copy(alpha = 0.65f)
        checked -> activeColor
        !enabled -> Info.copy(alpha = 0.45f)
        else -> Info
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            fontWeight = if (checked) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/**
 * The Friday attendance sheet with auto-save every 10 seconds while there are
 * unsaved ticks, plus a local draft backup (restored if the app is reopened
 * before saving).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceScreen(
    api: ApiClient,
    selectedClassId: String?,
    canWrite: Boolean,
    canAddPerson: Boolean = false,
    onAddPerson: () -> Unit = {},
    onMessage: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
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

    var search by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("all") }
    var teamId by remember { mutableStateOf("") }
    var teams by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var teamMemberIds by remember { mutableStateOf<Set<String>?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showFaceAttendance by remember { mutableStateOf(false) }
    var showFaceRegister by remember { mutableStateOf(false) }
    var markTick by remember { mutableStateOf(0) }
    var history by remember { mutableStateOf<List<AttendRecord>>(emptyList()) }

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
            val directory = loadDirectory(api, emptyList())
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

    // All attendance rows of this class (every Friday), used to flag boys who
    // were absent the Friday right before the one being edited.
    LaunchedEffect(selectedClassId) {
        history = if (selectedClassId.isNullOrBlank()) emptyList() else {
            try {
                parseAttendRows(
                    api.request("GET", "/attendance", mapOf("class_id" to selectedClassId)).data
                )
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    // Teams of the class for the team filter.
    LaunchedEffect(selectedClassId) {
        teamId = ""
        teamMemberIds = null
        teams = if (selectedClassId.isNullOrBlank()) emptyList() else {
            apiResult { api.listOf("/teams", mapOf("class_id" to selectedClassId)) }
                .getOrDefault(emptyList())
        }
    }

    // Members of the picked team.
    LaunchedEffect(teamId) {
        teamMemberIds = if (teamId.isBlank()) null else {
            apiResult { api.listOf("/team-members", mapOf("team_id" to teamId)) }
                .getOrDefault(emptyList())
                .mapNotNull { it.sOrNull("assignment_id") }
                .toSet()
        }
    }

    val previousAbsent = remember(history, date) {
        val rows = history.filter { it.date.isNotBlank() && it.date < date }
        if (rows.isEmpty()) emptySet<String>() else {
            val last = rows.maxByOrNull { it.date }?.date.orEmpty()
            rows.filter { it.date == last && !it.present }
                .map { it.assignmentId }
                .toSet()
        }
    }

    val dirty = boys.any { boy ->
        val mark = marks[boy.assignmentId] ?: AttendMark()
        val record = saved[boy.assignmentId]
        if (record == null) mark.present
        else record.present != mark.present || record.liturgy != mark.liturgy || record.note != mark.note
    }

    /** Refresh the saved map only — nothing on the screen moves or reloads. */
    suspend fun refreshSavedQuietly() {
        if (selectedClassId.isNullOrBlank()) return
        try {
            val attendData = api.request(
                "GET",
                "/attendance",
                mapOf("class_id" to selectedClassId, "action_date" to date)
            ).data
            val ids = boys.map { it.assignmentId }.toSet()
            saved = parseAttendRows(attendData)
                .filter { it.assignmentId in ids }
                .associateBy { it.assignmentId }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the previous saved map; the next save still works.
        }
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
                if (!silent) onMessage("تم حفظ حضور $date.")
                refreshSavedQuietly()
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

    // Auto-save every 30 seconds while there are unsaved ticks.
    LaunchedEffect(dirty, saving, canWrite, selectedClassId, date) {
        if (canWrite && dirty && !saving) {
            delay(30_000)
            save(silent = true)
        }
    }

    // Save right after a face-camera mark so the next boy can be captured.
    LaunchedEffect(markTick) {
        if (markTick > 0 && canWrite && dirty && !saving) {
            delay(350)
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
        // Date picker box + face attendance button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .border(1.dp, NavyLine, RoundedCornerShape(14.dp))
                    .clickable { showDatePicker = true }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("📅", fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    formatDateAr(date),
                    style = MaterialTheme.typography.titleSmall,
                    color = Navy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text("▾", color = Info)
            }
            if (canWrite && !selectedClassId.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Navy)
                        .clickable { showFaceAttendance = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Text(
                        "حضور بالبصمة",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }

        if (canWrite && !selectedClassId.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canAddPerson) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(PrimarySoft)
                            .clickable { onAddPerson() }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "+ إضافة ولد جديد",
                            style = MaterialTheme.typography.labelLarge,
                            color = Navy,
                            maxLines = 1
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PrimarySoft)
                        .clickable { showFaceRegister = true }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "+ تسجيل بصمة جديدة",
                        style = MaterialTheme.typography.labelLarge,
                        color = Navy,
                        maxLines = 1
                    )
                }
            }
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
                Text(
                    "الحاضرون: $presentCount من ${boys.size}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Info,
                    modifier = Modifier.weight(1f)
                )
                if (autoSaveFailed) {
                    Text("تعذر الحفظ التلقائي — بنعيد المحاولة", color = Danger, style = MaterialTheme.typography.labelSmall)
                } else if (autoSavedAt != null) {
                    Text("اتحفظ تلقائياً $autoSavedAt", color = Success, style = MaterialTheme.typography.labelSmall)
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

            // Filters: name, boy/girl, team
            SearchField(search, { search = it }, "ابحث بالاسم...")
            ChipRow {
                FsChip("الكل", gender == "all", { gender = "all" })
                FsChip("أولاد", gender == "m", { gender = "m" })
                FsChip("بنات", gender == "f", { gender = "f" })
            }
            if (teams.isNotEmpty()) {
                ChipRow {
                    FsChip("كل الفرق", teamId.isBlank(), { teamId = "" })
                    teams.forEach { team ->
                        val id = team.s("id")
                        FsChip(team.s("team_name").ifBlank { "فريق" }, teamId == id, { teamId = id })
                    }
                }
            }

            val q = search.trim().lowercase()
            val visibleBoys = boys.filter { boy ->
                val genderOk = gender == "all" || boy.gender == gender
                val searchOk = matchesArabicSearch(boy.fullName, search) ||
                    (q.isNotBlank() && boy.phone.lowercase().contains(q))
                val teamOk = teamMemberIds?.contains(boy.assignmentId) ?: true
                genderOk && searchOk && teamOk
            }

            if (boys.isEmpty()) {
                Text("لا يوجد أولاد في هذا الفصل.", color = Info)
            } else if (visibleBoys.isEmpty()) {
                EmptyBox("لا توجد نتائج", "جرّب بحث مختلف أو غيّر الفلتر.", "🔍")
            }
            visibleBoys.forEach { boy ->
                val mark = marks[boy.assignmentId] ?: AttendMark()
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                boy.fullName,
                                style = MaterialTheme.typography.titleSmall,
                                color = Navy,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (boy.assignmentId in previousAbsent) {
                                Text(
                                    "✕",
                                    color = Danger,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                        AttendChip("حضور", mark.present, canWrite && !saving) {
                            marks = marks + (
                                boy.assignmentId to
                                    if (!mark.present) mark.copy(present = true)
                                    else mark.copy(present = false, liturgy = false)
                                )
                        }
                        AttendChip("قداس", mark.liturgy, canWrite && !saving) {
                            marks = marks + (
                                boy.assignmentId to
                                    if (!mark.liturgy) mark.copy(liturgy = true, present = true)
                                    else mark.copy(liturgy = false)
                                )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = isoToMillis(date))
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { date = millisToIso(it) }
                    showDatePicker = false
                }) { Text("اختيار") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("إلغاء") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showFaceAttendance && !selectedClassId.isNullOrBlank()) {
        Dialog(
            onDismissRequest = { showFaceAttendance = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize().background(PageBackground)) {
                FaceAttendanceScreen(
                    api = api,
                    classId = selectedClassId,
                    date = date,
                    boys = boys,
                    marks = marks,
                    onSetMark = { id, mark ->
                        marks = marks + (id to mark)
                        markTick += 1
                    },
                    onMessage = onMessage,
                    onClose = { showFaceAttendance = false }
                )
            }
        }
    }

    if (showFaceRegister && !selectedClassId.isNullOrBlank()) {
        Dialog(
            onDismissRequest = { showFaceRegister = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize().background(PageBackground)) {
                FaceRegisterScreen(
                    api = api,
                    classId = selectedClassId,
                    onMessage = onMessage,
                    onClose = { showFaceRegister = false }
                )
            }
        }
    }
}
