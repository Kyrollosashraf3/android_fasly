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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import org.fasly.project.auth.ROLE_LABELS
import org.fasly.project.auth.canManageAccounts
import org.fasly.project.auth.canManageClasses
import org.fasly.project.auth.canWriteBoys
import org.fasly.project.auth.canWriteDirectory
import org.fasly.project.data.DirectoryRow

/* ============================================================== people */

@Composable
fun PeopleScreen(ctx: AppCtx) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var refresh by remember { mutableStateOf(0) }
    val (rows, error) = rememberDirectory(ctx, refresh)
    var classFilter by remember { mutableStateOf(ctx.selectedClassId) }
    val isSuperAdmin = ctx.profile?.roleKey == "super_admin"
    val list = (rows ?: emptyList()).filter { row ->
        val roleOk = when (filter) {
            "boys" -> row.roleKey == "user"
            "servants" -> row.roleKey in setOf("teacher", "admin", "general_admin")
            "leaders" -> row.roleKey in setOf("admin", "general_admin", "abona", "super_admin")
            "other" -> row.roleKey in setOf("assistant", "inventory_assistant", "abona")
            else -> true
        }
        val classOk = classFilter == null || row.classId == classFilter
        val searchOk = matchesArabicSearch(row.fullName, query) ||
            row.phone.contains(query.trim()) || row.phone2.contains(query.trim())
        roleOk && classOk && searchOk
    }.sortedBy { it.fullName }
    val canAdd = ctx.profile?.canWriteBoys() == true
    val canEdit = ctx.profile?.canWriteBoys() == true

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = if (ctx.profile?.roleKey in setOf("super_admin", "abona")) "الشعب" else "ولادي",
            subtitle = "${rows?.size ?: 0} شخص",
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
            item { ChurchChips(ctx) }
            item {
                ChipRow {
                    FsChip("الكل", filter == "all", { filter = "all" })
                    FsChip("أولاد", filter == "boys", { filter = "boys" }, glyph = "👦")
                    FsChip("خدام", filter == "servants", { filter = "servants" }, glyph = "🧑‍🏫")
                    FsChip("أمناء", filter == "leaders", { filter = "leaders" }, glyph = "🎓")
                    if (isSuperAdmin) {
                        FsChip("أخرى", filter == "other", { filter = "other" }, glyph = "⋯")
                    }
                }
            }
            if (ctx.classes.size > 1) {
                item {
                    ChipRow {
                        FsChip("كل الفصول", classFilter == null, { classFilter = null })
                        ctx.classes.forEach { klass ->
                            FsChip(klass.name, classFilter == klass.id, { classFilter = klass.id })
                        }
                    }
                }
            }
            item { SearchField(query, { query = it }, "ابحث بالاسم أو التليفون...") }
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                list.isEmpty() -> item { EmptyBox("مفيش نتائج", "جرّب فلتر أو بحث تاني.", "👥") }
                else -> items(list, key = { it.assignmentId }) { row ->
                    PersonRow(row) {
                        if (canEdit) ctx.push(Dest.Person(row.personId, row.assignmentId))
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(row: DirectoryRow, onClick: () -> Unit) {
    ListCard(
        title = row.fullName.ifBlank { "بدون اسم" },
        subtitle = listOfNotNull(
            ROLE_LABELS[row.roleKey] ?: row.roleKey.takeIf { it.isNotBlank() },
            row.className.takeIf { it.isNotBlank() },
            row.phone.takeIf { it.isNotBlank() }
        ).joinToString(" · "),
        meta = if (row.isActive) null else "تعيين غير نشط",
        onClick = onClick,
        leading = { Avatar(row.fullName, 42.dp) },
        trailing = { Text("‹", style = MaterialTheme.typography.headlineSmall, color = Gold) }
    )
}

/* ============================================================== classes */

@Composable
fun ClassesScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var year by remember { mutableStateOf("") }
    var yearOptions by remember { mutableStateOf<List<String>>(emptyList()) }
    var currentYear by remember { mutableStateOf("") }
    var savingYear by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }
    // form state
    var formName by remember { mutableStateOf("") }
    var formYear by remember { mutableStateOf("") }
    var formSort by remember { mutableStateOf("") }
    var formNextYear by remember { mutableStateOf("") }
    var formNextClass by remember { mutableStateOf("") }
    var formTerminal by remember { mutableStateOf(false) }
    val canManage = ctx.profile?.canManageClasses() == true
    val isSuperAdmin = ctx.profile?.roleKey == "super_admin"

    LaunchedEffect(refresh, ctx.churchId) {
        val result = apiResult { ctx.api.listOf("/classes") }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الفصول.") }
        val yres = apiResult { ctx.api.objOf("/classes/years") }
        yres.onSuccess {
            val list = it.ids("years")
            val active = it.sOrNull("current_year").orEmpty()
            yearOptions = list
            currentYear = active
            if (year.isBlank() || (year != "all" && year !in list)) {
                year = if (active.isNotBlank()) active else "all"
            }
        }
    }

    val shown = if (year == "all" || year.isBlank()) rows.orEmpty() else rows.orEmpty().filter { it.s("academic_year") == year }
    val nextYears = rows.orEmpty().map { it.s("academic_year") }.filter { it.isNotBlank() && it != formYear }.distinct().sorted().reversed()
    val nextOptions = rows.orEmpty().filter { it.s("academic_year") == formNextYear && (editing == null || it.s("id") != editing!!.s("id") || formTerminal) }

    fun openForm(klass: JsonObject?) {
        editing = klass
        if (klass == null) {
            formName = ""
            formYear = currentYear.ifBlank { yearOptions.firstOrNull().orEmpty() }
            formSort = ""
            formNextYear = ""
            formNextClass = ""
            formTerminal = false
        } else {
            formName = klass.s("name")
            formYear = klass.s("academic_year")
            formSort = klass.s("sort_order")
            formTerminal = klass.b("is_terminal")
            val target = rows.orEmpty().firstOrNull { it.s("id") == klass.s("next_class_id") }
            formNextYear = target?.s("academic_year").orEmpty()
            formNextClass = klass.s("next_class_id")
        }
        showForm = true
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الفصول",
            subtitle = "${shown.size} فصل",
            onBack = { ctx.pop() },
            actions = {
                if (canManage) {
                    RoundGlyph("＋", onClick = { openForm(null) }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ChurchChips(ctx) }
            if (isSuperAdmin && yearOptions.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("السنة الحالية", style = MaterialTheme.typography.labelLarge, color = Navy)
                        ChipRow {
                            yearOptions.forEach { y ->
                                FsChip(y, currentYear == y, {
                                    if (y != currentYear && !savingYear) {
                                        savingYear = true
                                        scope.launch {
                                            val res = apiResult { ctx.api.mutate("PUT", "/classes/current-year", jsonObjectOf("academic_year" to jStr(y))) }
                                            if (res.isSuccess) {
                                                currentYear = y
                                                year = y
                                                ctx.say("السنة الحالية بقت $y.")
                                                val r2 = apiResult { ctx.api.listOf("/classes") }
                                                r2.onSuccess { rows = it }
                                            } else {
                                                ctx.say(res.exceptionOrNull()?.fsMessage("تعذر تغيير السنة.") ?: "")
                                            }
                                            savingYear = false
                                        }
                                    }
                                })
                            }
                        }
                    }
                }
            }
            if (yearOptions.isNotEmpty()) {
                item {
                    ChipRow {
                        FsChip("كل السنوات", year == "all", { year = "all" })
                        yearOptions.forEach { y -> FsChip(y, year == y, { year = y }) }
                    }
                }
            }
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                shown.isEmpty() -> item { EmptyBox(if (rows.orEmpty().isEmpty()) "مفيش فصول" else "مفيش فصول في السنة دي", if (rows.orEmpty().isEmpty()) "أضف أول فصل للبدء." else "اختار سنة دراسية تانية من الفلتر.", "🏫") }
                else -> items(shown, key = { it.s("id") }) { row ->
                    ListCard(
                        title = row.s("name").ifBlank { "فصل #${row.s("id")}" },
                        subtitle = row.sOrNull("academic_year")?.let { "السنة الدراسية: $it" } ?: "بدون سنة دراسية",
                        leading = {
                            androidx.compose.foundation.layout.Box(
                                Modifier.width(40.dp).height(40.dp),
                                contentAlignment = Alignment.Center
                            ) { Text("🏫", style = MaterialTheme.typography.titleLarge) }
                        },
                        trailing = if (canManage) {
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RoundGlyph("✏️", onClick = { openForm(row) }, size = 32.dp)
                                    RoundGlyph("🗑", onClick = { deleting = row }, size = 32.dp, tint = Danger, bg = DangerSoft)
                                }
                            }
                        } else null
                    )
                }
            }
        }
    }

    if (showForm) {
        Sheet(title = if (editing == null) "فصل جديد" else "تعديل الفصل", onDismiss = { showForm = false }) {
            OutlinedTextField(
                value = formName,
                onValueChange = { formName = it },
                label = { Text("اسم الفصل") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Text("العام الدراسي", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                yearOptions.forEach { y ->
                    FsChip(y, formYear == y, { formYear = y })
                }
            }
            OutlinedTextField(
                value = formSort,
                onValueChange = { formSort = it },
                label = { Text("رقم الفصل في الكنيسة") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Text("سنة الترقية", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                FsChip("— بدون —", formNextYear.isBlank(), { formNextYear = ""; formNextClass = "" })
                nextYears.forEach { y ->
                    FsChip(y, formNextYear == y, { formNextYear = y; formNextClass = "" })
                }
            }
            if (formNextYear.isNotBlank()) {
                Text("الفصل التالي (الترقية)", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("— بدون —", formNextClass.isBlank(), { formNextClass = "" })
                    nextOptions.forEach { c ->
                        FsChip(c.s("name"), formNextClass == c.s("id"), { formNextClass = c.s("id") })
                    }
                }
            }
            FsChip("آخر محطة (شباب / خريج)", formTerminal, { formTerminal = !formTerminal })
            Spacer(Modifier.height(4.dp))
            FsButton(
                if (editing == null) "إضافة" else "حفظ",
                onClick = {
                    scope.launch {
                        val body = jsonObjectOf(
                            "name" to jStr(formName.trim()),
                            "academic_year" to jStr(formYear.trim()),
                            "sort_order" to if (formSort.isBlank()) JsonNull else jNum(formSort),
                            "next_class_id" to if (formNextClass.isBlank() || formNextYear.isBlank()) JsonNull else jNum(formNextClass),
                            "is_terminal" to jBool(formTerminal)
                        )
                        val result = apiResult {
                            if (editing == null) ctx.api.mutate("POST", "/classes", body)
                            else ctx.api.mutate("PATCH", "/classes/${editing!!.s("id")}", body)
                        }
                        if (result.isSuccess) {
                            showForm = false
                            refresh += 1
                            ctx.say("تم حفظ الفصل.")
                            apiResult { ctx.reloadSession() }
                        } else {
                            ctx.say(result.exceptionOrNull()?.fsMessage("تعذر حفظ الفصل.") ?: "")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    deleting?.let { row ->
        ConfirmDialog(
            "حذف الفصل",
            "سيتم حذف الفصل «${row.s("name")}». هل أنت متأكد؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/classes/${row.s("id")}") }
                    if (result.isSuccess) { refresh += 1; ctx.say("تم حذف الفصل.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر حذف الفصل.") ?: "")
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

/* ============================================================= churches */

@Composable
fun ChurchesScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }

    LaunchedEffect(refresh) {
        val result = apiResult { ctx.api.listOf("/churches") }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الكنائس.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "إدارة الكنائس",
            subtitle = "${rows?.size ?: 0} كنيسة",
            onBack = { ctx.pop() },
            actions = {
                RoundGlyph("＋", onClick = { editing = null; showForm = true }, tint = NavyDark, bg = Gold, size = 34.dp)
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
                rows!!.isEmpty() -> item { EmptyBox("مفيش كنائس", "أضف أول كنيسة.", "⛪") }
                else -> items(rows!!, key = { it.s("id") }) { row ->
                    ListCard(
                        title = row.s("name").ifBlank { "كنيسة #${row.s("id")}" },
                        subtitle = row.sOrNull("city") ?: row.sOrNull("address"),
                        leading = { Text("⛪", style = MaterialTheme.typography.titleLarge) },
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                RoundGlyph("✏️", onClick = { editing = row; showForm = true }, size = 32.dp)
                                RoundGlyph("🗑", onClick = { deleting = row }, size = 32.dp, tint = Danger, bg = DangerSoft)
                            }
                        }
                    )
                }
            }
        }
    }

    if (showForm) {
        val current = editing
        FormSheet(
            title = if (current == null) "كنيسة جديدة" else "تعديل الكنيسة",
            fields = listOf(
                FormField("name", "اسم الكنيسة", current?.s("name").orEmpty()),
                FormField("city", "المدينة", current?.s("city").orEmpty()),
                FormField("address", "العنوان", current?.s("address").orEmpty())
            ),
            onDismiss = { showForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "name" to jStr(values["name"].orEmpty().trim()),
                        "city" to jStrOpt(values["city"]),
                        "address" to jStrOpt(values["address"])
                    )
                    val result = apiResult {
                        if (current == null) ctx.api.mutate("POST", "/churches", body)
                        else ctx.api.mutate("PATCH", "/churches/${current.s("id")}", body)
                    }
                    if (result.isSuccess) { showForm = false; refresh += 1; ctx.say("تم الحفظ.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                }
            }
        )
    }
    deleting?.let { row ->
        ConfirmDialog(
            "حذف الكنيسة",
            "سيتم حذف «${row.s("name")}». هل أنت متأكد؟",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/churches/${row.s("id")}") }
                    if (result.isSuccess) { refresh += 1; ctx.say("تم الحذف.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحذف.") ?: "")
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

/* =============================================================== profile */

@Composable
fun ProfileScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var users by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    val profile = ctx.profile

    LaunchedEffect(refresh) {
        if (profile?.canManageAccounts() != true) return@LaunchedEffect
        val result = apiResult { ctx.api.listOf("/auth/users") }
        result.onSuccess { users = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل المستخدمين.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(title = "الحساب والإعدادات", subtitle = ctx.roleLabel(), onBack = { ctx.pop() },
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                FsCard(gradient = PosterGradients[0], padding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(profile?.displayName ?: "؟", 54.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(profile?.displayName?.takeIf { it.isNotBlank() } ?: "—",
                                style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text("${ctx.roleLabel()} · ${profile?.phone.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                        }
                    }
                    profile?.assignments?.takeIf { it.isNotEmpty() }?.let { list ->
                        list.take(4).forEach { a ->
                            Text(
                                "• ${ROLE_LABELS[a.roleKey] ?: a.roleKey}${a.className?.let { " — $it" }.orEmpty()}",
                                style = MaterialTheme.typography.labelMedium, color = Gold
                            )
                        }
                    }
                }
            }
            if (profile?.canManageAccounts() == true) {
                item {
                    SectionHeader("مستخدمو الدخول", "${users?.size ?: 0}")
                }
                when {
                    error != null && users == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                    users == null -> item { LoadingBox() }
                    else -> items(users!!.take(60), key = { it.s("id") }) { user ->
                        ListCard(
                            title = user.s("display_name", "full_name").ifBlank { user.s("phone") },
                            subtitle = user.sOrNull("phone"),
                            meta = (ROLE_LABELS[user.s("role").lowercase()] ?: user.s("role")).ifBlank { null },
                            leading = { Avatar(user.s("display_name", "full_name").ifBlank { "؟" }, 38.dp) }
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}
