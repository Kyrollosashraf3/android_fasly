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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonElement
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

internal fun dashboardRows(data: JsonObject?): List<JsonObject> =
    data?.list("boys", "rows", "items", "teachers", "absent", "top", "students").orEmpty()

/* ==================================================== boys dashboard */

@Composable
fun BoysDashboardScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, ctx.selectedClassId, tab) {
        val query = buildMap {
            put("class_id", ctx.selectedClassId.orEmpty())
            put("date_mode", if (tab == 0) "season" else "week")
        }
        val result = apiResult { ctx.api.objOf("/dashboard/summary", query) }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل أداء الأولاد.") }
    }
    val kpi = kpiSource(data)
    val rows = dashboardRows(data)

    Column(Modifier.fillMaxSize()) {
        DashboardTop(ctx, "أداء الأولاد", ctx.selectedClass?.name ?: "مؤشرات الحضور والمواظبة",
            if (!ctx.isRoot) ({ ctx.pop() }) else null, { refresh += 1 })
        TabsBar(listOf("من بداية السنة", "آخر أسبوع"), tab, { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item {
                when {
                    error != null && data == null -> ErrorBox(error ?: "", onRetry = { refresh += 1 })
                    data == null -> LoadingBox()
                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("نسبة الحضور", "${formatNumber(kpi?.n("attendance"))}%", "📅", Primary, Modifier.weight(1f))
                            StatTile("حضور القداس", "${formatNumber(kpi?.n("liturgy"))}%", "⛪", Teal, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("عدد الأولاد", formatNumber(kpi?.i("boys")?.toDouble()), "👥", Purple, Modifier.weight(1f))
                            StatTile("جمع مسجلة", formatNumber(kpi?.i("sessions")?.toDouble()), "🗂️", Orange, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("تغطية الافتقاد", "${formatNumber(kpi?.n("follow"))}%", "💙", Pink, Modifier.weight(1f))
                            StatTile("متوسط الحضور", formatNumber(kpi?.n("avg_present")), "📈", Success, Modifier.weight(1f))
                        }
                    }
                }
            }
            if (rows.isNotEmpty()) {
                item { SectionHeader("تفاصيل الأولاد", "${rows.size}") }
                items(rows.take(60)) { row ->
                    val name = row.s("full_name", "big_name", "boy_name", "name").ifBlank { "ولد" }
                    val percent = row.n("percent", "attendance_percent", "attendance")
                    val absent = row.n("absent", "absences")
                    val boyId = row.sOrNull("boy_id", "assignment_id", "id")
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(
                            percent?.let { "حضور ${formatNumber(it)}%" },
                            absent?.let { "غياب ${formatNumber(it)}" },
                            row.sOrNull("class_name")
                        ).joinToString(" · "),
                        meta = row.sOrNull("note"),
                        leading = { Avatar(name, 40.dp) },
                        onClick = if (boyId != null && ctx.selectedClassId != null) {
                            ({ ctx.push(Dest.BoyProfile(boyId, name)) })
                        } else null,
                        trailing = if (boyId != null) {
                            { RoundGlyph("👁", onClick = { ctx.push(Dest.BoyProfile(boyId, name)) }, size = 32.dp) }
                        } else null
                    )
                }
                item {
                    SectionHeader("مراجعة اليوم", "فتح", { ctx.push(Dest.TodayCheck) })
                }
            } else if (data != null) {
                item { EmptyBox("مفيش تفاصيل", "الملخص متاح فوق، وتفاصيل الأولاد هتظهر لما تكون فيه بيانات.", "📊") }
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()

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
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult {
            ctx.api.objOf("/dashboard/summary", mapOf("class_id" to ctx.selectedClassId.orEmpty(), "date_mode" to "season"))
        }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل أداء الخدام.") }
    }
    val kpi = kpiSource(data)
    val rows = (data?.list("teachers", "rows", "items", "servants") ?: data?.o("teachers")?.list("rows", "items")).orEmpty()

    Column(Modifier.fillMaxSize()) {
        DashboardTop(ctx, "أداء الخدام", ctx.selectedClass?.name ?: "متابعة أداء الخدام",
            if (!ctx.isRoot) ({ ctx.pop() }) else null, { refresh += 1 })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item {
                when {
                    error != null && data == null -> ErrorBox(error ?: "", onRetry = { refresh += 1 })
                    data == null -> LoadingBox()
                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("عدد الخدام", formatNumber(kpi?.i("teachers", "servants")?.toDouble()), "🧑‍🏫", Primary, Modifier.weight(1f))
                            StatTile("نسبة المتابعة", "${formatNumber(kpi?.n("checks", "follow"))}%", "📋", Teal, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("حضور الافتقاد", "${formatNumber(kpi?.n("follow"))}%", "💙", Purple, Modifier.weight(1f))
                            StatTile("نسبة الحضور", "${formatNumber(kpi?.n("attendance"))}%", "📅", Orange, Modifier.weight(1f))
                        }
                    }
                }
            }
            if (rows.isNotEmpty()) {
                item { SectionHeader("تفاصيل الخدام", "${rows.size}") }
                items(rows.take(60)) { row ->
                    val name = row.s("full_name", "teacher_name", "name").ifBlank { "خادم" }
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(
                            row.sOrNull("class_name"),
                            row.n("percent", "checks_percent", "attendance")?.let { "نسبة ${formatNumber(it)}%" },
                            row.n("follow_ups_count", "follow_ups")?.let { "افتقاد ${formatNumber(it)}" }
                        ).joinToString(" · "),
                        meta = row.sOrNull("note"),
                        leading = { Avatar(name, 40.dp) }
                    )
                }
            } else if (data != null) {
                item { EmptyBox("مفيش تفاصيل خدام", "الملخص متاح فوق، وتفاصيل الخدام هتظهر لما تكون فيه بيانات.", "⭐") }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/* ============================================ follow-up performance */

@Composable
fun FollowUpPerformanceScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var period by remember { mutableStateOf("season") }
    var tab by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, ctx.selectedClassId, period) {
        val result = apiResult {
            val raw = ctx.api.request(
                "GET", "/dashboard/follow-up",
                mapOf("class_id" to ctx.selectedClassId.orEmpty(), "period" to period)
            ).data
            when (raw) {
                is kotlinx.serialization.json.JsonArray -> raw.objects()
                is JsonObject -> raw.list("rows", "teachers", "items", "servants", "boys")
                else -> emptyList()
            }
        }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل أداء الافتقاد.") }
    }
    val rows = data.orEmpty()

    Column(Modifier.fillMaxSize()) {
        DashboardTop(ctx, "أداء الافتقاد", ctx.selectedClass?.name ?: "نسب الافتقاد وأداء الخدام",
            if (!ctx.isRoot) ({ ctx.pop() }) else null, { refresh += 1 })
        TabsBar(listOf("الخدام", "الأولاد"), tab, { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                rows.isEmpty() -> item { EmptyBox("مفيش بيانات افتقاد", "لسه مفيش افتقاد مسجل في الفترة دي.", "💙") }
                else -> items(rows.take(60)) { row ->
                    val name = row.s("full_name", "teacher_name", "boy_name", "name").ifBlank { "—" }
                    val coverage = row.n("coverage", "follow_percent", "percent", "follow")
                    val count = row.i("follow_ups_count", "follow_ups", "count")
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(
                            coverage?.let { "التغطية ${formatNumber(it)}%" },
                            "افتقادات: ${formatNumber(count)}",
                            row.sOrNull("class_name")
                        ).joinToString(" · "),
                        leading = { Avatar(name, 40.dp) },
                        trailing = { FsBadge(if (coverage != null) "${formatNumber(coverage)}%" else "${formatNumber(count)}", Primary, PrimarySoft) }
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}
