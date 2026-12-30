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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

private data class ServantPick(val boyId: String, val boyName: String, val teacherId: String, val teacherName: String)

/* =============================================================== groups */

@Composable
fun GroupsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var board by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var assignTo by remember { mutableStateOf<JsonObject?>(null) }
    var boyToAssign by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingServant by remember { mutableStateOf<ServantPick?>(null) }
    var sheetMode by remember { mutableStateOf("unassigned") }
    var sheetQuery by remember { mutableStateOf("") }
    var showDistributed by remember { mutableStateOf(false) }
    var distQuery by remember { mutableStateOf("") }
    var distBoy by remember { mutableStateOf<Pair<String, String>?>(null) }
    var actionBoy by remember { mutableStateOf<Pair<JsonObject, JsonObject>?>(null) }
    var movingBoy by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var search by remember { mutableStateOf("") }
    val (rows, dirError) = rememberDirectory(ctx)
    val canWrite = ctx.profile?.canWriteGroups() == true

    LaunchedEffect(refresh, ctx.selectedClassId, ctx.churchId) {
        val result = apiResult {
            ctx.api.objOf("/groups", mapOf("class_id" to ctx.selectedClassId.orEmpty()))
        }
        result.onSuccess { board = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل المجموعات.") }
    }
    val groups = board?.list("groups", "teachers").orEmpty()
    val unassigned = board?.list("unassigned").orEmpty()
    val allBoys = (rows ?: emptyList()).boysOf(ctx.selectedClassId)

    // boy assignment id -> every group (teacher id + name) holding him
    val boyGroups = mutableMapOf<String, MutableList<Pair<String, String>>>()
    groups.forEach { group ->
        val teacherId = group.s("teacher_id", "id")
        val teacherName = group.s("teacher_name", "name").ifBlank { "خادم" }
        group.list("boys").forEach { boy ->
            val boyId = boy.s("id", "assignment_id", "boy_id")
            if (boyId.isNotBlank()) {
                boyGroups.getOrPut(boyId) { mutableListOf() }.add(teacherId to teacherName)
            }
        }
    }
    val groupedBoys = boyGroups.keys.mapNotNull { id -> allBoys.firstOrNull { it.assignmentId == id } }

    fun assignBoy(boyId: String, boyName: String, teacherId: String, teacherName: String) {
        scope.launch {
            val result = apiResult {
                ctx.api.mutate(
                    "POST", "/groups/assign",
                    jsonObjectOf(
                        "teacher_id" to jNum(teacherId),
                        "boy_ids" to jsonArrayOf(listOf(jNum(boyId)))
                    )
                )
            }
            if (result.isSuccess) {
                refresh += 1
                ctx.say("تم إضافة $boyName لمجموعة $teacherName.")
            } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإضافة.") ?: "")
        }
    }

    fun removeBoy(boyId: String, boyName: String, teacherId: String) {
        scope.launch {
            val result = apiResult {
                ctx.api.mutate(
                    "POST", "/groups/unassign",
                    jsonObjectOf(
                        "boy_ids" to jsonArrayOf(listOf(jNum(boyId))),
                        "teacher_id" to jOptNum(teacherId)
                    )
                )
            }
            if (result.isSuccess) {
                refresh += 1
                ctx.say("تم إخراج $boyName من المجموعة.")
            } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر التنفيذ.") ?: "")
        }
    }

    fun moveBoy(boyId: String, boyName: String, fromTeacherId: String, toTeacherId: String, toTeacherName: String) {
        scope.launch {
            val assign = apiResult {
                ctx.api.mutate(
                    "POST", "/groups/assign",
                    jsonObjectOf(
                        "teacher_id" to jNum(toTeacherId),
                        "boy_ids" to jsonArrayOf(listOf(jNum(boyId)))
                    )
                )
            }
            if (assign.isFailure) {
                ctx.say(assign.exceptionOrNull()?.fsMessage("تعذر النقل.") ?: "")
                return@launch
            }
            apiResult {
                ctx.api.mutate(
                    "POST", "/groups/unassign",
                    jsonObjectOf(
                        "boy_ids" to jsonArrayOf(listOf(jNum(boyId))),
                        "teacher_id" to jOptNum(fromTeacherId)
                    )
                )
            }
            refresh += 1
            ctx.say("تم نقل $boyName إلى مجموعة $toTeacherName.")
        }
    }

    val q = search.trim()
    val visibleGroups = if (q.isBlank()) groups else groups.filter { group ->
        matchesArabicSearch(group.s("teacher_name", "name"), search) ||
            group.list("boys").any { matchesArabicSearch(it.s("full_name", "boy_name"), search) }
    }
    val visibleUnassigned = if (q.isBlank()) unassigned else unassigned.filter {
        matchesArabicSearch(it.s("full_name", "boy_name"), search)
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "مجموعة افتقاد",
            subtitle = ctx.selectedClass?.name ?: "توزيع الأولاد على الخدام",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("⬇", onClick = {
                    scope.launch {
                        val failure = exportExcelToDevice(
                            ctx.api, "/groups/export",
                            mapOf("class_id" to ctx.selectedClassId.orEmpty()),
                            "follow-up-groups.xlsx"
                        )
                        ctx.say(failure ?: "تم تجهيز ملف الإكسل.")
                    }
                }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item { SearchField(search, { search = it }, "ابحث باسم الخادم أو الولد...") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FsButton(
                        "متوزعين (${groupedBoys.size})",
                        onClick = {
                            distQuery = ""
                            distBoy = null
                            showDistributed = true
                        },
                        kind = "soft"
                    )
                }
            }
            item {
                FsCard(
                    gradient = listOf(Navy, NavySoft),
                    padding = 16.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("توزيع الافتقاد", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        "${allBoys.size} ولد · ${groups.size} خادم · ${unassigned.size} غير موزعين",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
            when {
                error != null && board == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                board == null -> item { LoadingBox() }
                groups.isEmpty() -> item { EmptyBox("مفيش مجموعات", "لسه مفيش خدام ليهم مجموعات في الفصل ده.", "🧩") }
                visibleGroups.isEmpty() -> item { EmptyBox("لا توجد نتائج", "جرّب بحث مختلف.", "🔍") }
                else -> items(visibleGroups) { group ->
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
                                RoundGlyph("＋", onClick = {
                                    sheetMode = "unassigned"
                                    sheetQuery = ""
                                    assignTo = group
                                }, tint = NavyDark, bg = Gold, size = 34.dp)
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
                                        onClick = { if (canWrite) actionBoy = group to boy }
                                    )
                                }
                            }
                            if (canWrite) {
                                Text("اضغط على الولد للخروج من المجموعة أو نقله لخادم آخر", style = MaterialTheme.typography.labelSmall, color = Info)
                            }
                        }
                    }
                }
            }
            if (visibleUnassigned.isNotEmpty()) {
                item { SectionHeader("أولاد بدون مجموعة", "${visibleUnassigned.size}") }
                items(visibleUnassigned) { boy ->
                    val boyId = boy.s("id", "assignment_id", "boy_id")
                    val boyName = boy.s("full_name", "boy_name").ifBlank { "ولد" }
                    ListCard(
                        title = boyName,
                        subtitle = boy.sOrNull("class_name"),
                        leading = { Avatar(boyName, 36.dp) },
                        trailing = if (canWrite) {
                            {
                                RoundGlyph("＋", onClick = { boyToAssign = boyId to boyName }, size = 32.dp, tint = NavyDark, bg = Gold)
                            }
                        } else null
                    )
                }
            }
            dirError?.let { item { MessageBanner(it, Danger) } }
        }
    }

    // Add boys to one servant's group (unassigned or already distributed).
    assignTo?.let { group ->
        val teacherId = group.s("teacher_id", "id")
        val teacherName = group.s("teacher_name", "name").ifBlank { "خادم" }
        val taken = group.list("boys").mapNotNull { it.sOrNull("id", "assignment_id", "boy_id") }.toSet()
        val candidates = if (sheetMode == "unassigned") {
            allBoys.filter { it.assignmentId !in boyGroups.keys }
        } else {
            allBoys.filter { it.assignmentId in boyGroups.keys && it.assignmentId !in taken }
        }.filter { matchesArabicSearch(it.fullName, sheetQuery) }
        Sheet("إضافة أولاد لمجموعة $teacherName", onDismiss = { assignTo = null }) {
            SearchField(sheetQuery, { sheetQuery = it }, "ابحث باسم الولد...")
            ChipRow {
                FsChip("بدون مجموعة", sheetMode == "unassigned", { sheetMode = "unassigned" })
                FsChip("متوزعين", sheetMode == "distributed", { sheetMode = "distributed" })
            }
            if (candidates.isEmpty()) {
                EmptyBox(
                    "مفيش أولاد متاحين",
                    if (sheetMode == "unassigned") "كل الأولاد موزعين على مجموعات." else "مفيش أولاد متوزعين تانيين.",
                    "👌"
                )
            } else {
                candidates.forEach { boy ->
                    val holders = boyGroups[boy.assignmentId].orEmpty().map { it.second }
                    ListCard(
                        title = boy.fullName,
                        subtitle = if (sheetMode == "distributed") "مع: ${holders.joinToString("، ")}" else boy.className,
                        onClick = {
                            assignTo = null
                            assignBoy(boy.assignmentId, boy.fullName, teacherId, teacherName)
                        },
                        leading = { Avatar(boy.fullName, 38.dp) },
                        trailing = { RoundGlyph("＋", onClick = {}, size = 30.dp, tint = NavyDark, bg = Gold) }
                    )
                }
            }
        }
    }

    // Top button: already-distributed boys; pick one then pick a group to add him to.
    if (showDistributed) {
        Sheet("الأولاد المتوزعين", onDismiss = { showDistributed = false; distBoy = null }) {
            val picked = distBoy
            if (picked == null) {
                SearchField(distQuery, { distQuery = it }, "ابحث باسم الولد...")
                val list = groupedBoys.filter { matchesArabicSearch(it.fullName, distQuery) }
                if (list.isEmpty()) {
                    EmptyBox("مفيش أولاد متوزعين", "جرّب بحث مختلف.", "🔍")
                } else {
                    list.forEach { boy ->
                        val holders = boyGroups[boy.assignmentId].orEmpty().map { it.second }
                        ListCard(
                            title = boy.fullName,
                            subtitle = "مع: ${holders.joinToString("، ")}",
                            onClick = { distBoy = boy.assignmentId to boy.fullName },
                            leading = { Avatar(boy.fullName, 38.dp) },
                            trailing = { RoundGlyph("＋", onClick = { distBoy = boy.assignmentId to boy.fullName }, size = 30.dp, tint = NavyDark, bg = Gold) }
                        )
                    }
                }
            } else {
                val (boyId, boyName) = picked
                val options = groups.filter { g -> g.list("boys").none { it.s("id", "assignment_id", "boy_id") == boyId } }
                Text("أضف $boyName إلى مجموعة:", style = MaterialTheme.typography.titleSmall, color = Navy)
                if (options.isEmpty()) {
                    Text("الولد موجود بالفعل في كل مجموعات الفصل.", style = MaterialTheme.typography.bodySmall, color = Info)
                } else {
                    options.forEach { g ->
                        val tid = g.s("teacher_id", "id")
                        val tname = g.s("teacher_name", "name").ifBlank { "خادم" }
                        ListCard(
                            title = tname,
                            subtitle = "${g.list("boys").size} ولد",
                            onClick = {
                                distBoy = null
                                showDistributed = false
                                assignBoy(boyId, boyName, tid, tname)
                            },
                            leading = { Avatar(tname, 36.dp) }
                        )
                    }
                }
                FsButton("رجوع", onClick = { distBoy = null }, kind = "soft", modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // Tapping a boy in a group: leave the group or move to another servant.
    actionBoy?.let { (group, boy) ->
        val boyId = boy.s("id", "assignment_id", "boy_id")
        val boyName = boy.s("full_name", "boy_name").ifBlank { "ولد" }
        val teacherId = group.s("teacher_id", "id")
        val teacherName = group.s("teacher_name", "name").ifBlank { "خادم" }
        AlertDialog(
            onDismissRequest = { actionBoy = null },
            title = { Text(boyName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("في مجموعة $teacherName", style = MaterialTheme.typography.bodySmall, color = Info)
                    FsButton(
                        "خروج من المجموعة",
                        onClick = {
                            actionBoy = null
                            removeBoy(boyId, boyName, teacherId)
                        },
                        kind = "danger",
                        modifier = Modifier.fillMaxWidth()
                    )
                    FsButton(
                        "نقل لخادم آخر",
                        onClick = {
                            actionBoy = null
                            movingBoy = Triple(boyId, boyName, teacherId)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { actionBoy = null }) { Text("إلغاء") }
            }
        )
    }

    movingBoy?.let { (boyId, boyName, fromTeacherId) ->
        Sheet("نقل $boyName", onDismiss = { movingBoy = null }) {
            val options = groups.filter { g -> g.list("boys").none { it.s("id", "assignment_id", "boy_id") == boyId } }
            if (options.isEmpty()) {
                Text("الولد موجود بالفعل في كل مجموعات الفصل.", style = MaterialTheme.typography.bodySmall, color = Info)
            } else {
                options.forEach { g ->
                    val tid = g.s("teacher_id", "id")
                    val tname = g.s("teacher_name", "name").ifBlank { "خادم" }
                    ListCard(
                        title = tname,
                        subtitle = "${g.list("boys").size} ولد",
                        onClick = {
                            movingBoy = null
                            moveBoy(boyId, boyName, fromTeacherId, tid, tname)
                        },
                        leading = { Avatar(tname, 36.dp) }
                    )
                }
            }
        }
    }

    // Per-boy add to a servant: choose servant then confirm.
    boyToAssign?.let { (boyId, boyName) ->
        Sheet("اختر الخادم لـ $boyName", onDismiss = { boyToAssign = null }) {
            if (groups.isEmpty()) {
                EmptyBox("مفيش خدام", "لسه مفيش مجموعات في الفصل ده.", "🧩")
            } else {
                groups.forEach { group ->
                    val tid = group.s("teacher_id", "id")
                    val tname = group.s("teacher_name", "name").ifBlank { "خادم" }
                    val boys = group.list("boys")
                    if (boys.none { it.s("id", "assignment_id", "boy_id") == boyId }) {
                        ListCard(
                            title = tname,
                            subtitle = "${boys.size} ولد في المجموعة",
                            onClick = {
                                boyToAssign = null
                                pendingServant = ServantPick(boyId, boyName, tid, tname)
                            },
                            leading = { Avatar(tname, 36.dp) }
                        )
                    }
                }
            }
        }
    }
    pendingServant?.let { pick ->
        val boyId = pick.boyId
        val boyName = pick.boyName
        val tid = pick.teacherId
        val tname = pick.teacherName
        ConfirmDialog(
            "تأكيد الإضافة",
            "سيتم إضافة $boyName إلى مجموعة $tname. هل أنت متأكد؟",
            confirmLabel = "تأكيد",
            danger = false,
            onConfirm = {
                pendingServant = null
                assignBoy(boyId, boyName, tid, tname)
            },
            onDismiss = { pendingServant = null }
        )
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
    var query by remember { mutableStateOf("") }
    var membersByTeam by remember { mutableStateOf<Map<String, List<JsonObject>>>(emptyMap()) }
    val (directory, _) = rememberDirectory(ctx)
    val canWrite = ctx.profile?.canWriteTeams() == true

    LaunchedEffect(refresh, ctx.selectedClassId, ctx.churchId) {
        val result = apiResult {
            ctx.api.listOf("/teams", mapOf("class_id" to ctx.selectedClassId.orEmpty()))
        }
        result.onSuccess { list ->
            rows = list
            error = null
            // Every team's members, so a name search can say which team he is in.
            val loaded = mutableMapOf<String, List<JsonObject>>()
            list.forEach { team ->
                val teamId = team.s("id")
                if (teamId.isNotBlank()) {
                    loaded[teamId] = runCatching {
                        ctx.api.listOf("/team-members", mapOf("team_id" to teamId))
                    }.getOrDefault(emptyList())
                }
            }
            membersByTeam = loaded
        }.onFailure { error = it.fsMessage("تعذر تحميل الفرق.") }
    }

    // Who is in which team: assignment id -> team names
    val teamsOfPerson = mutableMapOf<String, MutableList<String>>()
    rows.orEmpty().forEach { team ->
        val teamName = team.s("team_name").ifBlank { "فريق" }
        membersByTeam[team.s("id")].orEmpty().forEach { member ->
            member.sOrNull("assignment_id")?.let { id ->
                teamsOfPerson.getOrPut(id) { mutableListOf() }.add(teamName)
            }
        }
    }
    val searchResults = if (query.isBlank()) emptyList() else {
        val classRows = (directory ?: emptyList()).filter {
            it.isActive && (ctx.selectedClassId == null || it.classId == ctx.selectedClassId) &&
                (it.roleKey == "user" || it.roleKey in setOf("teacher", "admin"))
        }
        classRows.filter { matchesArabicSearch(it.fullName, query) }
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
            item { SearchField(query, { query = it }, "ابحث باسم الولد أو الخادم...") }
            if (query.isNotBlank()) {
                if (searchResults.isEmpty()) {
                    item { EmptyBox("لا توجد نتائج", "جرّب اسم تاني.", "🔍") }
                } else {
                    items(searchResults, key = { it.assignmentId }) { person ->
                        val teamNames = teamsOfPerson[person.assignmentId].orEmpty()
                        val roleText = if (person.roleKey == "user") "ولد" else "خادم"
                        ListCard(
                            title = person.fullName,
                            subtitle = "$roleText · " + if (teamNames.isEmpty()) "مش في أي فريق" else "فريق: ${teamNames.joinToString("، ")}",
                            leading = { Avatar(person.fullName, 38.dp) },
                            trailing = if (teamNames.isNotEmpty()) {
                                {
                                    val teamId = rows.orEmpty().firstOrNull { team ->
                                        membersByTeam[team.s("id")].orEmpty().any {
                                            it.sOrNull("assignment_id") == person.assignmentId
                                        }
                                    }?.s("id").orEmpty()
                                    RoundGlyph("👁", onClick = {
                                        if (teamId.isNotBlank()) ctx.push(Dest.TeamDetail(teamId, teamNames.first()))
                                    }, size = 32.dp)
                                }
                            } else null
                        )
                    }
                }
            } else when {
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
    var pendingRemove by remember { mutableStateOf<Pair<String, String>?>(null) }
    val (rows, _) = rememberDirectory(ctx)
    val canWrite = ctx.profile?.canWriteTeams() == true

    LaunchedEffect(refresh, teamId) {
        val result = apiResult { ctx.api.listOf("/team-members", mapOf("team_id" to teamId)) }
        result.onSuccess { members = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الأعضاء.") }
    }
    val all = members.orEmpty()
    val memberIds = all.mapNotNull { it.sOrNull("assignment_id") }.toSet()
    val boys = all.filter {
        val mt = it.s("member_type").lowercase()
        mt == "boy" || mt == "" && it.s("role_name").equals("BOY", ignoreCase = true) ||
            it.s("role_name").equals("BOY", ignoreCase = true)
    }
    val teachers = all.filter {
        val mt = it.s("member_type").lowercase()
        mt == "teacher" || it.s("role_name").uppercase() in setOf("TEACHER", "ADMIN", "GENERAL_ADMIN", "ABONA")
    }
    // Fallback so a team that actually has members never looks empty.
    val boysFixed = if (boys.isEmpty() && teachers.isEmpty() && all.isNotEmpty()) all else boys
    val shown = if (tab == 0) boysFixed else teachers
    val dirBoys = (rows ?: emptyList()).boysOf(null)
    val dirServants = (rows ?: emptyList()).filter { it.isActive && it.roleKey in setOf("teacher", "admin") }
    val candidates: List<DirectoryRow> = if (tab == 0) dirBoys else dirServants

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = teamName.ifBlank { "الفريق" },
            subtitle = "${boysFixed.size} ولد · ${teachers.size} خادم",
            onBack = { ctx.pop() },
            actions = {
                if (canWrite) RoundGlyph("＋", onClick = { adding = true }, tint = NavyDark, bg = Gold, size = 34.dp)
            }
        )
        TabsBar(listOf("الأولاد (${boysFixed.size})", "الخدام (${teachers.size})"), tab, { tab = it })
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
                                    pendingRemove = member.s("id") to name
                                }, size = 32.dp, tint = Danger, bg = DangerSoft)
                            }
                        } else null
                    )
                }
            }
        }
    }

    pendingRemove?.let { (memberId, name) ->
        ConfirmDialog(
            "إزالة من الفريق",
            "سيتم إزالة $name من الفريق. هل أنت متأكد؟",
            confirmLabel = "إزالة",
            onConfirm = {
                pendingRemove = null
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/team-members/$memberId") }
                    if (result.isSuccess) { refresh += 1; ctx.say("تم إزالة $name من الفريق.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإزالة.") ?: "")
                }
            },
            onDismiss = { pendingRemove = null }
        )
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
