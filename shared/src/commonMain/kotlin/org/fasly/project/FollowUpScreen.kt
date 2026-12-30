package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.fasly.project.auth.canWriteDirectory
import org.fasly.project.data.DirectoryRow
import org.fasly.project.data.boysOf
import org.fasly.project.data.loadDirectory
import org.fasly.project.data.servantsOf

val FOLLOW_STATUSES = listOf(
    "call" to "مكالمة",
    "visit" to "زيارة منزل",
    "whatsapp" to "واتساب",
    "no_answer" to "لا يوجد رد",
    "other" to "أخرى"
)

internal fun followStatusLabel(value: String): String =
    FOLLOW_STATUSES.firstOrNull { it.first == value }?.second ?: value

data class FollowLog(
    val id: String,
    val targetAssignmentId: String,
    val teacherAssignmentId: String,
    val status: String,
    val note: String,
    val date: String
)

private fun parseFollowLogs(data: JsonElement?): List<FollowLog> =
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

/** `/groups` payload -> teacher -> his boys, plus boy -> his group owner. */
private fun parseGroups(data: JsonElement?): Pair<Map<String, Set<String>>, Map<String, String>> {
    val byTeacher = mutableMapOf<String, Set<String>>()
    val owner = mutableMapOf<String, String>()
    val groups = (data as? JsonObject)?.list("groups").orEmpty()
    groups.forEach { group ->
        val teacher = group.s("teacher_id", "teacher_assignment_id")
        val ids = group.list("boys").mapNotNull { it.sOrNull("boy_id", "assignment_id") }.toSet()
        if (teacher.isNotBlank()) byTeacher[teacher] = ids
        if (teacher.isNotBlank()) {
            ids.forEach { boyId -> if (boyId !in owner) owner[boyId] = teacher }
        }
    }
    return byTeacher to owner
}

