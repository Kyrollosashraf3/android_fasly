package org.fasly.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import kotlinx.serialization.json.JsonObject
import org.fasly.project.auth.canWriteGroups
import org.fasly.project.auth.canWriteTeams
import org.fasly.project.data.DirectoryRow
import org.fasly.project.data.boysOf

/* =============================================================== groups */

@Composable
fun GroupsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var board by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var assignTo by remember { mutableStateOf<JsonObject?>(null) }
    val (rows, dirError) = rememberDirectory(ctx)
    val canWrite = ctx.profile?.canWriteGroups() == true

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult {
            ctx.api.objOf("/groups", mapOf("class_id" to ctx.selectedClassId.orEmpty()))
        }
        result.onSuccess { board = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل المجموعات.") }
    }
    val groups = board?.list("groups", "teachers").orEmpty()
    val unassigned = board?.list("unassigned").orEmpty()
    val allBoys = (rows ?: emptyList()).boysOf(ctx.selectedClassId)

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "مجموعة افتقاد",
            subtitle = ctx.selectedClass?.name ?: "توزيع الأولاد على الخدام",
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
            item {
                FsCard(gradient = PosterGradients[1], padding = 16.dp) {
                    Text("توزيع الافتقاد", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        "${allBoys.size} ولد · ${groups.size} خادم · ${unassigned.size} غير موزعين",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f)
                    )
                }
            }
            when {
                error != null && board == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                board == null -> item { LoadingBox() }
                groups.isEmpty() -> item { EmptyBox("مفيش مجموعات", "لسه مفيش خدام ليهم مجموعات في الفصل ده.", "🧩") }
                else -> items(groups) { group ->
                    val teacherName = group.s("teacher_name", "name").ifBlank { "خادم" }
                    val boys = group.list("boys")
                    FsCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(teacherName, 40.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(teacherName, style = MaterialTheme.typography.titleMedium, color = Navy)
                                Text("${boys.size} ولد في المجموعة", style = MaterialTheme.typography.bodySmall, color = Info)
                            }
                            if (canWrite) {
                                RoundGlyph("＋", onClick = { assignTo = group }, tint = NavyDark, bg = Gold, size = 34.dp)
                            }
                        }
                        if (boys.isEmpty()) {
                            Text("مفيش أولاد في المجموعة دي.", style = MaterialTheme.typography.bodySmall, color = Info)
                        } else {
                            ChipRow {
                                boys.forEach { boy ->
                                    val boyId = boy.s("id", "assignment_id", "boy_id")
                                    FsChip(
                                        boy.s("full_name", "boy_name").ifBlank { "ولد #$boyId" },
                                        selected = false,
                                        onClick = {
                                            if (canWrite) scope.launch {
                                                val result = apiResult {
                                                    ctx.api.mutate(
                                                        "POST", "/groups/unassign",
                                                        jsonObjectOf(
                                                            "boy_ids" to jsonArrayOf(listOf(jNum(boyId))),
                                                            "teacher_id" to jOptNum(group.sOrNull("teacher_id", "id"))
                                                        )
                                                    )
                                                }
                                                if (result.isSuccess) { refresh += 1; ctx.say("تم إخراج الولد من المجموعة.") }
                                                else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر التنفيذ.") ?: "")
                                            }
                                        }
                                    )
                                }
                            }
                            if (canWrite) {
                                Text("اضغط على الولد لإخراجه من مجموعة الخادم", style = MaterialTheme.typography.labelSmall, color = Info)
                            }
                        }
                    }
                }
            }
            if (unassigned.isNotEmpty()) {
                item { SectionHeader("أولاد بدون مجموعة", "${unassigned.size}") }
                items(unassigned) { boy ->
                    ListCard(
                        title = boy.s("full_name", "boy_name").ifBlank { "ولد" },
                        subtitle = boy.sOrNull("class_name"),
                        leading = { Avatar(boy.s("full_name", "boy_name"), 36.dp) }
                    )
                }
            }
            dirError?.let { item { MessageBanner(it, Danger) } }
        }
    }

    assignTo?.let { group ->
        val teacherId = group.s("teacher_id", "id")
        val taken = group.list("boys").mapNotNull { it.sOrNull("id", "assignment_id", "boy_id") }.toSet()
        val alreadyEverywhere = groups.flatMap { it.list("boys") }.mapNotNull { it.sOrNull("id", "assignment_id", "boy_id") }.toSet()
        val candidates = allBoys.filter { it.assignmentId !in taken && it.assignmentId !in alreadyEverywhere }
        Sheet("إضافة أولاد لمجموعة ${group.s("teacher_name", "name")}", onDismiss = { assignTo = null }) {
            if (candidates.isEmpty()) {
                EmptyBox("مفيش أولاد متاحين", "كل الأولاد موزعين على مجموعات.", "👌")
            } else {
                candidates.forEach { boy ->
                    ListCard(
                        title = boy.fullName,
                        subtitle = boy.className,
                        onClick = {
                            scope.launch {
                                val result = apiResult {
                                    ctx.api.mutate(
                                        "POST", "/groups/assign",
                                        jsonObjectOf(
                                            "teacher_id" to jNum(teacherId),
                                            "boy_ids" to jsonArrayOf(listOf(jNum(boy.assignmentId)))
                                        )
                                    )
                                }
                                if (result.isSuccess) {
                                    assignTo = null
                                    refresh += 1
                                    ctx.say("تم إضافة ${boy.fullName} للمجموعة.")
                                } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإضافة.") ?: "")
                            }
                        },
                        leading = { Avatar(boy.fullName, 38.dp) },
                        trailing = { RoundGlyph("＋", onClick = {}, size = 30.dp, tint = NavyDark, bg = Gold) }
                    )
                }
            }
        }
    }
}

