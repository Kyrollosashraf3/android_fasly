package org.fasly.project

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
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
                            row.sOrNull("due_date")?.let { "آخر ميعاد $it" },
                            row.sOrNull("description")
                        ).joinToString(" · ").ifBlank { "اضغط لتسجيل التسميع والمستحقات" },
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
        val current = editing
        FormSheet(
            title = if (current == null) "مسابقة جديدة" else "تعديل المسابقة",
            fields = listOf(
                FormField("task_name", "اسم المسابقة", current?.s("task_name", "name").orEmpty()),
                FormField("value", "قيمة الطايو", current?.s("value").orEmpty(), number = true, hint = "مثال: 10"),
                FormField("due_date", "آخر ميعاد (YYYY-MM-DD)", current?.sOrNull("due_date").orEmpty()),
                FormField("description", "الوصف", current?.sOrNull("description").orEmpty(), multiline = true),
                FormField(
                    "class_id", "الفصل", current?.sOrNull("class_id") ?: ctx.selectedClassId.orEmpty(),
                    options = ctx.classes.map { it.id to it.name }
                )
            ),
            onDismiss = { showForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "task_name" to jStr(values["task_name"].orEmpty().trim()),
                        "value" to jOptNum(values["value"]),
                        "due_date" to jStrOpt(values["due_date"]),
                        "description" to jStrOpt(values["description"]),
                        "class_id" to jOptNum(values["class_id"] ?: ctx.selectedClassId)
                    )
                    val result = apiResult {
                        if (current == null) ctx.api.mutate("POST", "/tasks", body)
                        else ctx.api.mutate("PATCH", "/tasks/${current.s("id")}", body)
                    }
                    if (result.isSuccess) { showForm = false; refresh += 1; ctx.say("تم حفظ المسابقة.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                }
            }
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

@Composable
fun TaskDetailScreen(ctx: AppCtx, taskId: String, taskTitle: String) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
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
        Sheet("تسجيل تسميع", onDismiss = { adding = false }) {
            if (candidates.isEmpty()) {
                EmptyBox("كل الأولاد مسجلين", "مفيش أولاد متاحين للتسجيل في المسابقة دي.", "👌")
            } else {
                candidates.take(60).forEach { boy ->
                    ListCard(
                        title = boy.fullName,
                        subtitle = boy.className,
                        onClick = {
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
                        },
                        leading = { Avatar(boy.fullName, 36.dp) },
                        trailing = { RoundGlyph("＋", onClick = {}, size = 30.dp, tint = NavyDark, bg = Gold) }
                    )
                }
            }
        }
    }
}

/* ================================================================ trips */

