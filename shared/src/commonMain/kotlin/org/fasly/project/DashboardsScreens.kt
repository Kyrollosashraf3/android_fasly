package org.fasly.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.fasly.project.auth.canSeeBoysDashboard

/* ======================================================== shared bits */

@Composable
internal fun DashboardTop(
    ctx: AppCtx,
    title: String,
    subtitle: String,
    onBack: (() -> Unit)?,
    onRefresh: () -> Unit
) {
    FsTopBar(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        actions = {
            RoundGlyph("↻", onClick = onRefresh, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
        }
    )
}

/** Pulls a KPI map from a summary-like payload (root or nested season). */
internal fun kpiSource(data: JsonObject?): JsonObject? =
    data?.o("season") ?: data?.o("kpis") ?: data?.o("summary") ?: data

private fun flattenGroups(groups: JsonObject?): List<JsonObject> =
    groups?.values?.flatMap { value -> (value as? JsonArray)?.objects().orEmpty() }.orEmpty()

private fun classLabels(ctx: AppCtx, data: JsonObject?): Map<String, String> {
    val raw = data?.o("scope")?.o("class_labels")
    val map = mutableMapOf<String, String>()
    ctx.classes.forEach { map[it.id] = it.name }
    raw?.forEach { (key, value) -> (value as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { map[key] = it } }
    return map
}

private fun groupEntries(groups: JsonObject?): List<Pair<String, List<JsonObject>>> =
    groups?.entries?.map { (id, value) -> id to (value as? JsonArray)?.objects().orEmpty() }.orEmpty()

private val DATE_MODES = listOf("last_friday" to "آخر جمعة", "season" to "من بداية السنة", "all" to "كل الفترة")

/* ==================================================== boys dashboard */

@Composable
fun BoysDashboardScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var channel by remember { mutableStateOf(0) }
    var dateMode by remember { mutableStateOf("season") }
    var gender by remember { mutableStateOf("") }
    var coverTab by remember { mutableStateOf("todo") }

    LaunchedEffect(refresh, ctx.selectedClassId, ctx.churchId, dateMode, gender) {
        val query = buildMap {
            put("class_id", ctx.selectedClassId.orEmpty())
            put("date_mode", dateMode)
            if (gender.isNotBlank()) put("gender", gender)
        }
        val result = apiResult { ctx.api.objOf("/dashboard/summary", query) }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل أداء الأولاد.") }
    }
    val counts = data?.o("counts")
    val att = data?.o("attendance")
    val follow = data?.o("follow")?.o("boys")
    val labels = classLabels(ctx, data)
    val channels = listOf(
        "نسبة الحضور", "منحنى الحضور", "افتقاد الأولاد", "متأخرون عن الاعتراف",
        "المواظبون", "غياب آخر جمعة", "الغياب المتكرر"
    )
    val classEntries = att?.o("by_class")?.entries.orEmpty()
        .mapNotNull { (cid, value) -> (value as? JsonObject)?.let { cid to it } }
        .filter { it.second.i("total") > 0 }
        .sortedByDescending { it.second.n("percent") ?: 0.0 }

    Column(Modifier.fillMaxSize()) {
        DashboardTop(
            ctx, "أداء الأولاد",
            data?.let { "${counts?.i("boys") ?: 0} ولد · ${counts?.i("fridays") ?: 0} جمعة مسجلة" } ?: "مؤشرات الحضور والمواظبة",
            if (!ctx.isRoot) ({ ctx.pop() }) else null, { refresh += 1 }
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
                    DATE_MODES.forEach { (value, label) ->
                        FsChip(label, dateMode == value, { dateMode = value })
                    }
                }
            }
            item {
                ChipRow {
                    FsChip("الكل", gender.isBlank(), { gender = "" })
                    FsChip("ولد", gender == "m", { gender = "m" }, glyph = "👦")
                    FsChip("بنت", gender == "f", { gender = "f" }, glyph = "👧")
                }
            }
            item {
                ChipRow {
                    channels.forEachIndexed { index, label ->
                        FsChip(label, channel == index, { channel = index })
                    }
                }
            }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                data == null -> item { LoadingBox() }
                else -> {
                    if (channel == 0) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("نسبة الحضور", "${formatNumber(att?.n("percent"))}%", "📅", Primary, Modifier.weight(1f))
                                    StatTile("حضور القداس", "${formatNumber(att?.n("liturgy_percent"))}%", "⛪", Teal, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("الأولاد", "${counts?.i("boys") ?: 0}", "👥", Purple, Modifier.weight(1f))
                                    StatTile("جمع مسجلة", "${counts?.i("fridays") ?: 0}", "🗂️", Orange, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("متوسط الحضور", "${att?.i("avg_present") ?: 0} من ${att?.i("boys") ?: 0}", "📈", Success, Modifier.weight(1f))
                                    StatTile("تغطية الافتقاد", "${follow?.i("done_count") ?: 0} / ${(follow?.i("done_count") ?: 0) + (follow?.i("todo_count") ?: 0)}", "💙", Pink, Modifier.weight(1f))
                                }
                            }
                        }
                        if (classEntries.isEmpty()) {
                            item { EmptyBox("مفيش تسجيل", "لا يوجد تسجيل بعد في الفترة المختارة.", "📊") }
                        } else {
                            item { SectionHeader("نسبة الحضور لكل فصل", "${classEntries.size}") }
                            items(classEntries, key = { "cls-" + it.first }) { (cid, row) ->
                                ListCard(
                                    title = labels[cid] ?: "فصل #$cid",
                                    subtitle = "${formatNumber(row.n("percent"))}% حضور · ${formatNumber(row.n("liturgy_percent"))}% قداس · متوسط ${row.i("avg_present")} من ${row.i("boys")} ولد",
                                    leading = { Avatar(labels[cid] ?: cid, 38.dp) },
                                    trailing = { FsBadge("${formatNumber(row.n("percent"))}%", Primary, PrimarySoft) }
                                )
                            }
                        }
                    }
                    if (channel == 1) {
                        val trend = data.list("boys_trend")
                        if (trend.isEmpty()) {
                            item { EmptyBox("مفيش جمعات", "لا توجد جمعات مسجلة بعد.", "📈") }
                        } else {
                            items(trend, key = { "tr-" + it.s("date") }) { point ->
                                ListCard(
                                    title = point.sOrNull("date")?.take(10)?.let { formatDateAr(it) } ?: "—",
                                    subtitle = "حاضر ${point.i("present")} · قداس ${point.i("liturgy")}",
                                    leading = { Text("📈", style = MaterialTheme.typography.titleLarge) }
                                )
                            }
                        }
                    }
                    if (channel == 2) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("تم افتقادهم", "${follow?.i("done_count") ?: 0}", "✅", Success, Modifier.weight(1f))
                                StatTile("لم يُفتقدوا", "${follow?.i("todo_count") ?: 0}", "⏳", Danger, Modifier.weight(1f))
                            }
                        }
                        item {
                            ChipRow {
                                FsChip("لم يُفتقدوا (${follow?.i("todo_count") ?: 0})", coverTab == "todo", { coverTab = "todo" })
                                FsChip("افتقدوا (${follow?.i("done_count") ?: 0})", coverTab == "done", { coverTab = "done" })
                            }
                        }
                        val groups = follow?.o(if (coverTab == "done") "done" else "todo")
                        val people = flattenGroups(groups)
                        if (people.isEmpty()) {
                            item {
                                EmptyBox(
                                    if (coverTab == "done") "لا يوجد افتقاد" else "تم افتقاد الكل",
                                    if (coverTab == "done") "لم يتم افتقاد أي ولد خلال الفترة." else "كل الأولاد تم افتقادهم.",
                                    "💙"
                                )
                            }
                        } else {
                            items(people, key = { "cov-" + it.s("boy_id") }) { boy ->
                                val name = boy.s("boy_name", "full_name", "name").ifBlank { "ولد" }
                                val boyId = boy.sOrNull("boy_id")
                                ListCard(
                                    title = name,
                                    subtitle = listOfNotNull(
                                        labels[boy.sOrNull("class_id").orEmpty()] ?: boy.sOrNull("class_name"),
                                        if (coverTab == "done") "افتقد ${boy.i("count")} مرة" else "لم يُفتقد بعد",
                                        boy.sOrNull("last")?.take(10)?.let { "آخر مرة ${formatDateAr(it)}" }
                                    ).joinToString(" · "),
                                    leading = { Avatar(name, 38.dp) },
                                    onClick = if (boyId != null) ({ ctx.push(Dest.BoyProfile(boyId, name)) }) else null,
                                    trailing = { RoundGlyph("👁", onClick = { if (boyId != null) ctx.push(Dest.BoyProfile(boyId, name)) }, size = 30.dp) }
                                )
                            }
                        }
                    }
                    if (channel == 3) {
                        val late = data.o("confession")?.o("boys")
                        val people = flattenGroups(late?.o("late"))
                        val lateCount = late?.i("late_count") ?: 0
                        item {
                            if (lateCount == 0) {
                                EmptyBox("لا يوجد متأخرون", "كل الأولاد اعترفوا خلال الفترة المختارة.", "✅")
                            } else {
                                Text("$lateCount ولد لم يعترفوا خلال الفترة المختارة.", style = MaterialTheme.typography.bodyMedium, color = Navy)
                            }
                        }
                        items(people, key = { "late-" + it.s("boy_id") }) { boy ->
                            val name = boy.s("boy_name", "full_name", "name").ifBlank { "ولد" }
                            val boyId = boy.sOrNull("boy_id")
                            ListCard(
                                title = name,
                                subtitle = listOfNotNull(
                                    labels[boy.sOrNull("class_id").orEmpty()] ?: boy.sOrNull("class_name"),
                                    boy.sOrNull("last_visit_date")?.take(10)?.let { "آخر اعتراف ${formatDateAr(it)}" } ?: "لم يعترف بعد",
                                    boy.i("days")?.let { "منذ $it يوم" }
                                ).joinToString(" · "),
                                leading = { Avatar(name, 38.dp) },
                                onClick = if (boyId != null) ({ ctx.push(Dest.BoyProfile(boyId, name)) }) else null
                            )
                        }
                    }
                    if (channel == 4) {
                        val people = flattenGroups(data.o("streaks"))
                        if (people.isEmpty()) {
                            item { EmptyBox("لا يوجد مواظبون", "لا أحد وصل عدد الجمع المتواصلة المطلوب.", "⭐") }
                        } else {
                            items(people, key = { "streak-" + it.s("boy_id") }) { boy ->
                                val name = boy.s("boy_name", "full_name", "name").ifBlank { "ولد" }
                                val boyId = boy.sOrNull("boy_id")
                                ListCard(
                                    title = name,
                                    subtitle = listOfNotNull(
                                        labels[boy.sOrNull("class_id").orEmpty()] ?: boy.sOrNull("class_name"),
                                        "مواظب ${boy.i("streak")} جمعات"
                                    ).joinToString(" · "),
                                    leading = { Avatar(name, 38.dp) },
                                    onClick = if (boyId != null) ({ ctx.push(Dest.BoyProfile(boyId, name)) }) else null,
                                    trailing = { FsBadge("${boy.i("streak")} جمع", Gold, GoldSoft) }
                                )
                            }
                        }
                    }
                    if (channel == 5) {
                        val lastFri = data.o("last_friday")
                        val people = flattenGroups(lastFri?.o("by_class"))
                        item {
                            Text(
                                lastFri?.sOrNull("date")?.take(10)?.let { "آخر جمعة: ${formatDateAr(it)} · حاضر ${lastFri.i("present_count")} · غائب ${lastFri.i("absent_count")}" }
                                    ?: "لم يتم تسجيل أي حضور حتى الآن.",
                                style = MaterialTheme.typography.bodyMedium, color = Navy
                            )
                        }
                        if (lastFri?.sOrNull("date") == null) {
                            item { EmptyBox("لا يوجد تسجيل", "لا يوجد تسجيل بعد.", "📅") }
                        } else if (people.isEmpty()) {
                            item { EmptyBox("لا يوجد غياب", "الكل كان حاضرًا في آخر جمعة مسجلة.", "🎉") }
                        } else {
                            items(people, key = { "abs-" + it.s("boy_id") }) { boy ->
                                val name = boy.s("boy_name", "full_name", "name").ifBlank { "ولد" }
                                val boyId = boy.sOrNull("boy_id")
                                ListCard(
                                    title = name,
                                    subtitle = listOfNotNull(
                                        labels[boy.sOrNull("class_id").orEmpty()] ?: boy.sOrNull("class_name"),
                                        "غائب"
                                    ).joinToString(" · "),
                                    leading = { Avatar(name, 38.dp) },
                                    onClick = if (boyId != null) ({ ctx.push(Dest.BoyProfile(boyId, name)) }) else null,
                                    trailing = { FsBadge("غائب", Danger, DangerSoft) }
                                )
                            }
                        }
                    }
                    if (channel == 6) {
                        val people = flattenGroups(data.o("frequent_absent"))
                        if (people.isEmpty()) {
                            item { EmptyBox("لا يوجد غياب متكرر", "لا أحد غاب أكثر من الحد المحدد.", "✅") }
                        } else {
                            items(people, key = { "freq-" + it.s("boy_id") }) { boy ->
                                val name = boy.s("boy_name", "full_name", "name").ifBlank { "ولد" }
                                val boyId = boy.sOrNull("boy_id")
                                ListCard(
                                    title = name,
                                    subtitle = labels[boy.sOrNull("class_id").orEmpty()] ?: boy.sOrNull("class_name"),
                                    leading = { Avatar(name, 38.dp) },
                                    onClick = if (boyId != null) ({ ctx.push(Dest.BoyProfile(boyId, name)) }) else null,
                                    trailing = { FsBadge("غياب ${boy.i("absent_count")}", Danger, DangerSoft) }
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/* ================================================= today check */

@Composable
fun TodayCheckScreen(ctx: AppCtx) {
    var tasks by remember { mutableStateOf<List<JsonObject>?>(null) }
    var taskId by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult {
            ctx.api.listOf("/dashboard/today-check/tasks", mapOf("class_id" to ctx.selectedClassId.orEmpty()))
        }
        result.onSuccess { tasks = it; error = null; if (taskId == null) taskId = it.firstOrNull()?.sOrNull("id", "task_id") }
            .onFailure { error = it.fsMessage("تعذر تحميل المهام.") }
    }
    LaunchedEffect(taskId, ctx.selectedClassId, refresh) {
        val id = taskId ?: return@LaunchedEffect
        rows = null
        val result = apiResult {
            ctx.api.listOf("/dashboard/today-check", mapOf("class_id" to ctx.selectedClassId.orEmpty(), "task_id" to id))
        }
        result.onSuccess { rows = it }.onFailure { error = it.fsMessage("تعذر تحميل المراجعة.") }
    }

    Column(Modifier.fillMaxSize()) {
        DashboardTop(ctx, "مراجعة اليوم", "متابعة حفظ المسابقات", { ctx.pop() }, { refresh += 1 })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item {
                when {
                    error != null && tasks == null -> ErrorBox(error ?: "", onRetry = { refresh += 1 })
                    tasks == null -> LoadingBox()
                    tasks!!.isEmpty() -> EmptyBox("مفيش مهام مراجعة", "لسه مفيش مهام لليوم.", "📋")
                    else -> ChipRow {
                        tasks!!.forEach { t ->
                            FsChip(t.s("task_name", "name").ifBlank { "مهمة #${t.s("id", "task_id")}" }, taskId == t.s("id", "task_id"), {
                                taskId = t.s("id", "task_id")
                            })
                        }
                    }
                }
            }
            if (taskId != null) {
                item {
                    FsButton(
                        "تنزيل شيت Excel",
                        onClick = {
                            scope.launch {
                                val failure = exportExcelToDevice(
                                    ctx.api, "/dashboard/today-check/export",
                                    mapOf(
                                        "class_id" to ctx.selectedClassId.orEmpty(),
                                        "task_id" to taskId.orEmpty(),
                                        "status" to "all",
                                        "gender" to "m"
                                    ),
                                    "today-check.xlsx"
                                )
                                ctx.say(failure ?: "تم تجهيز ملف الإكسل.")
                            }
                        },
                        kind = "soft",
                        glyph = "⬇",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            when {
                taskId != null && rows == null -> item { LoadingBox(label = "جاري تحميل المراجعة...") }
                rows?.isEmpty() == true -> item { EmptyBox("مفيش أولاد", "لا يوجد أولاد للمراجعة في المهمة دي.", "👦") }
                else -> items(rows.orEmpty()) { row ->
                    val name = row.s("full_name", "boy_name", "name").ifBlank { "ولد" }
                    val boyId = row.sOrNull("boy_id", "assignment_id", "id")
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(
                            row.sOrNull("class_name"),
                            row.sOrNull("status")?.let { "الحالة: $it" }
                        ).joinToString(" · "),
                        meta = row.sOrNull("note"),
                        leading = { Avatar(name, 40.dp) },
                        onClick = if (boyId != null && ctx.profile?.canSeeBoysDashboard() == true) {
                            ({ ctx.push(Dest.BoyProfile(boyId, name)) })
                        } else null,
                        trailing = if (boyId != null) {
                            { RoundGlyph("👁", onClick = { ctx.push(Dest.BoyProfile(boyId, name)) }, size = 32.dp) }
                        } else null
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/* ================================================== teachers dashboard */

@Composable
fun TeachersDashboardScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var dateMode by remember { mutableStateOf("season") }
    var view by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    val views = listOf("أداء الخدام", "أفضل الخدام", "متأخرون عن الاعتراف")

    LaunchedEffect(refresh, ctx.selectedClassId, ctx.churchId, dateMode) {
        val result = apiResult {
            ctx.api.objOf(
                "/dashboard/summary",
                mapOf("class_id" to ctx.selectedClassId.orEmpty(), "date_mode" to dateMode)
            )
        }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل أداء الخدام.") }
    }
    val counts = data?.o("counts")
    val servants = data?.list("servants").orEmpty()
    val filtered = if (search.isBlank()) servants
    else servants.filter { matchesArabicSearch(it.s("teacher_name", "full_name", "name"), search) }
    val totalChecks = servants.sumOf { it.i("checks") }
    val attendSum = servants.sumOf { it.i("attend") }
    val scoreSum = servants.sumOf { it.i("score") }
    val attendPct = if (totalChecks > 0) attendSum * 100.0 / totalChecks else 0.0
    val avgScore = if (totalChecks > 0) scoreSum.toDouble() / totalChecks else 0.0
    val labels = classLabels(ctx, data)

    Column(Modifier.fillMaxSize()) {
        DashboardTop(
            ctx, "أداء الخدام",
            data?.let { "${counts?.i("teachers") ?: 0} خادم · $totalChecks متابعة" } ?: "متابعة أداء الخدام",
            if (!ctx.isRoot) ({ ctx.pop() }) else null, { refresh += 1 }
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
                    DATE_MODES.forEach { (value, label) -> FsChip(label, dateMode == value, { dateMode = value }) }
                }
            }
            item {
                ChipRow {
                    views.forEachIndexed { index, label -> FsChip(label, view == index, { view = index }) }
                }
            }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                data == null -> item { LoadingBox() }
                else -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("خدام تمت متابعتهم", "${servants.size}", "🧑‍🏫", Primary, Modifier.weight(1f))
                                StatTile("حضور الخدام", "${formatNumber(attendPct)}%", "📅", Teal, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("اجتماع الخدام", "${servants.sumOf { it.i("teachers_meeting") }}", "🤝", Purple, Modifier.weight(1f))
                                StatTile("متوسط النقاط", "${(kotlin.math.round(avgScore * 10) / 10)} من 5", "⭐", Orange, Modifier.weight(1f))
                            }
                        }
                    }
                    if (view == 0) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                SearchField(search, { search = it }, "ابحث باسم الخادم...", Modifier.weight(1f))
                            }
                        }
                        item {
                            FsButton(
                                "تصدير الإكسل",
                                onClick = {
                                    scope.launch {
                                        val failure = exportExcelToDevice(
                                            ctx.api, "/dashboard/teachers/export",
                                            mapOf(
                                                "class_id" to ctx.selectedClassId.orEmpty(),
                                                "date_mode" to dateMode,
                                                "metric" to "all",
                                                "order" to "desc"
                                            ),
                                            "servants-details.xlsx"
                                        )
                                        ctx.say(failure ?: "تم تجهيز ملف الإكسل.")
                                    }
                                },
                                kind = "soft",
                                glyph = "⬇",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (servants.isEmpty()) {
                            item { EmptyBox("مفيش تفاصيل خدام", "مفيش متابعات خدام مسجلة في الفترة دي.", "⭐") }
                        } else if (filtered.isEmpty()) {
                            item { EmptyBox("لا توجد نتائج", "جرّب اسم تاني.", "🔍") }
                        } else {
                            item { SectionHeader("تفاصيل الخدام", "${filtered.size}") }
                            items(filtered, key = { "sv-" + it.s("teacher_id") }) { row ->
                                val name = row.s("teacher_name", "full_name", "name").ifBlank { "خادم" }
                                val checks = row.i("checks")
                                val score = row.i("score")
                                ListCard(
                                    title = name,
                                    subtitle = "حضور ${row.i("attend")}/$checks · قداس ${row.i("liturgy")} · افتقاد ${row.i("follow")} · تحضير ${row.i("prepare")} · اجتماع ${row.i("teachers_meeting")}",
                                    meta = listOfNotNull(
                                        labels[row.sOrNull("class_id").orEmpty()] ?: row.sOrNull("class_name"),
                                        "النقاط: $score من ${checks * 5}"
                                    ).joinToString(" · "),
                                    leading = { Avatar(name, 40.dp) },
                                    trailing = { FsBadge("$score نقطة", Gold, GoldSoft) }
                                )
                            }
                        }
                    }
                    if (view == 1) {
                        val top = data.list("top_servants")
                        if (top.isEmpty()) {
                            item { EmptyBox("لا توجد متابعات بعد", "سجّل متابعة الخدام أولًا لتظهر هنا.", "⭐") }
                        } else {
                            items(top, key = { "top-" + it.s("teacher_id") }) { row ->
                                val name = row.s("teacher_name", "full_name", "name").ifBlank { "خادم" }
                                ListCard(
                                    title = name,
                                    subtitle = labels[row.sOrNull("class_id").orEmpty()] ?: row.sOrNull("class_name"),
                                    leading = { Avatar(name, 40.dp) },
                                    trailing = { FsBadge("${row.i("score")} نقطة", Gold, GoldSoft) }
                                )
                            }
                        }
                    }
                    if (view == 2) {
                        val late = data.o("confession")?.o("servants")
                        val people = flattenGroups(late?.o("late"))
                        val lateCount = late?.i("late_count") ?: 0
                        item {
                            if (lateCount == 0) {
                                EmptyBox("لا يوجد متأخرون", "كل الخدام اعترفوا خلال الفترة المختارة.", "✅")
                            } else {
                                Text("$lateCount خادم لم يعترفوا خلال الفترة المختارة.", style = MaterialTheme.typography.bodyMedium, color = Navy)
                            }
                        }
                        items(people, key = { "tlate-" + it.s("teacher_id") }) { row ->
                            val name = row.s("teacher_name", "full_name", "name").ifBlank { "خادم" }
                            ListCard(
                                title = name,
                                subtitle = listOfNotNull(
                                    labels[row.sOrNull("class_id").orEmpty()] ?: row.sOrNull("class_name"),
                                    row.sOrNull("last_visit_date")?.take(10)?.let { "آخر اعتراف ${formatDateAr(it)}" } ?: "لم يعترف بعد",
                                    row.i("days")?.let { "منذ $it يوم" }
                                ).joinToString(" · "),
                                leading = { Avatar(name, 40.dp) }
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/* ============================================ follow-up performance */

@Composable
fun FollowUpPerformanceScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var period by remember { mutableStateOf("season") }
    var tab by remember { mutableStateOf(0) }
    var servantQuery by remember { mutableStateOf("") }
    var selectedServant by remember { mutableStateOf<JsonObject?>(null) }

    LaunchedEffect(refresh, ctx.selectedClassId, ctx.churchId, period) {
        val result = apiResult {
            ctx.api.objOf(
                "/dashboard/follow-up",
                mapOf("class_id" to ctx.selectedClassId.orEmpty(), "period" to period)
            )
        }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل أداء الافتقاد.") }
    }
    val totals = data?.o("totals")
    val servants = data?.list("servants").orEmpty()
    val ranking = data?.list("ranking").orEmpty()
    val filteredServants = if (servantQuery.isBlank()) servants
    else servants.filter { matchesArabicSearch(it.s("teacher_name", "full_name", "name"), servantQuery) }

    Column(Modifier.fillMaxSize()) {
        DashboardTop(
            ctx, "أداء الافتقاد",
            data?.o("scope")?.sOrNull("period_from")?.take(10)?.let { "نسبة الافتقاد من ${formatDateAr(it)}" } ?: "نسب الافتقاد وأداء الخدام",
            if (!ctx.isRoot) ({ ctx.pop() }) else null, { refresh += 1 }
        )
        TabsBar(listOf("الخدام", "الأولاد"), tab, { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ChurchChips(ctx) }
            item { ClassChips(ctx) }
            item {
                ChipRow {
                    FsChip("من بداية السنة", period == "season", { period = "season" })
                    FsChip("آخر شهر", period == "month", { period = "month" })
                    FsChip("آخر أسبوع", period == "week", { period = "week" })
                }
            }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                data == null -> item { LoadingBox() }
                else -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("نسبة الافتقاد", "${formatNumber(totals?.n("percent"))}%", "💙", Primary, Modifier.weight(1f))
                                StatTile("خدام افتقدوا", "${totals?.i("servants_active") ?: 0}/${totals?.i("servants") ?: 0}", "🧑‍🏫", Teal, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("أولاد لم يُفتقدوا", "${totals?.i("not_followed") ?: 0}", "⏳", Danger, Modifier.weight(1f))
                                StatTile("افتقادات مسجلة", "${totals?.i("followups") ?: 0}", "📋", Orange, Modifier.weight(1f))
                            }
                            Text(
                                "افتقد ${totals?.i("followed") ?: 0} · لم يُفتقد ${totals?.i("not_followed") ?: 0} · الكل ${totals?.i("boys") ?: 0} ولد" +
                                    ((totals?.i("servants_inactive") ?: 0).let { if (it > 0) " · $it خادم لم يفتقدوا بعد" else "" }),
                                style = MaterialTheme.typography.bodySmall,
                                color = Info
                            )
                        }
                    }
                    if (tab == 0) {
                        item { SearchField(servantQuery, { servantQuery = it }, "ابحث باسم الخادم...") }
                        if (servants.isEmpty()) {
                            item { EmptyBox("مفيش خدام", "مفيش خدام في النطاق ده.", "🧑‍🏫") }
                        } else if (filteredServants.isEmpty()) {
                            item { EmptyBox("لا توجد نتائج", "جرّب اسم تاني.", "🔍") }
                        } else {
                            items(filteredServants, key = { "fsv-" + it.s("teacher_id") }) { row ->
                                val name = row.s("teacher_name", "full_name", "name").ifBlank { "خادم" }
                                val active = row.b("active")
                                ListCard(
                                    title = name,
                                    subtitle = listOfNotNull(
                                        row.sOrNull("class_name"),
                                        "التغطية ${formatNumber(row.n("percent"))}% (${row.i("covered")} من ${row.i("group_size")})",
                                        "سجّل ${row.i("logged")} افتقاد"
                                    ).joinToString(" · "),
                                    meta = listOfNotNull(
                                        row.sOrNull("last")?.take(10)?.let { "آخر افتقاد ${formatDateAr(it)}" }
                                    ).joinToString(" · ").ifBlank { if (active) null else "لم يفتقد بعد" },
                                    leading = { Avatar(name, 40.dp) },
                                    onClick = { selectedServant = row },
                                    trailing = { FsBadge(if (active) "${row.i("logged")}" else "0", if (active) Success else Danger, if (active) SuccessSoft else DangerSoft) }
                                )
                            }
                        }
                    } else {
                        if (ranking.isEmpty()) {
                            item { EmptyBox("مفيش أولاد", "مفيش أولاد في النطاق ده.", "👦") }
                        } else {
                            items(ranking, key = { "rank-" + it.s("boy_id") }) { row ->
                                val name = row.s("boy_name", "full_name", "name").ifBlank { "ولد" }
                                val boyId = row.sOrNull("boy_id")
                                val followed = row.b("followed")
                                ListCard(
                                    title = name,
                                    subtitle = listOfNotNull(
                                        row.sOrNull("class_name"),
                                        if (followed) "افتقد ${row.i("count")} مرة" else "لم يُفتقد بعد",
                                        row.sOrNull("servant_name")?.let { "الخادم: $it" }
                                    ).joinToString(" · "),
                                    meta = listOfNotNull(
                                        row.sOrNull("last_date")?.take(10)?.let { "آخر افتقاد ${formatDateAr(it)}" },
                                        row.sOrNull("last_by_name")?.let { "بواسطة $it" }
                                    ).joinToString(" · ").ifBlank { null },
                                    leading = { Avatar(name, 40.dp) },
                                    onClick = if (boyId != null) ({ ctx.push(Dest.BoyProfile(boyId, name)) }) else null,
                                    trailing = { FsBadge(if (followed) "تم" else "لم يُفتقد", if (followed) Success else Danger, if (followed) SuccessSoft else DangerSoft) }
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    selectedServant?.let { servant ->
        val name = servant.s("teacher_name", "full_name", "name").ifBlank { "خادم" }
        val boys = servant.list("boys_inside") + servant.list("boys_outside")
        val history = boys.flatMap { boy ->
            val boyName = boy.s("boy_name", "full_name", "name")
            boy.list("history").map { entry ->
                Triple(boyName, entry, boy)
            }
        }.sortedByDescending { it.second.sOrNull("date").orEmpty() }
        Sheet("سجل افتقاد $name", onDismiss = { selectedServant = null }) {
            FsCard(padding = 12.dp) {
                Text(
                    "التغطية ${formatNumber(servant.n("percent"))}% · ${servant.i("covered")} من ${servant.i("group_size")} ولد في مجموعته · سجّل ${servant.i("logged")} افتقاد",
                    style = MaterialTheme.typography.bodyMedium, color = Navy
                )
                Text(
                    "داخل المجموعة ${servant.i("inside_count")} · خارج المجموعة ${servant.i("outside_count")}",
                    style = MaterialTheme.typography.bodySmall, color = Info
                )
            }
            if (history.isEmpty()) {
                EmptyBox("مفيش افتقادات", "الخادم ده مسجلش افتقاد في الفترة دي.", "💙")
            } else {
                Text("افتقاداته (${history.size})", style = MaterialTheme.typography.titleMedium, color = Navy)
                history.forEach { (boyName, entry, boy) ->
                    ListCard(
                        title = boyName.ifBlank { "ولد" },
                        subtitle = listOfNotNull(
                            entry.sOrNull("status")?.let { "الحالة: $it" },
                            entry.sOrNull("note")?.let { "ملاحظة: $it" }
                        ).joinToString(" · ").ifBlank { "افتقاد" },
                        meta = entry.sOrNull("date")?.take(10)?.let { "📅 ${formatDateAr(it)}" }
                            ?: boy.sOrNull("last_date")?.take(10)?.let { "📅 ${formatDateAr(it)}" },
                        leading = { Avatar(boyName, 36.dp) }
                    )
                }
            }
        }
    }
}
