package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.fasly.project.auth.canSeeServants
import org.fasly.project.auth.canWriteAttendance
import org.fasly.project.auth.canWriteBoys
import org.fasly.project.auth.canWriteFollowUp
import org.fasly.project.data.DirectoryRow
import org.fasly.project.data.boysOf
import org.fasly.project.data.loadDirectory

/* ============================================== attendance / follow / checks */

@Composable
private fun ClassPageShell(
    ctx: AppCtx,
    title: String,
    subtitle: String?,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = title,
            subtitle = subtitle ?: ctx.selectedClass?.name ?: "اختر الفصل",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null
        )
        if (ctx.classes.size > 1) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp)) {
                ClassChips(ctx)
            }
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
fun AttendancePage(ctx: AppCtx) {
    ClassPageShell(ctx, "الحضور", ctx.selectedClass?.name) {
        AttendanceScreen(
            api = ctx.api,
            selectedClassId = ctx.selectedClassId,
            canWrite = ctx.profile?.canWriteAttendance() == true,
            canAddPerson = ctx.profile?.canWriteBoys() == true,
            onAddPerson = { ctx.push(Dest.Person()) },
            onMessage = { ctx.say(it) }
        )
    }
}

@Composable
fun FollowUpPage(ctx: AppCtx) {
    ClassPageShell(ctx, "الافتقاد", ctx.selectedClass?.name) {
        FollowUpScreen(
            ctx = ctx,
            canWrite = ctx.profile?.canWriteFollowUp() == true
        )
    }
}

@Composable
fun ChecksPage(ctx: AppCtx) {
    ClassPageShell(ctx, "متابعة الخدام", ctx.selectedClass?.name) {
        ChecksScreen(
            api = ctx.api,
            classes = ctx.classes,
            selectedClassId = ctx.selectedClassId,
            canWrite = ctx.profile?.canWriteAttendance() == true,
            onMessage = { ctx.say(it) }
        )
    }
}

/* ======================================================= directory loader */

/** Loads the joined persons + assignments directory for a screen. */
@Composable
fun rememberDirectory(ctx: AppCtx, refresh: Int = 0): Pair<List<DirectoryRow>?, String?> {
    var rows by remember { mutableStateOf<List<DirectoryRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refresh, ctx.selectedClassId, ctx.churchId) {
        val result = apiResult {
            loadDirectory(ctx.api, ctx.classes.map { it.id to it.name })
        }
        result.onSuccess { rows = it; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل البيانات.") }
    }
    return rows to error
}

/* ============================================================= boys list */

@Composable
fun BoysListScreen(ctx: AppCtx) {
    var query by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    val (rows, error) = rememberDirectory(ctx, refresh)
    val boys = (rows ?: emptyList()).boysOf(ctx.selectedClassId)
        .filter {
            matchesArabicSearch(it.fullName, query) ||
                it.phone.contains(query.trim()) || it.zone.contains(query.trim())
        }
    val canAdd = ctx.profile?.canWriteBoys() == true

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الأولاد",
            subtitle = ctx.selectedClass?.name ?: "كل الفصول",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
                if (canAdd) {
                    RoundGlyph("＋", onClick = { ctx.push(Dest.Person(null)) }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item { SearchField(query, { query = it }, "ابحث باسم الولد أو التليفون...") }
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                boys.isEmpty() -> item { EmptyBox("مفيش أولاد", "لا يوجد أولاد في هذا الفصل.", "👦") }
                else -> items(boys, key = { it.assignmentId }) { boy ->
                    BoyRow(boy, onOpen = { ctx.push(Dest.BoyProfile(boy.assignmentId, boy.fullName)) })
                }
            }
        }
    }
}

/** Compact boy row: avatar, name, class/zone, eye action. */
@Composable
fun BoyRow(boy: DirectoryRow, onOpen: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    ListCard(
        title = boy.fullName.ifBlank { "بدون اسم" },
        subtitle = buildString {
            if (boy.className.isNotBlank()) append(boy.className)
            if (boy.zone.isNotBlank()) { if (isNotEmpty()) append(" · "); append(boy.zone) }
            if (boy.phone.isNotBlank()) { if (isNotEmpty()) append(" · "); append(boy.phone) }
        },
        onClick = onOpen,
        leading = { Avatar(boy.fullName, 42.dp) },
        trailing = trailing ?: {
            RoundGlyph("👁", onClick = onOpen, size = 34.dp, tint = Primary, bg = PrimarySoft)
        }
    )
}

/* ============================================================ boy profile */