@Composable
private fun FuAction(
    text: String,
    onClick: () -> Unit,
    kind: String = "soft",
    enabled: Boolean = true
) {
    val bg = when (kind) {
        "primary" -> Navy
        "danger" -> DangerSoft
        else -> PrimarySoft
    }
    val fg = when (kind) {
        "primary" -> Color.White
        "danger" -> Danger
        else -> Navy
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) fg else fg.copy(alpha = 0.45f),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/**
 * الافتقاد — boys or servants: list the class roster with the logs recorded on
 * the chosen day, contact/location buttons and a quick log dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowUpScreen(
    ctx: AppCtx,
    canWrite: Boolean
) {
    val api = ctx.api
    val account = ctx.profile
    val classes = ctx.classes
    val selectedClassId = ctx.selectedClassId
    val scope = rememberCoroutineScope()
    var subject by remember { mutableStateOf("boys") }
    var date by remember { mutableStateOf(todayIso()) }
    var targets by remember { mutableStateOf<List<DirectoryRow>>(emptyList()) }
    var servants by remember { mutableStateOf<List<DirectoryRow>>(emptyList()) }
    var selectedTeacherId by remember { mutableStateOf("") }
    var groupsByTeacher by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var groupOwnerByBoy by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var logs by remember { mutableStateOf<List<FollowLog>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }
    var dialogTarget by remember { mutableStateOf<DirectoryRow?>(null) }
    var query by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var locationMenu by remember { mutableStateOf<DirectoryRow?>(null) }
    var locatingBoy by remember { mutableStateOf<DirectoryRow?>(null) }
    val locOverrides = remember { mutableStateMapOf<String, Pair<Double, Double>>() }

    val fetchLocation = rememberLocationFetcher { latitude, longitude ->
        val boy = locatingBoy
        locatingBoy = null
        if (boy != null) {
            if (latitude == null || longitude == null) {
                ctx.say("تعذر تحديد الموقع. تأكد من إذن الموقع.")
            } else {
                scope.launch {
                    val result = apiResult {
                        api.mutate(
                            "POST",
                            "/locations/boys/${boy.assignmentId}",
                            jsonObjectOf(
                                "latitude" to JsonPrimitive(latitude),
                                "longitude" to JsonPrimitive(longitude)
                            )
                        )
                    }
                    result.onSuccess {
                        locOverrides[boy.assignmentId] = latitude to longitude
                        ctx.say("تم تسجيل موقع البيت.")
                    }.onFailure { ctx.say(it.fsMessage("تعذر حفظ الموقع.")) }
                }
            }
        }
    }

    fun coordsOf(boy: DirectoryRow): Pair<Double, Double>? =
        locOverrides[boy.assignmentId]
            ?: (boy.latitude?.let { lat -> boy.longitude?.let { lng -> lat to lng } })

    suspend fun reload() {
        if (selectedClassId.isNullOrBlank()) {
            targets = emptyList()
            logs = emptyList()
            servants = emptyList()
            return
        }
        loading = true
        error = null
        try {
            val directory = loadDirectory(api, classes.map { it.id to it.name })
            val list = if (subject == "boys") directory.boysOf(selectedClassId)
            else directory.servantsOf(selectedClassId)
            servants = if (subject == "boys") directory.servantsOf(selectedClassId) else emptyList()
            if (subject == "boys") {
                val groupsData = runCatching {
                    api.request("GET", "/groups", mapOf("class_id" to selectedClassId)).data
                }.getOrNull()
                val (byTeacher, owner) = parseGroups(groupsData)
                groupsByTeacher = byTeacher
                groupOwnerByBoy = owner
            } else {
                groupsByTeacher = emptyMap()
                groupOwnerByBoy = emptyMap()
            }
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
    LaunchedEffect(selectedClassId) {
        selectedTeacherId = ""
    }

    val logsByTarget = logs.groupBy { it.targetAssignmentId }
    val visitorAssignmentId = account?.let { profile ->
        val preferred = profile.assignments.firstOrNull {
            it.roleKey in setOf("teacher", "admin", "general_admin", "super_admin", "abona")
        }
        preferred?.assignmentId ?: profile.teacherAssignmentId ?: profile.activeAssignment?.assignmentId
    }
    val canPickMentor = account?.canWriteDirectory() == true

    val visibleTargets = if (subject == "boys" && selectedTeacherId.isNotBlank()) {
        val groupIds = groupsByTeacher[selectedTeacherId]
        if (groupIds == null) targets else targets.filter { it.assignmentId in groupIds }
    } else {
        targets
    }
    val searchedTargets = if (query.isBlank()) visibleTargets else visibleTargets.filter { target ->
        matchesArabicSearch(target.fullName, query) ||
            matchesArabicSearch(target.phone, query) ||
            matchesArabicSearch(target.phone2, query)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Date picker box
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
        }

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

        if (subject == "boys" && servants.isNotEmpty()) {
            ChipRow {
                FsChip("كل الخدام", selectedTeacherId.isBlank(), { selectedTeacherId = "" })
                servants.forEach { servant ->
                    FsChip(
                        servant.fullName,
                        selectedTeacherId == servant.assignmentId,
                        { selectedTeacherId = servant.assignmentId }
                    )
                }
            }
        }

        SearchField(query, { query = it }, "ابحث بالاسم...")

        error?.let { MessageBanner(it, Danger) }
        if (selectedClassId.isNullOrBlank()) {
            Text("اختر فصلاً من القائمة أولاً.", color = Info)
        } else if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Spacer(Modifier.width(10.dp))
                Text("جاري تحميل القائمة...", color = Info)
            }
        } else {
            if (visibleTargets.isEmpty()) {
                Text("لا توجد أسماء في هذا الفصل.", color = Info)
            } else if (searchedTargets.isEmpty()) {
                Text("لا توجد نتائج.", color = Info)
            }
            searchedTargets.forEach { target ->
                val targetLogs = logsByTarget[target.assignmentId].orEmpty()
                val coords = coordsOf(target)
                val tel = target.phone.ifBlank { target.phone2 }
                val waPhone = target.phone.ifBlank { target.phone2 }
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
                                    color = Navy,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (target.phone.isNotBlank()) {
                                    Text(
                                        target.phone,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Info
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconGlyph(
                                icon = FsIcons.Pin,
                                label = if (coords == null) "موقع" else "خرائط",
                                onClick = { locationMenu = target },
                                size = 34.dp
                            )
                            if (tel.isNotBlank()) {
                                IconGlyph(
                                    icon = FsIcons.Phone,
                                    label = "اتصال",
                                    onClick = { openExternalUrl("tel:${tel.replace(" ", "")}") },
                                    tint = Teal,
                                    bg = PrimarySoft,
                                    size = 34.dp
                                )
                            }
                            if (waPhone.isNotBlank()) {
                                IconGlyph(
                                    icon = FsIcons.WhatsApp,
                                    label = "واتساب",
                                    onClick = { openExternalUrl(whatsappLink(waPhone)) },
                                    tint = Success,
                                    bg = SuccessSoft,
                                    size = 34.dp
                                )
                            }
                            IconGlyph(
                                icon = FsIcons.Eye,
                                label = "تفاصيل",
                                onClick = { ctx.push(Dest.BoyProfile(target.assignmentId, target.fullName)) },
                                size = 34.dp
                            )
                            if (canWrite) {
                                FuAction(
                                    if (targetLogs.isEmpty()) "تسجيل افتقاد" else "افتقاد جديد",
                                    onClick = { dialogTarget = target },
                                    kind = "primary"
                                )
                            }
                        }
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

    val locBoy = locationMenu
    if (locBoy != null) {
        val coords = coordsOf(locBoy)
        AlertDialog(
            onDismissRequest = { locationMenu = null },
            title = { Text(locBoy.fullName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (coords == null) "الموقع مش مسجل" else "الموقع مسجل ✓",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (coords == null) Info else Success
                    )
                    FsButton(
                        "عرض على خرائط جوجل",
                        enabled = coords != null,
                        onClick = {
                            val c = coords
                            if (c != null) {
                                openExternalUrl("https://www.google.com/maps/search/?api=1&query=${c.first},${c.second}")
                            }
                            locationMenu = null
                        },
                        kind = "soft",
                        modifier = Modifier.fillMaxWidth()
                    )
                    FsButton(
                        "تحديث الموقع الحالي",
                        onClick = {
                            locationMenu = null
                            locatingBoy = locBoy
                            fetchLocation()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { locationMenu = null }) { Text("إغلاق") }
            }
        )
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
                    FsDateField(
                        value = logDate,
                        onChange = { logDate = it },
                        label = "تاريخ الافتقاد",
                        minYear = 2020,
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
                        val credited = if (canPickMentor) {
                            selectedTeacherId
                                .ifBlank { groupOwnerByBoy[target.assignmentId].orEmpty() }
                                .ifBlank { visitorAssignmentId.orEmpty() }
                        } else {
                            visitorAssignmentId.orEmpty()
                        }
                        val visitorNumber = credited.toLongOrNull()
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
                                ctx.say("تم تسجيل افتقاد ${target.fullName}.")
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
