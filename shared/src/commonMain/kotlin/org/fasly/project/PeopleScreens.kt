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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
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
    val list = (rows ?: emptyList()).filter { row ->
        val roleOk = when (filter) {
            "boys" -> row.roleKey == "user"
            "servants" -> row.roleKey in setOf("teacher", "admin", "general_admin")
            "leaders" -> row.roleKey in setOf("admin", "general_admin", "abona", "super_admin")
            else -> true
        }
        val classOk = classFilter == null || row.classId == classFilter
        val searchOk = query.isBlank() || row.fullName.contains(query.trim(), ignoreCase = true) ||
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
            item {
                ChipRow {
                    FsChip("الكل", filter == "all", { filter = "all" })
                    FsChip("أولاد", filter == "boys", { filter = "boys" }, glyph = "👦")
                    FsChip("خدام", filter == "servants", { filter = "servants" }, glyph = "🧑‍🏫")
                    FsChip("أمناء", filter == "leaders", { filter = "leaders" }, glyph = "🎓")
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
                        if (canEdit) ctx.push(Dest.Person(row.personId))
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

/* ============================================================ person form */

@Composable
fun PersonScreen(ctx: AppCtx, personId: String?) {
    val scope = rememberCoroutineScope()
    val isNew = personId == null
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var phone2 by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("ذكر") }
    var birthDate by remember { mutableStateOf("") }
    var zone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("user") }
    var classId by remember { mutableStateOf(ctx.selectedClassId) }
    var loading by remember { mutableStateOf(!isNew) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var assignments by remember { mutableStateOf<List<JsonObject>>(emptyList()) }

    LaunchedEffect(personId) {
        val id = personId ?: return@LaunchedEffect
        loading = true
        val result = apiResult {
            val person = ctx.api.objOf("/persons/$id")
            val rows = ctx.api.listOf("/user-assignments", mapOf("person_id" to id))
            person to rows
        }
        result.onSuccess { (person, rows) ->
            name = person?.s("full_name").orEmpty()
            phone = person?.s("phone").orEmpty()
            phone2 = person?.s("phone_2").orEmpty()
            gender = person?.s("gender").orEmpty().ifBlank { "ذكر" }
            birthDate = person?.s("birth_date").orEmpty()
            zone = person?.s("zone").orEmpty()
            address = person?.s("address").orEmpty()
            note = person?.s("note").orEmpty()
            assignments = rows
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل بيانات الشخص.") }
        loading = false
    }

    val canSave = ctx.profile?.canWriteBoys() == true

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = if (isNew) "إضافة شخص" else "بيانات الشخص",
            subtitle = name.takeIf { it.isNotBlank() },
            onBack = { ctx.pop() }
        )
        if (loading) {
            LoadingBox()
        } else Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            error?.let { MessageBanner(it, Danger) }
            FsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name.ifBlank { "؟" }, 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("البيانات الأساسية", style = MaterialTheme.typography.titleMedium, color = Navy)
                        Text(
                            if (isNew) "أضف الشخص ثم اختر دوره وفصله" else "عدّل بيانات الشخص",
                            style = MaterialTheme.typography.bodySmall, color = Info
                        )
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("الاسم الكامل") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it }, label = { Text("التليفون") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone2, { phone2 = it }, label = { Text("تليفون 2") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                Text("النوع", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("ذكر", gender == "ذكر", { gender = "ذكر" }, glyph = "👦")
                    FsChip("أنثى", gender != "ذكر", { gender = "أنثى" }, glyph = "👧")
                }
                OutlinedTextField(birthDate, { birthDate = it }, label = { Text("تاريخ الميلاد (YYYY-MM-DD)") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(zone, { zone = it }, label = { Text("المنطقة") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(address, { address = it }, label = { Text("العنوان") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("ملاحظات") }, minLines = 2,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            }

            if (isNew && canSave) {
                FsCard {
                    Text("الدور والفصل", style = MaterialTheme.typography.titleMedium, color = Navy)
                    ChipRow {
                        FsChip("ولد", role == "user", { role = "user" }, glyph = "👦")
                        FsChip("خادم", role == "teacher", { role = "teacher" }, glyph = "🧑‍🏫")
                        FsChip("أمين فصل", role == "admin", { role = "admin" }, glyph = "🎓")
                        if (ctx.profile?.roleKey == "super_admin" || ctx.profile?.roleKey == "abona") {
                            FsChip("أمين عام", role == "general_admin", { role = "general_admin" }, glyph = "🏅")
                        }
                    }
                    if (role != "general_admin") {
                        Text("الفصل", style = MaterialTheme.typography.labelLarge, color = Navy)
                        ChipRow {
                            ctx.classes.forEach { klass ->
                                FsChip(klass.name, classId == klass.id, { classId = klass.id })
                            }
                        }
                    }
                }
            }

            if (!isNew && assignments.isNotEmpty()) {
                FsCard {
                    Text("التعيينات", style = MaterialTheme.typography.titleMedium, color = Navy)
                    assignments.forEach { a ->
                        val roleName = a.s("role_name").ifBlank { a.s("role_key") }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ROLE_LABELS[roleName.lowercase()] ?: roleName.ifBlank { "تعيين #${a.s("id")}" },
                                    style = MaterialTheme.typography.titleSmall, color = Navy
                                )
                                Text(
                                    listOfNotNull(
                                        a.sOrNull("class_name"),
                                        if (a.b("is_active")) "نشط" else "غير نشط"
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = Info
                                )
                            }
                            if (a.b("is_active") && ctx.profile?.canWriteDirectory() == true) {
                                FsBadge("نشط", Success, SuccessSoft)
                            }
                        }
                    }
                }
                PersonImagesSection(ctx.api, personId ?: "", ctx.profile)
            }

            if (canSave) {
                FsButton(
                    if (busy) "جاري الحفظ..." else if (isNew) "إضافة الشخص" else "حفظ التعديلات",
                    enabled = !busy,
                    onClick = {
                        if (name.isBlank()) { error = "اكتب اسم الشخص أولاً."; return@FsButton }
                        scope.launch {
                            busy = true
                            error = null
                            val result = apiResult {
                                val body = jsonObjectOf(
                                    "full_name" to jStr(name.trim()),
                                    "phone" to jStrOpt(phone),
                                    "phone_2" to jStrOpt(phone2),
                                    "gender" to jStr(gender),
                                    "birth_date" to jStrOpt(birthDate),
                                    "zone" to jStrOpt(zone),
                                    "address" to jStrOpt(address),
                                    "note" to jStrOpt(note)
                                )
                                if (isNew) {
                                    val created = ctx.api.mutate("POST", "/persons", body).asObj()
                                    val personIdNew = created?.sOrNull("id")
                                    if (personIdNew != null) {
                                        val roleId = when (role) {
                                            "teacher" -> 2L
                                            "admin" -> 3L
                                            "general_admin" -> 4L
                                            else -> 1L
                                        }
                                        ctx.api.mutate(
                                            "POST", "/user-assignments",
                                            jsonObjectOf(
                                                "person_id" to jNum(personIdNew),
                                                "role_id" to jNum(roleId.toString()),
                                                "class_id" to jOptNum(if (role == "general_admin") null else classId),
                                                "church_id" to jOptNum(ctx.churchId),
                                                "is_active" to jBool(true)
                                            )
                                        )
                                    }
                                } else {
                                    ctx.api.mutate("PATCH", "/persons/${personId ?: ""}", body)
                                }
                            }
                            busy = false
                            result.onSuccess {
                                ctx.say(if (isNew) "تم إضافة الشخص." else "تم حفظ التعديلات.")
                                ctx.pop()
                            }.onFailure { error = it.fsMessage("تعذر الحفظ.") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/* ============================================================== classes */

@Composable
fun ClassesScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }
    val canManage = ctx.profile?.canManageClasses() == true

    LaunchedEffect(refresh) {
        val result = apiResult { ctx.api.listOf("/classes") }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الفصول.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الفصول",
            subtitle = "${rows?.size ?: 0} فصل",
            onBack = { ctx.pop() },
            actions = {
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
            when {
                error != null && rows == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                rows == null -> item { LoadingBox() }
                rows!!.isEmpty() -> item { EmptyBox("مفيش فصول", "أضف أول فصل للبدء.", "🏫") }
                else -> items(rows!!, key = { it.s("id") }) { row ->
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
                                    RoundGlyph("✏️", onClick = { editing = row; showForm = true }, size = 32.dp)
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
        val current = editing
        FormSheet(
            title = if (current == null) "فصل جديد" else "تعديل الفصل",
            fields = listOf(
                FormField("name", "اسم الفصل", current?.s("name").orEmpty()),
                FormField("academic_year", "السنة الدراسية", current?.s("academic_year").orEmpty(), hint = "مثال: 2026/2027")
            ),
            submitLabel = if (current == null) "إضافة" else "حفظ",
            onDismiss = { showForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "name" to jStr(values["name"].orEmpty().trim()),
                        "academic_year" to jStrOpt(values["academic_year"])
                    )
                    val result = apiResult {
                        if (current == null) ctx.api.mutate("POST", "/classes", body)
                        else ctx.api.mutate("PATCH", "/classes/${current.s("id")}", body)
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
            }
        )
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
