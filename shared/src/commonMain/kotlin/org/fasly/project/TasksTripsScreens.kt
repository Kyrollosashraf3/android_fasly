package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.fasly.project.auth.canManageTasks
import org.fasly.project.auth.canManageTrips
import org.fasly.project.auth.canWriteRecitations
import org.fasly.project.data.DirectoryRow
import org.fasly.project.data.boysOf

/* ================================================================ tasks */

@Composable
fun TasksScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }
    val canManage = ctx.profile?.canManageTasks() == true

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult { ctx.api.listOf("/tasks", mapOf("class_id" to ctx.selectedClassId.orEmpty())) }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل المسابقات.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "المسابقات",
            subtitle = "المسابقات والتسميع",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
                if (canManage) {
                    RoundGlyph("＋", onClick = { editing = null; showForm = true }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                rows!!.isEmpty() -> item { EmptyBox("مفيش مسابقات", "أنشئ أول مسابقة.", "🏆") }
                else -> items(rows!!, key = { it.s("id") }) { row ->
                    val index = rows!!.indexOf(row)
                    PosterCard(
                        title = row.s("task_name", "name").ifBlank { "مسابقة" },
                        subtitle = listOfNotNull(
                            row.sOrNull("value")?.let { "$it طايو" },
                            row.sOrNull("created_at")?.take(10)?.let { "📅 ${formatDateAr(it)}" }
                        ).joinToString(" · " ).ifBlank { "اضغط لتسجيل التسميع والمستحقات" },
                        glyph = "🏆",
                        colors = PosterGradients[kotlin.math.abs(index + 1) % PosterGradients.size],
                        onClick = { ctx.push(Dest.TaskDetail(row.s("id"), row.s("task_name", "name"))) },
                        trailing = if (canManage) {
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RoundGlyph("✏️", onClick = { editing = row; showForm = true }, size = 30.dp, tint = Color.White, bg = Color.White.copy(alpha = 0.2f))
                                    RoundGlyph("🗑", onClick = { deleting = row }, size = 30.dp, tint = Color.White, bg = Color.White.copy(alpha = 0.2f))
                                }
                            }
                        } else null
                    )
                }
            }
        }
    }

    if (showForm) {
        TaskFormSheet(
            ctx = ctx,
            current = editing,
            onDismiss = { showForm = false },
            onSaved = { showForm = false; refresh += 1 }
        )
    }
    deleting?.let { row ->
        ConfirmDialog(
            "حذف المسابقة",
            "سيتم حذف «${row.s("task_name", "name")}». هل أنت متأكد؟",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/tasks/${row.s("id")}") }
                    if (result.isSuccess) { refresh += 1; ctx.say("تم الحذف.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحذف.") ?: "")
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskFormSheet(
    ctx: AppCtx,
    current: JsonObject?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(current?.s("task_name", "name").orEmpty()) }
    var value by remember { mutableStateOf(current?.sOrNull("value") ?: "") }
    var date by remember { mutableStateOf(current?.sOrNull("created_at")?.take(10) ?: todayIso()) }
    var classId by remember { mutableStateOf(current?.sOrNull("class_id") ?: ctx.selectedClassId.orEmpty()) }
    var status by remember { mutableStateOf(current?.sOrNull("status") ?: "active") }
    var showDatePicker by remember { mutableStateOf(false) }

    Sheet(if (current == null) "مسابقة جديدة" else "تعديل المسابقة", onDismiss = onDismiss) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("اسم المسابقة") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text("قيمة الطايو") },
            placeholder = { Text("مثال: 10") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Text("الفصل", style = MaterialTheme.typography.labelLarge, color = Navy)
        ChipRow {
            ctx.classes.forEach { klass ->
                FsChip(klass.name, classId == klass.id, { classId = klass.id })
            }
        }
        Text("تاريخ التسجيل", style = MaterialTheme.typography.labelLarge, color = Navy)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PrimarySoft)
                .clickable { showDatePicker = true }
                .padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            Text("📅 ${formatDateAr(date)}", style = MaterialTheme.typography.bodyMedium, color = Navy)
        }
        if (current != null) {
            Text("حالة المسابقة", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                FsChip("نشطة", status == "active", { status = "active" })
                FsChip("قديمة (متوقفة)", status == "inactive", { status = "inactive" })
            }
        }
        Spacer(Modifier.height(4.dp))
        FsButton(
            "حفظ",
            onClick = {
                val valueNumber = value.trim().toDoubleOrNull()
                if (name.isBlank()) { ctx.say("اكتب اسم المسابقة.") }
                else if (valueNumber == null || valueNumber < 0) { ctx.say("أدخل عدد طايو صحيح.") }
                else if (classId.isBlank()) { ctx.say("اختر الفصل.") }
                else {
                    scope.launch {
                        val body = jsonObjectOf(
                            "task_name" to jStr(name.trim()),
                            "value" to jOptNum(value),
                            "class_id" to jNum(classId),
                            "created_at" to jStr(date)
                        )
                        val result = apiResult {
                            if (current == null) ctx.api.mutate("POST", "/tasks", body)
                            else ctx.api.mutate("PATCH", "/tasks/${current.s("id")}", jsonObjectOf(
                                "task_name" to jStr(name.trim()),
                                "value" to jOptNum(value),
                                "class_id" to jNum(classId),
                                "created_at" to jStr(date),
                                "status" to jStr(status)
                            ))
                        }
                        if (result.isSuccess) { onSaved(); ctx.say("تم حفظ المسابقة.") }
                        else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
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
}

@Composable
fun TaskDetailScreen(ctx: AppCtx, taskId: String, taskTitle: String) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var pendingBoy by remember { mutableStateOf<DirectoryRow?>(null) }
    val (dir, _) = rememberDirectory(ctx)
    val canWrite = ctx.profile?.canWriteRecitations() == true

    LaunchedEffect(refresh, taskId) {
        val result = apiResult {
            val task = ctx.api.objOf("/tasks/$taskId")
            val values = ctx.api.listOf(
                "/task-values",
                mapOf("task_id" to taskId, "class_id" to ctx.selectedClassId.orEmpty())
            )
            task to values
        }
        result.onSuccess { (_, values) -> rows = values; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل المسابقة.") }
    }
    val values = rows.orEmpty()
    val registeredIds = values.mapNotNull { it.sOrNull("boy_assignment_id", "boy_id", "assignment_id") }.toSet()
    val classBoys = (dir ?: emptyList()).boysOf(ctx.selectedClassId)
    val candidates = classBoys.filter { it.assignmentId !in registeredIds }
    val receivedCount = values.count { it.b("received") }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = taskTitle.ifBlank { "المسابقة" },
            subtitle = "${values.size} مسجل · $receivedCount استلموا الطايو",
            onBack = { ctx.pop() },
            actions = {
                if (canWrite) RoundGlyph("＋", onClick = { adding = true }, tint = NavyDark, bg = Gold, size = 34.dp)
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                values.isEmpty() -> item { EmptyBox("لسه محدش سمّع", "اضغط ＋ لتسجيل أول ولد.", "🎤") }
                else -> items(values, key = { it.s("id") }) { row ->
                    val name = row.s("boy_name", "full_name").ifBlank { "ولد" }
                    val received = row.b("received")
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(
                            row.sOrNull("action_date", "date")?.let { "التاريخ: $it" },
                            row.sOrNull("teacher_name")?.let { "بواسطة $it" }
                        ).joinToString(" · "),
                        meta = if (received) "استلم الطايو ✓" else "لم يستلم الطايو بعد",
                        leading = { Avatar(name, 40.dp) },
                        trailing = if (canWrite) {
                            {
                                FsButton(
                                    if (received) "إلغاء" else "استلم",
                                    onClick = {
                                        scope.launch {
                                            val result = apiResult {
                                                ctx.api.mutate("PATCH", "/task-values/${row.s("id")}", jsonObjectOf("received" to jBool(!received)))
                                            }
                                            if (result.isSuccess) { refresh += 1 }
                                            else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر التحديث.") ?: "")
                                        }
                                    },
                                    kind = if (received) "outline" else "soft"
                                )
                            }
                        } else {
                            { FsBadge(if (received) "استلم" else "لم يستلم", if (received) Success else Info, if (received) SuccessSoft else Color(0xFFEDF0F7)) }
                        }
                    )
                }
            }
        }
    }

    if (adding) {
        var addQuery by remember { mutableStateOf("") }
        Sheet("تسجيل تسميع", onDismiss = { adding = false; pendingBoy = null }) {
            if (candidates.isEmpty()) {
                EmptyBox("كل الأولاد مسجلين", "مفيش أولاد متاحين للتسجيل في المسابقة دي.", "👌")
            } else {
                SearchField(addQuery, { addQuery = it }, "ابحث باسم الولد...")
                val filtered = candidates.filter { matchesArabicSearch(it.fullName, addQuery) }
                if (filtered.isEmpty()) {
                    EmptyBox("لا توجد نتائج", "جرّب اسم تاني.", "🔍")
                }
                filtered.take(60).forEach { boy ->
                    ListCard(
                        title = boy.fullName,
                        subtitle = boy.className.ifBlank { null },
                        onClick = { pendingBoy = boy },
                        leading = { Avatar(boy.fullName, 36.dp) },
                        trailing = { RoundGlyph("＋", onClick = { pendingBoy = boy }, size = 30.dp, tint = NavyDark, bg = Gold) }
                    )
                }

            }
        }
    }

    pendingBoy?.let { boy ->
        AlertDialog(
            onDismissRequest = { pendingBoy = null },
            title = { Text("استلم الطايو؟", color = Navy) },
            text = { Text("هل استلم ${boy.fullName} الطايو؟", color = Info) },
            confirmButton = {
                TextButton(onClick = {
                    pendingBoy = null
                    scope.launch {
                        val result = apiResult {
                            ctx.api.mutate(
                                "POST", "/task-values",
                                jsonObjectOf(
                                    "task_id" to jNum(taskId),
                                    "boy_assignment_id" to jNum(boy.assignmentId),
                                    "action_date" to jStr(todayIso()),
                                    "received" to jBool(true)
                                )
                            )
                        }
                        if (result.isSuccess) {
                            adding = false
                            refresh += 1
                            ctx.say("تم تسجيل ${boy.fullName} واستلم الطايو.")
                        } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر التسجيل.") ?: "")
                    }
                }) { Text("استلم", color = Success, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingBoy = null }) { Text("إلغاء", color = Info) }
                    TextButton(onClick = {
                        pendingBoy = null
                        scope.launch {
                            val result = apiResult {
                                ctx.api.mutate(
                                    "POST", "/task-values",
                                    jsonObjectOf(
                                        "task_id" to jNum(taskId),
                                        "boy_assignment_id" to jNum(boy.assignmentId),
                                        "action_date" to jStr(todayIso()),
                                        "received" to jBool(false)
                                    )
                                )
                            }
                            if (result.isSuccess) {
                                adding = false
                                refresh += 1
                                ctx.say("تم تسجيل ${boy.fullName} ولم يستلم الطايو.")
                            } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر التسجيل.") ?: "")
                        }
                    }) { Text("لم يستلم", color = Danger, fontWeight = FontWeight.Bold) }
                }
            }
        )
    }
}