@Composable
fun BoyProfileScreen(ctx: AppCtx, assignmentId: String, fullName: String) {
    var data by remember(assignmentId) { mutableStateOf<JsonObject?>(null) }
    var error by remember(assignmentId) { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var tick by remember { mutableStateOf(0) }
    var showPastYears by remember { mutableStateOf(false) }
    var pastYears by remember { mutableStateOf<List<JsonObject>?>(null) }
    var activeYear by remember { mutableStateOf<String?>(null) }
    var yearDetail by remember { mutableStateOf<JsonObject?>(null) }

    LaunchedEffect(assignmentId, tick) {
        loading = true
        val result = apiResult { ctx.api.objOf("/dashboard/boys/$assignmentId") }
        data = result.getOrNull()
        error = result.exceptionOrNull()?.fsMessage("تعذر تحميل ملف الولد.")
        loading = false
    }
    LaunchedEffect(showPastYears) {
        if (!showPastYears || pastYears != null) return@LaunchedEffect
        val result = apiResult { ctx.api.listOf("/promotions/past-years") }
        pastYears = result.getOrNull() ?: emptyList()
    }
    LaunchedEffect(activeYear) {
        val id = activeYear ?: return@LaunchedEffect
        yearDetail = null
        yearDetail = apiResult { ctx.api.objOf("/promotions/past-years/$id") }.getOrNull()
    }

    val boy = data?.o("boy")
    val name = boy?.s("boy_name", "full_name").orEmpty().ifBlank { fullName.ifBlank { "ملف الولد" } }
    val season = data?.o("season")

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = name,
            subtitle = boy?.sOrNull("servant_name")?.let { "الخادم: $it" } ?: ctx.selectedClass?.name,
            onBack = { ctx.pop() },
            actions = {
                RoundGlyph("↻", onClick = { tick += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        when {
            loading && data == null -> LoadingBox()
            error != null && data == null -> ErrorBox(error ?: "", onRetry = { tick += 1 })
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    FsCard(gradient = PosterGradients[0], padding = 18.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(name, 56.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2)
                                Text(
                                    listOfNotNull(
                                        boy?.sOrNull("age")?.let { "$it سنة" },
                                        boy?.sOrNull("zone"),
                                        boy?.sOrNull("phone")
                                    ).joinToString(" · ").ifBlank { "ملف الخدمة" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 2
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "${formatNumber(data?.n("percent") ?: season?.n("percent"))}%",
                                    style = MaterialTheme.typography.headlineMedium, color = Gold
                                )
                                Text("نسبة الحضور", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("حضر", formatNumber(data?.i("present") ?: 0), "✓", Success, Modifier.weight(1f))
                        StatTile("غاب", formatNumber(data?.i("absent") ?: 0), "✕", Danger, Modifier.weight(1f))
                        StatTile("إجمالي", formatNumber(data?.i("total") ?: 0), "Σ", Primary, Modifier.weight(1f))
                    }
                }
                item {
                    val fridays = (season?.list("fridays") ?: emptyList())
                        .dropWhile { it["present"] == null || it.s("present") == "null" }
                    FsCard {
                        Text("شيت الحضور من بداية السنة", style = MaterialTheme.typography.titleMedium, color = Navy)
                        if (fridays.isEmpty()) {
                            Text("لسه مفيش أيام حضور مسجلة.", style = MaterialTheme.typography.bodySmall, color = Info)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                fridays.forEach { day ->
                                    val raw = day["present"]
                                    val pending = raw == null || day.s("present") == "null"
                                    val present = day.b("present")
                                    val color = when {
                                        pending -> Color(0xFFE9ECF3)
                                        present -> Success
                                        else -> Danger
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(color.copy(alpha = if (pending) 1f else 0.14f))
                                                .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                when { pending -> "·"; present -> "✓"; else -> "✕" },
                                                color = if (pending) Info else color,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Text(day.s("date").takeLast(2), style = MaterialTheme.typography.labelSmall, color = Info)
                                    }
                                }
                            }
                        }
                    }
                }
                val notes = data?.list("notes").orEmpty()
                if (notes.isNotEmpty()) {
                    item {
                        FsCard {
                            Text("ملاحظات", style = MaterialTheme.typography.titleMedium, color = Navy)
                            notes.take(6).forEach { row ->
                                Text("• " + row.s("note", "text", "title"), style = MaterialTheme.typography.bodySmall, color = Info)
                            }
                        }
                    }
                }
                val followups = data?.list("followups").orEmpty()
                if (followups.isNotEmpty()) {
                    item { SectionHeader("الافتقاد", "${followups.size}") }
                    items(followups.take(20)) { row ->
                        val rawStatus = row.s("status", "kind")
                        val followDate = row.sOrNull("action_date", "date")
                        val teacherName = row.sOrNull("teacher_name")
                        ListCard(
                            title = followStatusLabel(rawStatus).ifBlank { "افتقاد" },
                            subtitle = row.s("note").ifBlank { null },
                            meta = listOfNotNull(
                                followDate?.let { formatDateAr(it) },
                                teacherName?.takeIf { it.isNotBlank() }?.let { "بواسطة $it" }
                            ).joinToString(" · "),
                            leading = { Avatar(teacherName.orEmpty().ifBlank { "خ" }, 36.dp) }
                        )
                    }
                }
                val tasks = data?.list("tasks").orEmpty()
                if (tasks.isNotEmpty()) {
                    item { SectionHeader("المسابقات", "${tasks.size}") }
                    items(tasks.take(20)) { row ->
                        ListCard(
                            title = row.s("task_name").ifBlank { "مسابقة" },
                            subtitle = "${formatNumber(row.i("value"))} طايو · ${row.s("date")}",
                            meta = if (row.b("received")) "استلم الطايو ✓" else "لم يستلم بعد",
                            leading = {
                                Box(
                                    Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(GoldSoft),
                                    contentAlignment = Alignment.Center
                                ) { Text("🏆", fontSize = 16.sp) }
                            }
                        )
                    }
                }
                val trips = data?.list("trips").orEmpty()
                if (trips.isNotEmpty()) {
                    item { SectionHeader("الرحلات", "${trips.size}") }
                    items(trips.take(20)) { row ->
                        ListCard(
                            title = row.s("trip_name").ifBlank { "رحلة" },
                            subtitle = row.sOrNull("date"),
                            meta = "حضر ✓",
                            leading = {
                                Box(
                                    Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(PrimarySoft),
                                    contentAlignment = Alignment.Center
                                ) { Text("🚌", fontSize = 16.sp) }
                            }
                        )
                    }
                }
                item {
                    FsCard(onClick = { showPastYears = !showPastYears }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🗂️", fontSize = 18.sp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("السنوات الماضية", style = MaterialTheme.typography.titleMedium, color = Navy)
                                Text("حضور وافتقاد ومسابقات وطايو لكل سنة سابقة", style = MaterialTheme.typography.bodySmall, color = Info)
                            }
                            Text(if (showPastYears) "⌃" else "⌄", color = Gold, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
                if (showPastYears) {
                    val personId = boy?.sOrNull("person_id")
                    item {
                        when {
                            pastYears == null -> LoadingBox(label = "جاري تحميل السنوات...")
                            pastYears!!.isEmpty() -> EmptyBox("مفيش سنوات ماضية", "لا توجد سنوات سابقة فيها بيانات.")
                            else -> ChipRow {
                                pastYears!!.forEach { year ->
                                    FsChip(year.s("name").ifBlank { year.s("id") }, activeYear == year.s("id"), {
                                        activeYear = if (activeYear == year.s("id")) null else year.s("id")
                                    })
                                }
                            }
                        }
                    }
                    if (activeYear != null) {
                        item {
                            val row = yearDetail?.list("rows")?.firstOrNull {
                                personId != null && it.s("person_id") == personId
                            }
                            when {
                                yearDetail == null -> LoadingBox(label = "جاري تحميل السنة...")
                                row == null -> EmptyBox("مفيش بيانات للسنة دي")
                                else -> FsCard {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatTile("حضور", "${formatNumber(row.n("attendance_percent"))}%", "✓", Success, Modifier.weight(1f))
                                        StatTile("قداس", "${formatNumber(row.n("liturgy_percent"))}%", "⛪", Teal, Modifier.weight(1f))
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatTile("افتقاد", formatNumber(row.i("follow_ups_count")), "💙", Purple, Modifier.weight(1f))
                                        StatTile("طايو", formatNumber(row.i("tokens_received")), "🎁", Orange, Modifier.weight(1f))
                                    }
                                    row.list("notes").take(4).forEach {
                                        Text("• ${it.s("note")}", style = MaterialTheme.typography.bodySmall, color = Info)
                                    }
                                    row.list("tasks").take(4).forEach {
                                        Text("🏆 ${it.s("task_name")} · ${it.s("date")}", style = MaterialTheme.typography.bodySmall, color = Info)
                                    }
                                    row.list("trips").take(4).forEach {
                                        Text("🚌 ${it.s("trip_name")} · ${it.s("date")}", style = MaterialTheme.typography.bodySmall, color = Info)
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }
}

/* ============================================================== reveal */

/** Reveal card actions: WhatsApp, call and edit-data marker (no eye). */
@Composable
private fun RevealBoyActions(ctx: AppCtx, boy: DirectoryRow) {
    val canEdit = ctx.profile?.canWriteBoys() == true
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (boy.phone.isNotBlank()) {
            RoundGlyph(
                "💬",
                onClick = { openExternalUrl(whatsappLink(boy.phone)) },
                tint = Success,
                bg = SuccessSoft,
                size = 32.dp
            )
            RoundGlyph(
                "📞",
                onClick = { openExternalUrl("tel:${boy.phone.replace(" ", "")}") },
                tint = Teal,
                bg = PrimarySoft,
                size = 32.dp
            )
        }
        if (canEdit) {
            RoundGlyph(
                "✎",
                onClick = { ctx.push(Dest.Person(boy.personId, boy.assignmentId)) },
                tint = Gold,
                bg = GoldSoft,
                size = 32.dp
            )
        }
    }
}

@Composable
fun RevealScreen(ctx: AppCtx) {
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<DirectoryRow?>(null) }
    var rolling by remember { mutableStateOf(false) }
    val (rows, error) = rememberDirectory(ctx)
    val scope = rememberCoroutineScope()
    val candidates = (rows ?: emptyList()).boysOf(ctx.selectedClassId)
        .filter { matchesArabicSearch(it.fullName, query) }
    val canSeeServants = ctx.profile?.canSeeServants() == true
    var showTeachers by remember { mutableStateOf(false) }
    val teachers = (rows ?: emptyList()).filter {
        it.isActive && it.roleKey in setOf("teacher", "admin") &&
            (ctx.selectedClassId == null || it.classId == ctx.selectedClassId)
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "اكشفلي",
            subtitle = "اختيار عشوائي وملف الولد",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item {
                FsCard(gradient = PosterGradients[3], padding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("مين هيكشف النهاردة؟", style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text(
                                "${candidates.size} ولد جاهزين للاختيار العشوائي",
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                        FsButton(
                            if (rolling) "..." else "🎲 اختيار",
                            onClick = {
                                if (candidates.isEmpty() || rolling) return@FsButton
                                scope.launch {
                                    rolling = true
                                    repeat(8) {
                                        picked = candidates[kotlin.random.Random.nextInt(candidates.size)]
                                        delay(90)
                                    }
                                    picked = candidates[kotlin.random.Random.nextInt(candidates.size)]
                                    rolling = false
                                }
                            },
                            kind = "soft"
                        )
                    }
                }
            }
            picked?.let { boy ->
                item {
                    ListCard(
                        title = boy.fullName,
                        subtitle = "${boy.className} · ${boy.zone}",
                        meta = "اختيار عشوائي ✨ — اضغط لفتح الملف",
                        onClick = { ctx.push(Dest.BoyProfile(boy.assignmentId, boy.fullName)) },
                        leading = { Avatar(boy.fullName, 48.dp) },
                        trailing = { RevealBoyActions(ctx, boy) }
                    )
                }
            }
            item { SearchField(query, { query = it }, "ابحث عن ولد...") }
            if (canSeeServants) {
                item {
                    ChipRow {
                        FsChip("الأولاد", !showTeachers, { showTeachers = false }, glyph = "👦")
                        FsChip("الخدام", showTeachers, { showTeachers = true }, glyph = "🧑‍🏫")
                    }
                }
            }
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "") }
                rows == null -> item { LoadingBox() }
                showTeachers -> items(teachers, key = { it.assignmentId }) { t ->
                    ListCard(
                        title = t.fullName,
                        subtitle = "${t.className} · ${t.phone}",
                        leading = { Avatar(t.fullName, 42.dp) },
                        trailing = { FsBadge("خادم", Teal, SuccessSoft) }
                    )
                }
                candidates.isEmpty() -> item { EmptyBox("مفيش أولاد", "اختر فصلاً أو جرّب بحث تاني.") }
                else -> items(candidates, key = { it.assignmentId }) { boy ->
                    BoyRow(
                        boy,
                        onOpen = { ctx.push(Dest.BoyProfile(boy.assignmentId, boy.fullName)) },
                        trailing = { RevealBoyActions(ctx, boy) }
                    )
                }
            }
        }
    }
}