@Composable
fun TripsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }
    val canManage = ctx.profile?.canManageTrips() == true || ctx.profile?.roleKey == "super_admin"
    val kind = if (tab == 0) "boys" else "servants"

    LaunchedEffect(refresh, tab, ctx.selectedClassId) {
        val result = apiResult {
            ctx.api.listOf(
                "/trips",
                mapOf(
                    "class_id" to ctx.selectedClassId.orEmpty(),
                    "target_type" to if (tab == 0) "boy" else "teacher"
                )
            )
        }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الرحلات.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "رحلتي",
            subtitle = "رحلات الأولاد والخدام",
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
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                rows!!.isEmpty() -> item { EmptyBox("مفيش رحلات", "لسه مفيش رحلات مسجلة.", "🚌") }
                else -> items(rows!!, key = { it.s("id") }) { row ->
                    val index = rows!!.indexOf(row)
                    PosterCard(
                        title = row.s("trip_name", "name").ifBlank { "رحلة" },
                        subtitle = listOfNotNull(
                            row.sOrNull("trip_date", "date")?.let { "📅 $it" },
                            row.sOrNull("cost", "price")?.let { "💰 $it" },
                            row.sOrNull("location", "place")
                        ).joinToString(" · ").ifBlank { "اضغط لعرض الاشتراكات" },
                        glyph = "🚌",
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
        }
    }

    if (showForm) {
        val current = editing
        FormSheet(
            title = if (current == null) "رحلة جديدة" else "تعديل الرحلة",
            fields = listOf(
                FormField("trip_name", "اسم الرحلة", current?.s("trip_name", "name").orEmpty()),
                FormField("trip_date", "التاريخ (YYYY-MM-DD)", current?.sOrNull("trip_date", "date").orEmpty()),
                FormField("cost", "التكلفة", current?.sOrNull("cost", "price").orEmpty(), number = true),
                FormField("location", "المكان", current?.sOrNull("location", "place").orEmpty()),
                FormField(
                    "class_id", "الفصل", current?.sOrNull("class_id") ?: ctx.selectedClassId.orEmpty(),
                    options = ctx.classes.map { it.id to it.name }
                )
            ),
            onDismiss = { showForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "trip_name" to jStr(values["trip_name"].orEmpty().trim()),
                        "trip_date" to jStrOpt(values["trip_date"]),
                        "cost" to jOptNum(values["cost"]),
                        "location" to jStrOpt(values["location"]),
                        "target_type" to jStr(if (tab == 0) "boy" else "teacher"),
                        "class_id" to jOptNum(values["class_id"] ?: ctx.selectedClassId)
                    )
                    val result = apiResult {
                        if (current == null) ctx.api.mutate("POST", "/trips", body)
                        else ctx.api.mutate("PATCH", "/trips/${current.s("id")}", body)
                    }
                    if (result.isSuccess) { showForm = false; refresh += 1; ctx.say("تم حفظ الرحلة.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                }
            }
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

@Composable
fun TripDetailScreen(ctx: AppCtx, tripId: String, tripTitle: String, kind: String) {
    val scope = rememberCoroutineScope()
    var trip by remember { mutableStateOf<JsonObject?>(null) }
    var summary by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var paying by remember { mutableStateOf<JsonObject?>(null) }
    val canManage = ctx.profile?.canManageTrips() == true || ctx.profile?.roleKey == "super_admin"

    LaunchedEffect(refresh, tripId) {
        val result = apiResult {
            val t = ctx.api.objOf("/trips/$tripId")
            val s = runCatching { ctx.api.listOf("/subscriptions/trip/$tripId/summary") }.getOrDefault(emptyList())
            t to s
        }
        result.onSuccess { (t, s) -> trip = t; summary = s; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل الرحلة.") }
    }
    val rows = summary.orEmpty()
    val totalPaid = rows.sumOf { it.n("total_paid") ?: 0.0 }
    val totalRemaining = rows.sumOf { it.n("remaining") ?: 0.0 }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = tripTitle.ifBlank { trip?.s("trip_name", "name") ?: "رحلة" },
            subtitle = trip?.sOrNull("trip_date") ?: (if (kind == "servants") "رحلة خدام" else "رحلة أولاد"),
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
                        Text("🚌", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(trip?.s("trip_name", "name") ?: tripTitle, style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text(
                                listOfNotNull(
                                    trip?.sOrNull("cost")?.let { "التكلفة: $it" },
                                    trip?.sOrNull("location")?.let { "المكان: $it" },
                                    trip?.sOrNull("description")
                                ).joinToString(" · ").ifBlank { "تفاصيل الرحلة والاشتراكات" },
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("عدد المشتركين", "${rows.size}", "👥", Gold, Modifier.weight(1f))
                        StatTile("محصّل", formatNumber(totalPaid), "💰", Success, Modifier.weight(1f))
                        StatTile("متبقي", formatNumber(totalRemaining), "⏳", Danger, Modifier.weight(1f))
                    }
                }
            }
            when {
                error != null && summary == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                summary == null -> item { LoadingBox() }
                rows.isEmpty() -> item { EmptyBox("مفيش اشتراكات", "لسه محدش اشترك في الرحلة دي.", "🎟️") }
                else -> items(rows, key = { it.s("boy_id", "assignment_id", "teacher_id") }) { row ->
                    val name = row.s("boy_name", "teacher_name", "full_name").ifBlank { "مشترك" }
                    val paid = row.n("total_paid") ?: 0.0
                    val remaining = row.n("remaining") ?: 0.0
                    ListCard(
                        title = name,
                        subtitle = "دفع: ${formatNumber(paid)} · متبقي: ${formatNumber(remaining)}",
                        meta = if (row.b("registered")) "مسجل ✓" else "غير مسجل",
                        leading = { Avatar(name, 40.dp) },
                        trailing = if (canManage) {
                            {
                                RoundGlyph("＋", onClick = { paying = row }, size = 32.dp, tint = NavyDark, bg = Gold)
                            }
                        } else null
                    )
                }
            }
        }
    }

    paying?.let { row ->
        val personId = row.s("boy_id", "assignment_id", "teacher_id")
        FormSheet(
            title = "تسجيل دفعة — ${row.s("boy_name", "teacher_name", "full_name")}",
            fields = listOf(
                FormField("value", "المبلغ", row.sOrNull("remaining") ?: "", number = true),
                FormField("note", "ملاحظة", "")
            ),
            submitLabel = "تسجيل الدفعة",
            onDismiss = { paying = null },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "trip_id" to jNum(tripId),
                        "boy_assignment_id" to jNum(personId),
                        "teacher_assignment_id" to jNum(personId),
                        "type" to jStr("payment"),
                        "value" to jOptNum(values["value"]),
                        "payment_type" to jStr("money"),
                        "note" to jStrOpt(values["note"]),
                        "date" to jStr(todayIso())
                    )
                    val result = apiResult { ctx.api.mutate("POST", "/subscriptions", body) }
                    if (result.isSuccess) { paying = null; refresh += 1; ctx.say("تم تسجيل الدفعة.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر تسجيل الدفعة.") ?: "")
                }
            }
        )
    }
}

/* ============================================================ birthdays */

@Composable
fun BirthdaysScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<Any?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult {
            val raw = ctx.api.request("GET", "/dashboard/birthdays", mapOf("class_id" to ctx.selectedClassId.orEmpty())).data
            raw
        }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل أعياد الميلاد.") }
    }

    val rows: List<JsonObject> = when (val d = data) {
        is kotlinx.serialization.json.JsonObject -> d.list("boys") + d.list("servants") + d.list("teachers") + d.list("items") + d.list("rows")
        is kotlinx.serialization.json.JsonArray -> d.objects()
        else -> emptyList()
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "أعياد الميلاد",
            subtitle = "مناسبات الشهر القادم",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                data == null -> item { LoadingBox() }
                rows.isEmpty() -> item { EmptyBox("مفيش أعياد ميلاد قريبة", "مفيش مناسبات في الفترة القادمة.", "🎂") }
                else -> items(rows) { row ->
                    val name = row.s("full_name", "big_name", "boy_name", "name").ifBlank { "—" }
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(
                            row.sOrNull("birth_date", "date")?.let { "🎂 $it" },
                            row.sOrNull("age")?.let { "يتم $it سنة" },
                            row.sOrNull("days_until")?.let { "بعد $it يوم" }
                        ).joinToString(" · "),
                        meta = row.sOrNull("class_name") ?: row.sOrNull("role_name"),
                        leading = {
                            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                Avatar(name, 42.dp)
                            }
                        }
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}