/* ================================================================ trips */

private fun JsonObject.tripClassIds(): List<String> =
    (this["class_ids"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

private fun tripTypeLabel(target: String?): String =
    if (target == "teacher") "رحلة خدام" else "رحلة أولاد"

private fun summaryRowName(row: JsonObject): String =
    row.s("boy_name", "teacher_name", "full_name", "fullName").ifBlank { "مشترك" }

private fun summaryRowId(row: JsonObject): String =
    row.s("boy_id", "assignment_id", "teacher_id")

private fun subscriptionPersonId(row: JsonObject): String =
    row.s("boy_assignment_id", "boy_id", "teacher_assignment_id")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("active") }
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }
    val canManage = ctx.profile?.canManageTrips() == true || ctx.profile?.roleKey == "super_admin"
    val kind = if (tab == 0) "boys" else "servants"
    val wantedType = if (tab == 0) "boy" else "teacher"

    LaunchedEffect(refresh, tab, status, ctx.selectedClassId, ctx.churchId) {
        val result = apiResult {
            ctx.api.listOf(
                "/trips",
                mapOf(
                    "class_id" to if (tab == 0) ctx.selectedClassId.orEmpty() else "",
                    "target_type" to wantedType,
                    "status" to status
                )
            )
        }
        result.onSuccess { list ->
            rows = list.filter { (it.sOrNull("target_type") ?: "boy") == wantedType }
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل الرحلات.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "رحلتي",
            subtitle = if (status == "inactive") "الرحلات القديمة" else "رحلات الأولاد والخدام",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
                if (canManage) {
                    RoundGlyph("＋", onClick = { editing = null; showForm = true }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
            }
        )
        TabsBar(listOf("رحلات الأولاد", "رحلات الخدام"), tab, { tab = it; rows = null })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (tab == 0) item { ClassChips(ctx) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsChip("الرحلات النشطة", status == "active", { status = "active"; rows = null }, glyph = "🟢")
                    FsChip("الرحلات القديمة", status == "inactive", { status = "inactive"; rows = null }, glyph = "🕘")
                }
            }
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                rows!!.isEmpty() -> item {
                    EmptyBox(
                        if (status == "inactive") "مفيش رحلات قديمة" else "مفيش رحلات",
                        if (status == "inactive") "مفيش رحلات متوقفة." else "لسه مفيش رحلات مسجلة.",
                        "🚌"
                    )
                }
                else -> items(rows!!, key = { it.s("id") }) { row ->
                    val index = rows!!.indexOf(row)
                    val typeName = row.sOrNull("target_type") ?: wantedType
                    val classesText = if (typeName == "boy") {
                        val names = row.tripClassIds().mapNotNull { id -> ctx.classes.firstOrNull { it.id == id }?.name }
                        if (names.isNotEmpty()) "📚 ${names.joinToString("، ")}" else null
                    } else "🏛 كل فصول الكنيسة"
                    PosterCard(
                        title = row.s("trip_name", "name").ifBlank { "رحلة" },
                        subtitle = listOfNotNull(
                            tripTypeLabel(typeName),
                            row.sOrNull("created_at", "trip_date", "date")?.take(10)?.let { formatDateAr(it) }?.let { "📅 $it" },
                            row.sOrNull("cost", "price")?.let { "💰 $it جنيه" },
                            classesText
                        ).joinToString(" · ").ifBlank { "اضغط لعرض الاشتراكات" },
                        glyph = if (typeName == "teacher") "🧑‍🏫" else "🚌",
                        colors = PosterGradients[kotlin.math.abs(index + 3) % PosterGradients.size],
                        onClick = { ctx.push(Dest.TripDetail(row.s("id"), row.s("trip_name", "name"), kind)) },
                        trailing = if (canManage) {
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RoundGlyph("✏️", onClick = { editing = row; showForm = true }, size = 30.dp, tint = Color.White, bg = Color.White.copy(alpha = 0.2f))
                                    RoundGlyph("🗑", onClick = { deleting = row }, size = 30.dp, tint = Color.White, bg = Color.White.copy(alpha = 0.2f))
                                }
                            }
                        } else null
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    if (showForm) {
        TripFormSheet(
            ctx = ctx,
            current = editing,
            defaultType = wantedType,
            onDismiss = { showForm = false },
            onSaved = { showForm = false; refresh += 1 }
        )
    }
    deleting?.let { row ->
        ConfirmDialog(
            "حذف الرحلة",
            "سيتم حذف «${row.s("trip_name", "name")}». هل أنت متأكد؟",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/trips/${row.s("id")}") }
                    if (result.isSuccess) { refresh += 1; ctx.say("تم الحذف.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحذف.") ?: "")
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripFormSheet(
    ctx: AppCtx,
    current: JsonObject?,
    defaultType: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(current?.s("trip_name", "name").orEmpty()) }
    var cost by remember { mutableStateOf(current?.sOrNull("cost", "price") ?: "") }
    var date by remember { mutableStateOf(current?.sOrNull("created_at", "trip_date", "date")?.take(10) ?: todayIso()) }
    var type by remember { mutableStateOf(current?.sOrNull("target_type") ?: defaultType) }
    var status by remember { mutableStateOf(current?.sOrNull("status") ?: "active") }
    var selectedClasses by remember {
        mutableStateOf(
            current?.tripClassIds()?.toSet()
                ?.ifEmpty { listOfNotNull(current.sOrNull("class_id")).toSet() }
                ?: listOfNotNull(ctx.selectedClassId).toSet()
        )
    }
    var showDatePicker by remember { mutableStateOf(false) }

    Sheet(if (current == null) "رحلة جديدة" else "تعديل الرحلة", onDismiss = onDismiss) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("اسم الرحلة") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = cost,
            onValueChange = { cost = it },
            label = { Text("قيمة الاشتراك (جنيه)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Text("تاريخ التسجيل", style = MaterialTheme.typography.labelLarge, color = Navy)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PrimarySoft)
                .clickable { showDatePicker = true }
                .padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            Text("📅 ${formatDateAr(date)}", style = MaterialTheme.typography.bodyMedium, color = Navy)
        }
        Text("نوع الرحلة", style = MaterialTheme.typography.labelLarge, color = Navy)
        ChipRow {
            FsChip("أولاد", type == "boy", { type = "boy" })
            FsChip("خدام", type == "teacher", { type = "teacher" })
        }
        if (type == "boy") {
            Text("الفصول (اختار فصل أو أكثر)", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                ctx.classes.forEach { klass ->
                    FsChip(klass.name, klass.id in selectedClasses, {
                        selectedClasses = if (klass.id in selectedClasses) selectedClasses - klass.id else selectedClasses + klass.id
                    })
                }
            }
        } else {
            Text("رحلة الخدام لكل فصول الكنيسة.", style = MaterialTheme.typography.bodySmall, color = Info)
        }
        if (current != null) {
            Text("حالة الرحلة", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                FsChip("نشطة", status == "active", { status = "active" })
                FsChip("قديمة (متوقفة)", status == "inactive", { status = "inactive" })
            }
        }
        Spacer(Modifier.height(4.dp))
        FsButton(
            "حفظ",
            onClick = {
                val costValue = cost.trim().toDoubleOrNull()
                if (name.isBlank()) { ctx.say("اكتب اسم الرحلة.") }
                else if (costValue == null || costValue < 0) { ctx.say("أدخل قيمة صحيحة.") }
                else if (type == "boy" && selectedClasses.isEmpty()) { ctx.say("اختر فصل واحد على الأقل.") }
                else {
                    scope.launch {
                        val pairs = mutableListOf<Pair<String, JsonElement?>>(
                            "name" to jStr(name.trim()),
                            "cost" to jOptNum(cost),
                            "created_at" to jStr(date),
                            "target_type" to jStr(type)
                        )
                        if (current != null) pairs.add("status" to jStr(status))
                        if (type == "boy") {
                            val ids = selectedClasses.sortedBy { it.toIntOrNull() ?: 0 }
                            pairs.add("class_ids" to jsonArrayOf(ids.map { jNum(it) }))
                            pairs.add("class_id" to jNum(ids.first()))
                        }
                        val body = jsonObjectOf(*pairs.toTypedArray())
                        val result = apiResult {
                            if (current == null) ctx.api.mutate("POST", "/trips", body)
                            else ctx.api.mutate("PATCH", "/trips/${current.s("id")}", body)
                        }
                        if (result.isSuccess) { onSaved(); ctx.say("تم حفظ الرحلة.") }
                        else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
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
}

@Composable
fun TripDetailScreen(ctx: AppCtx, tripId: String, tripTitle: String, kind: String) {
    val scope = rememberCoroutineScope()
    var trip by remember { mutableStateOf<JsonObject?>(null) }
    var summary by remember { mutableStateOf<List<JsonObject>?>(null) }
    var subs by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var personRow by remember { mutableStateOf<JsonObject?>(null) }
    var showRegister by remember { mutableStateOf(false) }
    var registerInitial by remember { mutableStateOf<JsonObject?>(null) }
    var showStatement by remember { mutableStateOf(false) }
    val canManage = ctx.profile?.canManageTrips() == true || ctx.profile?.roleKey == "super_admin"
    val (dir, _) = rememberDirectory(ctx)

    LaunchedEffect(refresh, tripId) {
        val result = apiResult {
            val t = ctx.api.objOf("/trips/$tripId")
            val s = ctx.api.listOf("/subscriptions/trip/$tripId/summary")
            val p = ctx.api.listOf("/subscriptions/trip/$tripId")
            Triple(t, s, p)
        }
        result.onSuccess { (t, s, p) -> trip = t; summary = s; subs = p; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل الرحلة.") }
    }

    val isServantTrip = (trip?.sOrNull("target_type") ?: if (kind == "servants") "teacher" else "boy") == "teacher"
    // Only the people who already booked a place count in the list and the totals.
    val registered = summary.orEmpty().filter { it.b("registered") }
    val tripCost = trip?.n("cost") ?: 0.0
    val totalPaid = registered.sumOf { it.n("total_paid") ?: 0.0 }
    val expected = registered.size * tripCost
    val totalRemaining = kotlin.math.max(0.0, expected - totalPaid)
    val visible = registered.filter { matchesArabicSearch(summaryRowName(it), query) }

    val tripClasses = trip?.tripClassIds().orEmpty().ifEmpty { listOfNotNull(trip?.sOrNull("class_id")) }
    val candidates = (dir ?: emptyList()).filter { row ->
        if (!row.isActive) return@filter false
        val roleOk = if (isServantTrip) row.roleKey in setOf("teacher", "admin") else row.roleKey == "user"
        val classOk = if (isServantTrip) true else tripClasses.isEmpty() || row.classId in tripClasses
        roleOk && classOk
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = tripTitle.ifBlank { trip?.s("trip_name", "name") ?: "رحلة" },
            subtitle = listOfNotNull(
                tripTypeLabel(if (isServantTrip) "teacher" else "boy"),
                trip?.sOrNull("created_at", "trip_date", "date")?.take(10)?.let { formatDateAr(it) }
            ).joinToString(" · ").ifBlank { null },
            onBack = { ctx.pop() },
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                FsCard(gradient = PosterGradients[3], padding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isServantTrip) "🧑‍🏫" else "🚌", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(trip?.s("trip_name", "name") ?: tripTitle, style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text(
                                listOfNotNull(
                                    "التكلفة: ${formatNumber(tripCost)} جنيه",
                                    trip?.sOrNull("location")?.let { "المكان: $it" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("عدد المشتركين", "${registered.size}", "👥", Gold, Modifier.weight(1f))
                        StatTile("محصّل", formatNumber(totalPaid), "💰", Success, Modifier.weight(1f))
                        StatTile("متبقي", formatNumber(totalRemaining), "⏳", Danger, Modifier.weight(1f))
                    }
                    if (canManage) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FsButton("＋ اشتراك", onClick = { registerInitial = null; showRegister = true }, modifier = Modifier.weight(1f))
                            FsButton("كشف حساب", onClick = { showStatement = true }, kind = "soft", glyph = "📋", modifier = Modifier.weight(1f))
                        }
                    } else {
                        FsButton("كشف حساب", onClick = { showStatement = true }, kind = "soft", glyph = "📋", modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            item { SearchField(query, { query = it }, if (isServantTrip) "ابحث باسم الخادم..." else "ابحث باسم الولد...") }
            when {
                error != null && summary == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                summary == null -> item { LoadingBox() }
                registered.isEmpty() -> item { EmptyBox("مفيش اشتراكات", "لسه محدش اشترك في الرحلة دي.", "🎟️") }
                visible.isEmpty() -> item { EmptyBox("لا توجد نتائج", "جرّب اسم تاني.", "🔍") }
                else -> items(visible, key = { summaryRowId(it) }) { row ->
                    val name = summaryRowName(row)
                    val paid = row.n("total_paid") ?: 0.0
                    val remaining = row.n("remaining") ?: 0.0
                    val label = when {
                        remaining <= 0 -> "مكتمل"
                        paid <= 0 -> "حجز اسم"
                        else -> "جزئي"
                    }
                    ListCard(
                        title = name,
                        subtitle = "دفع: ${formatNumber(paid)} · متبقي: ${formatNumber(kotlin.math.max(0.0, remaining))}",
                        meta = label,
                        leading = { Avatar(name, 40.dp) },
                        onClick = { personRow = row },
                        trailing = if (canManage) {
                            {
                                RoundGlyph("＋", onClick = { registerInitial = row; showRegister = true }, size = 32.dp, tint = NavyDark, bg = Gold)
                            }
                        } else null
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    // Who paid how much, when, and to whom.
    personRow?.let { person ->
        val pid = summaryRowId(person)
        val name = summaryRowName(person)
        val paid = person.n("total_paid") ?: 0.0
        val remaining = person.n("remaining") ?: 0.0
        val history = subs.filter { subscriptionPersonId(it) == pid }
        Sheet("سجل $name", onDismiss = { personRow = null }) {
            FsCard(gradient = PosterGradients[3], padding = 18.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("دفع", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                        Text("${formatNumber(paid)} جنيه", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("متبقي", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                        Text("${formatNumber(kotlin.math.max(0.0, remaining))} جنيه", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    }
                }
            }
            Text("الحركات", style = MaterialTheme.typography.titleMedium, color = Navy)
            if (history.isEmpty()) {
                EmptyBox("مفيش حركات", "لسه مفيش دفعات مسجلة.", "📭")
            } else {
                history.forEach { sub ->
                    val recover = sub.s("type") == "recover"
                    val amount = sub.n("value") ?: 0.0
                    ListCard(
                        title = (if (recover) "سحب " else "دفع ") + "${formatNumber(amount)} جنيه",
                        subtitle = listOfNotNull(
                            sub.sOrNull("created_by_name")?.let { "بواسطة: $it" },
                            sub.sOrNull("note")?.let { "ملاحظة: $it" }
                        ).joinToString(" · ").ifBlank { if (recover) "استرداد" else "دفعة" },
                        meta = sub.sOrNull("created_at")?.take(10)?.let { "📅 ${formatDateAr(it)}" }
                    )
                }
            }
        }
    }

    if (showRegister) {
        RegisterSubscriptionSheet(
            ctx = ctx,
            tripId = tripId,
            tripCost = tripCost,
            isServantTrip = isServantTrip,
            candidates = candidates,
            summary = summary.orEmpty(),
            initial = registerInitial,
            onDismiss = { showRegister = false; registerInitial = null },
            onSaved = { refresh += 1 }
        )
    }

    if (showStatement) {
        val totals = linkedMapOf<String, Pair<String, Double>>()
        subs.forEach { sub ->
            val id = sub.sOrNull("created_by") ?: "unknown"
            val name = sub.sOrNull("created_by_name") ?: if (id == "unknown") "غير معروف" else "مستخدم #$id"
            val value = sub.n("value") ?: 0.0
            val delta = if (sub.s("type") == "recover") -value else value
            val prev = totals[id]
            totals[id] = (prev?.first ?: name) to ((prev?.second ?: 0.0) + delta)
        }
        val statementRows = totals.map { Triple(it.key, it.value.first, it.value.second) }
            .filter { it.third != 0.0 }
            .sortedByDescending { it.third }
        val grand = statementRows.sumOf { it.third }
        Sheet("كشف حساب الخدام", onDismiss = { showStatement = false }) {
            Text(
                "إجمالي المحصّل عبر الخدام: ${formatNumber(grand)} جنيه",
                style = MaterialTheme.typography.bodyMedium,
                color = Navy
            )
            if (statementRows.isEmpty()) {
                EmptyBox("مفيش دفعات", "لسه مفيش مبالغ مسجلة في الرحلة.", "📭")
            } else {
                statementRows.forEach { (_, name, total) ->
                    ListCard(
                        title = name,
                        subtitle = "المستلم: ${formatNumber(total)} جنيه",
                        leading = { Avatar(name, 38.dp) },
                        trailing = {
                            Text(
                                "${formatNumber(total)} ج",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (total < 0) Danger else Success
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RegisterSubscriptionSheet(
    ctx: AppCtx,
    tripId: String,
    tripCost: Double,
    isServantTrip: Boolean,
    candidates: List<DirectoryRow>,
    summary: List<JsonObject>,
    initial: JsonObject?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var pickedId by remember { mutableStateOf(initial?.let { summaryRowId(it) }) }
    var pickedName by remember { mutableStateOf(initial?.let { summaryRowName(it) } ?: "") }
    var query by remember { mutableStateOf(initial?.let { summaryRowName(it) } ?: "") }
    var type by remember { mutableStateOf("charge") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val personLabel = if (isServantTrip) "الخادم" else "الولد"
    val matches = if (query.isBlank() || (pickedId != null && query == pickedName)) emptyList()
    else candidates.filter { matchesArabicSearch(it.fullName, query) }.take(10)

    val summaryRow = summary.firstOrNull { summaryRowId(it) == pickedId }
    val paid = summaryRow?.n("total_paid") ?: 0.0
    val remaining = summaryRow?.n("remaining") ?: tripCost
    val charged = summaryRow?.n("total_charged") ?: 0.0
    val amountValue = amount.trim().toDoubleOrNull()
    val invalidAmount = amountValue == null || amountValue < 0 || (type == "recover" && amountValue <= 0)
    val overBalance = type == "charge" && amountValue != null && amountValue > remaining
    val overRecover = type == "recover" && amountValue != null && amountValue > charged

    Sheet(if (initial == null) "تسجيل اشتراك" else "تسجيل اشتراك — ${summaryRowName(initial)}", onDismiss = onDismiss) {
        SearchField(
            query,
            {
                query = it
                if (pickedId != null && it != pickedName) pickedId = null
            },
            "ابحث باسم $personLabel..."
        )
        matches.forEach { cand ->
            ListCard(
                title = cand.fullName,
                subtitle = cand.className.ifBlank { null },
                leading = { Avatar(cand.fullName, 36.dp) },
                onClick = {
                    pickedId = cand.assignmentId
                    pickedName = cand.fullName
                    query = cand.fullName
                },
                trailing = {
                    RoundGlyph("＋", onClick = {
                        pickedId = cand.assignmentId
                        pickedName = cand.fullName
                        query = cand.fullName
                    }, size = 30.dp, tint = NavyDark, bg = Gold)
                }
            )
        }
        if (pickedId != null) {
            FsCard(padding = 12.dp) {
                Text("المختار: $pickedName", style = MaterialTheme.typography.titleSmall, color = Navy)
                Text(
                    "دفع: ${formatNumber(paid)} جنيه · متبقي: ${formatNumber(kotlin.math.max(0.0, remaining))} جنيه · التكلفة: ${formatNumber(tripCost)} جنيه",
                    style = MaterialTheme.typography.bodySmall,
                    color = Info
                )
            }
            Text("نوع الحركة", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                FsChip("دفع", type == "charge", { type = "charge" })
                FsChip("سحب", type == "recover", { type = "recover" })
            }
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("المبلغ (جنيه)") },
                placeholder = { Text(if (type == "charge") "0 = حجز الاسم" else "") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("ملاحظة (اختياري)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            if (overBalance) {
                Text("المبلغ أكبر من الباقي عليه (${formatNumber(remaining)} جنيه).", style = MaterialTheme.typography.bodySmall, color = Danger)
            }
            if (overRecover) {
                Text("المبلغ أكبر من المدفوع مسبقاً (${formatNumber(charged)} جنيه).", style = MaterialTheme.typography.bodySmall, color = Danger)
            }
        } else if (query.isBlank()) {
            Text("اكتب اسم $personLabel في البحث واختاره.", style = MaterialTheme.typography.bodySmall, color = Info)
        } else if (matches.isEmpty()) {
            Text("لا يوجد $personLabel بهذا الاسم.", style = MaterialTheme.typography.bodySmall, color = Info)
        }
        FsButton(
            "تأكيد",
            onClick = {
                if (pickedId == null) { ctx.say("اختر $personLabel من القائمة.") }
                else if (invalidAmount) { ctx.say("أدخل مبلغ صحيح.") }
                else if (overBalance || overRecover) { ctx.say("المبلغ أكبر من المسموح.") }
                else if (!busy) {
                    busy = true
                    scope.launch {
                        val body = jsonObjectOf(
                            "trip_id" to jNum(tripId),
                            "boy_assignment_id" to jNum(pickedId.orEmpty()),
                            "type" to jStr(type),
                            "value" to jOptNum(amount),
                            "payment_type" to jStr("money"),
                            "note" to jStrOpt(note),
                            "date" to jStr(todayIso())
                        )
                        val result = apiResult { ctx.api.mutate("POST", "/subscriptions", body) }
                        busy = false
                        if (result.isSuccess) {
                            onSaved()
                            onDismiss()
                            ctx.say(if (type == "recover") "تم سحب المبلغ." else "تم تسجيل الدفعة.")
                        } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر تسجيل الاشتراك.") ?: "")
                    }
                }
            },
            enabled = pickedId != null && !invalidAmount && !overBalance && !overRecover,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/* ============================================================ birthdays */

private val BDAY_MONTHS = listOf(
    "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"
)

private fun bdayMonthName(month: String): String = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
).getOrNull(month.toIntOrNull()?.minus(1) ?: -1) ?: month

private fun isFemaleGender(raw: String): Boolean {
    val g = raw.trim().lowercase()
    return g == "f" || g == "female" || g.contains("انث") || g.contains("أنث") || g == "بنت" || g == "فتاة"
}

private fun isMaleGender(raw: String): Boolean {
    val g = raw.trim().lowercase()
    return g == "m" || g == "male" || g.contains("ذكر") || g == "ولد"
}

@Composable
fun BirthdaysScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var kind by remember { mutableStateOf("boys") }
    var window by remember { mutableStateOf("twoweek") }
    var month by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("") }
    var showCompetition by remember { mutableStateOf(false) }
    val (dir, _) = rememberDirectory(ctx)
    val canManageCompetition = ctx.profile?.canManageTasks() == true
    val canSeeServants = ctx.profile?.roleKey != "user" && ctx.profile?.roleKey != "teacher"
    val effectiveKind = if (kind == "teachers" && !canSeeServants) "boys" else kind

    LaunchedEffect(refresh, ctx.selectedClassId, ctx.churchId, effectiveKind, window, month) {
        val query = buildMap {
            put("kind", effectiveKind)
            put("class_id", ctx.selectedClassId.orEmpty())
            if (month.isNotBlank()) put("month", month) else put("window", if (window == "month") "month" else "twoweek")
        }
        val result = apiResult { ctx.api.objOf("/dashboard/birthdays", query) }
        result.onSuccess { data = it; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل أعياد الميلاد.") }
    }

    val allRows = data?.list("items", "boys", "rows").orEmpty()
    val genderById = (dir ?: emptyList()).associate { it.assignmentId to it.gender }
    val rows = allRows.filter { row ->
        when (gender) {
            "m" -> {
                val g = genderById[row.s("id")] ?: row.sOrNull("gender") ?: ""
                g.isBlank() || isMaleGender(g)
            }
            "f" -> {
                val g = genderById[row.s("id")] ?: row.sOrNull("gender") ?: ""
                isFemaleGender(g)
            }
            else -> true
        }
    }
    val classBoys = if (ctx.selectedClassId != null) {
        rows.filter { it.s("kind") == "boy" && it.s("class_id") == ctx.selectedClassId }
    } else emptyList()
    val canCreateCompetition = canManageCompetition && effectiveKind == "boys" && month.isNotBlank() &&
        ctx.selectedClassId != null && classBoys.isNotEmpty()

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "أعياد الميلاد",
            subtitle = data?.let { "${it.i("count")} مناسبة · " + if (month.isNotBlank()) "شهر ${bdayMonthName(month)}" else if (window == "month") "هذا الشهر" else "خلال أسبوعين" }
                ?: "مواليد قريبين",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                if (canCreateCompetition) {
                    RoundGlyph("🏆", onClick = { showCompetition = true }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ChurchChips(ctx) }
            item { ClassChips(ctx) }
            item {
                ChipRow {
                    FsChip("أولاد", effectiveKind == "boys", { kind = "boys" }, glyph = "👦")
                    if (canSeeServants) FsChip("خدام", effectiveKind == "teachers", { kind = "teachers" }, glyph = "🧑‍🏫")
                }
            }
            item {
                ChipRow {
                    FsChip("خلال أسبوعين", month.isBlank() && window == "twoweek", { month = ""; window = "twoweek" })
                    FsChip("هذا الشهر", month.isBlank() && window == "month", { month = ""; window = "month" })
                }
            }
            item {
                Text("الشهر", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("كل الشهور", month.isBlank(), { month = "" })
                    BDAY_MONTHS.forEach { m ->
                        FsChip(bdayMonthName(m), month == m, { month = if (month == m) "" else m })
                    }
                }
            }
            item {
                Text("النوع", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("الكل", gender.isBlank(), { gender = "" })
                    FsChip("ولد", gender == "m", { gender = "m" }, glyph = "👦")
                    FsChip("بنت", gender == "f", { gender = "f" }, glyph = "👧")
                }
            }
            if (canCreateCompetition) {
                item {
                    FsButton(
                        "إنشاء مسابقة (${classBoys.size} ولد)",
                        onClick = { showCompetition = true },
                        kind = "soft",
                        glyph = "🏆",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                data == null -> item { LoadingBox() }
                rows.isEmpty() -> item {
                    EmptyBox(
                        "مفيش أعياد ميلاد",
                        if (month.isNotBlank()) "مفيش مواليد في شهر ${bdayMonthName(month)}."
                        else if (window == "month") "مفيش مواليد الشهر ده."
                        else "مفيش مواليد خلال الفترة دي. جرّب «هذا الشهر» أو اختار شهر.",
                        "🎂"
                    )
                }
                else -> items(rows) { row ->
                    val name = row.s("name", "full_name", "big_name", "boy_name").ifBlank { "—" }
                    val isTeacher = row.s("kind") == "teacher"
                    val days = row.i("days_until")
                    val date = row.sOrNull("next_birthday", "birth_date", "date")?.take(10)
                    val age = row.i("age")
                    val countdown = when {
                        days == 0 -> "النهاردة 🎉"
                        days != null && days > 0 -> "بعد $days يوم"
                        days != null -> "فات ${kotlin.math.abs(days)} يوم"
                        else -> null
                    }
                    ListCard(
                        title = name + if (isTeacher) " · خادم" else "",
                        subtitle = listOfNotNull(
                            date?.let { "🎂 ${formatDateAr(it)}" },
                            age?.let { "يكمّل ${it + 1} سنة" },
                            row.sOrNull("servant_name")?.let { "الخادم: $it" },
                            row.sOrNull("class_name")
                        ).joinToString(" · "),
                        meta = listOfNotNull(
                            row.n("attendance_percent")?.let { "حضور ${formatNumber(it)}%" },
                            row.n("liturgy_percent")?.let { "قداس ${formatNumber(it)}%" },
                            countdown
                        ).joinToString(" · "),
                        leading = { Avatar(name, 42.dp) },
                        onClick = row.sOrNull("phone")?.takeIf { it.isNotBlank() }?.let { phone ->
                            { openExternalUrl(whatsappLink(phone)) }
                        }
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    if (showCompetition) {
        val className = ctx.classes.firstOrNull { it.id == ctx.selectedClassId }?.name.orEmpty()
        FormSheet(
            title = "إنشاء مسابقة أعياد ميلاد",
            fields = listOf(
                FormField("task_name", "اسم المسابقة", "اعياد ميلاد فصل $className لشهر ${bdayMonthName(month)}"),
                FormField("value", "قيمة الطايو", "50", number = true)
            ),
            submitLabel = "إنشاء وتسجيل ${classBoys.size} ولد",
            onDismiss = { showCompetition = false },
            onSubmit = { values ->
                scope.launch {
                    val valueNumber = values["value"]?.trim()?.toIntOrNull() ?: 50
                    val body = jsonObjectOf(
                        "kind" to jStr("birthday"),
                        "class_id" to jNum(ctx.selectedClassId),
                        "task_name" to jStr(values["task_name"].orEmpty().trim().ifBlank { "اعياد ميلاد فصل $className" }),
                        "value" to JsonPrimitive(valueNumber),
                        "boy_ids" to jsonArrayOf(classBoys.map { jNum(it.s("id")) })
                    )
                    val result = apiResult { ctx.api.mutate("POST", "/dashboard/competitions", body) }
                    if (result.isSuccess) {
                        showCompetition = false
                        refresh += 1
                        val registered = (result.getOrNull() as? JsonObject)?.i("registered") ?: classBoys.size
                        ctx.say("تمت إضافة المسابقة وتسجيل $registered ولد.")
                    } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر إنشاء المسابقة.") ?: "")
                }
            }
        )
    }
}