/* ================================================================ teams */

@Composable
fun TeamsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }
    val canWrite = ctx.profile?.canWriteTeams() == true

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult {
            ctx.api.listOf("/teams", mapOf("class_id" to ctx.selectedClassId.orEmpty()))
        }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الفرق.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الفرق",
            subtitle = ctx.selectedClass?.name ?: "فرق الفصل",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
                if (canWrite) {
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
                rows!!.isEmpty() -> item { EmptyBox("مفيش فرق", "أنشئ أول فريق من زرار ＋ فوق.", "🚩") }
                else -> items(rows!!, key = { it.s("id") }) { row ->
                    val index = rows!!.indexOf(row)
                    PosterCard(
                        title = row.s("team_name").ifBlank { "فريق" },
                        subtitle = "${row.i("member_count")} ولد · ${row.i("teacher_count")} خادم",
                        glyph = "🚩",
                        colors = PosterGradients[kotlin.math.abs(index) % PosterGradients.size],
                        onClick = { ctx.push(Dest.TeamDetail(row.s("id"), row.s("team_name"))) },
                        trailing = if (canWrite) {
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
            title = if (current == null) "فريق جديد" else "تعديل الفريق",
            fields = listOf(
                FormField("team_name", "اسم الفريق", current?.s("team_name").orEmpty()),
                FormField(
                    "class_id", "الفصل",
                    current?.sOrNull("class_id") ?: ctx.selectedClassId.orEmpty(),
                    options = ctx.classes.map { it.id to it.name }
                )
            ),
            onDismiss = { showForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "team_name" to jStr(values["team_name"].orEmpty().trim()),
                        "class_id" to jOptNum(values["class_id"] ?: ctx.selectedClassId)
                    )
                    val result = apiResult {
                        if (current == null) ctx.api.mutate("POST", "/teams", body)
                        else ctx.api.mutate("PATCH", "/teams/${current.s("id")}", body)
                    }
                    if (result.isSuccess) { showForm = false; refresh += 1; ctx.say("تم حفظ الفريق.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                }
            }
        )
    }
    deleting?.let { row ->
        ConfirmDialog(
            "حذف الفريق",
            "سيتم حذف فريق «${row.s("team_name")}» وكل أعضائه. هل أنت متأكد؟",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/teams/${row.s("id")}") }
                    if (result.isSuccess) { refresh += 1; ctx.say("تم حذف الفريق.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحذف.") ?: "")
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
fun TeamDetailScreen(ctx: AppCtx, teamId: String, teamName: String) {
    val scope = rememberCoroutineScope()
    var members by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    val (rows, _) = rememberDirectory(ctx)
    val canWrite = ctx.profile?.canWriteTeams() == true

    LaunchedEffect(refresh, teamId) {
        val result = apiResult { ctx.api.listOf("/team-members", mapOf("team_id" to teamId)) }
        result.onSuccess { members = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الأعضاء.") }
    }
    val all = members.orEmpty()
    val memberIds = all.mapNotNull { it.sOrNull("assignment_id") }.toSet()
    val boys = all.filter { it.s("member_type") != "teacher" && it.s("role_name").lowercase() !in setOf("teacher", "admin") }
    val teachers = all.filter { it.s("member_type") == "teacher" || it.s("role_name").lowercase() in setOf("teacher", "admin", "general_admin") }
    val shown = if (tab == 0) boys else teachers
    val dirBoys = (rows ?: emptyList()).boysOf(null)
    val dirServants = (rows ?: emptyList()).filter { it.isActive && it.roleKey in setOf("teacher", "admin") }
    val candidates: List<DirectoryRow> = if (tab == 0) dirBoys else dirServants

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = teamName.ifBlank { "الفريق" },
            subtitle = "${boys.size} ولد · ${teachers.size} خادم",
            onBack = { ctx.pop() },
            actions = {
                if (canWrite) RoundGlyph("＋", onClick = { adding = true }, tint = NavyDark, bg = Gold, size = 34.dp)
            }
        )
        TabsBar(listOf("الأولاد (${boys.size})", "الخدام (${teachers.size})"), tab, { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                error != null && members == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                members == null -> item { LoadingBox() }
                shown.isEmpty() -> item { EmptyBox(if (tab == 0) "مفيش أولاد في الفريق" else "مفيش خدام في الفريق", "اضغط ＋ لإضافة أعضاء.", "🚩") }
                else -> items(shown, key = { it.s("id") }) { member ->
                    val name = member.s("person_name", "full_name").ifBlank { "عضو" }
                    ListCard(
                        title = name,
                        subtitle = ROLE_TXT(member.s("role_name")),
                        leading = { Avatar(name, 40.dp) },
                        trailing = if (canWrite) {
                            {
                                RoundGlyph("✕", onClick = {
                                    scope.launch {
                                        val result = apiResult { ctx.api.mutate("DELETE", "/team-members/${member.s("id")}") }
                                        if (result.isSuccess) { refresh += 1; ctx.say("تم إزالة $name من الفريق.") }
                                        else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإزالة.") ?: "")
                                    }
                                }, size = 32.dp, tint = Danger, bg = DangerSoft)
                            }
                        } else null
                    )
                }
            }
        }
    }

    if (adding) {
        val available = candidates.filter { it.assignmentId !in memberIds }
        Sheet("إضافة أعضاء للفريق", onDismiss = { adding = false }) {
            ChipRow {
                FsChip("أولاد", tab == 0, { tab = 0 })
                FsChip("خدام", tab == 1, { tab = 1 })
            }
            if (available.isEmpty()) {
                EmptyBox("مفيش متاحين للإضافة", "كل الأعضاء المتاحين مضافين بالفعل.", "👌")
            } else {
                available.take(60).forEach { row ->
                    ListCard(
                        title = row.fullName,
                        subtitle = listOf(row.className, row.phone).filter { it.isNotBlank() }.joinToString(" · "),
                        onClick = {
                            scope.launch {
                                val result = apiResult {
                                    ctx.api.mutate(
                                        "POST", "/team-members",
                                        jsonObjectOf("team_id" to jNum(teamId), "assignment_id" to jNum(row.assignmentId))
                                    )
                                }
                                if (result.isSuccess) {
                                    refresh += 1
                                    ctx.say("تم إضافة ${row.fullName}.")
                                } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإضافة.") ?: "")
                            }
                        },
                        leading = { Avatar(row.fullName, 36.dp) },
                        trailing = { RoundGlyph("＋", onClick = {}, size = 30.dp, tint = NavyDark, bg = Gold) }
                    )
                }
            }
        }
    }
}

private fun ROLE_TXT(raw: String): String = when (raw.lowercase()) {
    "boy", "user" -> "ولد"
    "teacher" -> "خادم"
    "admin" -> "أمين فصل"
    "general_admin" -> "أمين عام"
    "abona" -> "أبونا"
    else -> raw
}
