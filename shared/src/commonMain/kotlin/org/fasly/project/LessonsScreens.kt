package org.fasly.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import org.fasly.project.auth.canSeeLessons
import org.fasly.project.auth.canWriteReferences
import org.fasly.project.auth.canSendNotifications
import org.fasly.project.auth.canSeeMyMissions
import org.fasly.project.auth.canSeePlan
import org.fasly.project.auth.canWriteLessons

/* ================================================================ lessons */

@Composable
fun LessonsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var lessons by remember { mutableStateOf<List<JsonObject>?>(null) }
    var plan by remember { mutableStateOf<List<JsonObject>?>(null) }
    var missions by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var showLessonForm by remember { mutableStateOf(false) }
    val p = ctx.profile
    val canWrite = p?.canWriteLessons() == true

    LaunchedEffect(refresh, ctx.selectedClassId, tab, ctx.churchId) {
        val result: Result<Triple<List<JsonObject>, List<JsonObject>, List<JsonObject>>> = apiResult {
            when (tab) {
                0 -> Triple<List<JsonObject>, List<JsonObject>, List<JsonObject>>(ctx.api.listOf("/lessons", mapOf("class_id" to ctx.selectedClassId.orEmpty())), emptyList(), emptyList())
                1 -> Triple<List<JsonObject>, List<JsonObject>, List<JsonObject>>(emptyList(), ctx.api.listOf("/plan", mapOf("class_id" to ctx.selectedClassId.orEmpty())), emptyList())
                else -> Triple<List<JsonObject>, List<JsonObject>, List<JsonObject>>(emptyList(), emptyList(), ctx.api.listOf("/missions/mine"))
            }
        }
        result.onSuccess { (l, pl, m) ->
            if (tab == 0) lessons = l
            if (tab == 1) plan = pl
            if (tab == 2) missions = m
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل البيانات.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الدروس والخطة",
            subtitle = ctx.selectedClass?.name ?: "توزيعات المنهج ومهام الخدام",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        val tabs = buildList {
            add("الدروس")
            if (p?.canSeePlan() == true) add("الخطة")
            if (p?.canSeeMyMissions() == true) add("مهامي")
        }
        val safeTab = tab.coerceIn(0, tabs.size - 1)
        TabsBar(tabs, safeTab, { tab = it })
        val tabName = tabs.getOrElse(safeTab) { tabs.first() }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (tabName != "مهامي") {
                item { ChurchChips(ctx) }
                item { ClassChips(ctx) }
            }
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }

            if (tabName == "الدروس") {
                if (canWrite) {
                    item {
                        FsButton("＋ إضافة درس جديد", onClick = { showLessonForm = true }, kind = "soft", modifier = Modifier.fillMaxWidth())
                    }
                }
                when {
                    lessons == null -> item { LoadingBox() }
                    lessons!!.isEmpty() -> item { EmptyBox("مفيش دروس", "لسه مفيش دروس مسجلة للفصل ده.", "📖") }
                    else -> items(lessons!!, key = { it.s("id", "lesson_id") }) { lesson ->
                        val title = lesson.s("title", "name", "lesson_title").ifBlank { "درس #${lesson.s("id", "lesson_id")}" }
                        ListCard(
                            title = title,
                            subtitle = listOfNotNull(
                                lesson.sOrNull("lesson_type_name", "type_name"),
                                lesson.sOrNull("teacher_name"),
                                lesson.sOrNull("lesson_date", "date")
                            ).joinToString(" · ").ifBlank { null },
                            meta = lesson.sOrNull("notes", "note"),
                            leading = { Text("📖", style = MaterialTheme.typography.titleLarge) }
                        )
                    }
                }
            } else if (tabName == "الخطة") {
                when {
                    plan == null -> item { LoadingBox() }
                    plan!!.isEmpty() -> item { EmptyBox("مفيش خطة", "لسه مفيش فقرات في خطة الفصل.", "🗓️") }
                    else -> items(plan!!, key = { it.s("id", "plan_id", "assign_id") }) { row ->
                        val title = row.s("title", "lesson_title", "name").ifBlank { "فقرة #${row.s("id", "plan_id")}" }
                        ListCard(
                            title = title,
                            subtitle = listOfNotNull(
                                row.sOrNull("scheduled_date", "date"),
                                row.sOrNull("teacher_name"),
                                row.sOrNull("lesson_type_name")
                            ).joinToString(" · ").ifBlank { null },
                            meta = row.sOrNull("status_label", "status"),
                            leading = { Text("🗓️", style = MaterialTheme.typography.titleLarge) }
                        )
                    }
                }
            } else {
                when {
                    missions == null -> item { LoadingBox() }
                    missions!!.isEmpty() -> item { EmptyBox("مفيش مهام", "مفيش مهام مسندة ليك حالياً.", "✅") }
                    else -> items(missions!!, key = { it.s("id", "mission_id") }) { m ->
                        val title = m.s("title", "lesson_title", "name").ifBlank { "مهمة #${m.s("id", "mission_id")}" }
                        ListCard(
                            title = title,
                            subtitle = listOfNotNull(
                                m.sOrNull("assign_date", "date"),
                                m.sOrNull("class_name"),
                                m.sOrNull("lesson_type_name")
                            ).joinToString(" · ").ifBlank { null },
                            meta = m.sOrNull("notes", "note"),
                            leading = { Text("✅", style = MaterialTheme.typography.titleLarge) }
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    if (showLessonForm) {
        FormSheet(
            title = "درس جديد",
            fields = listOf(
                FormField("title", "عنوان الدرس", ""),
                FormField("lesson_date", "التاريخ (YYYY-MM-DD)", todayIso()),
                FormField("lesson_type_id", "نوع الدرس", "", options = null, hint = "اتركه فارغاً للنوع الافتراضي"),
                FormField("notes", "ملاحظات", "", multiline = true)
            ),
            submitLabel = "إضافة",
            onDismiss = { showLessonForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "title" to jStr(values["title"].orEmpty().trim()),
                        "lesson_date" to jStrOpt(values["lesson_date"]),
                        "class_id" to jOptNum(ctx.selectedClassId),
                        "notes" to jStrOpt(values["notes"])
                    )
                    val result = apiResult { ctx.api.mutate("POST", "/lessons", body) }
                    if (result.isSuccess) { showLessonForm = false; refresh += 1; ctx.say("تمت إضافة الدرس.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإضافة.") ?: "")
                }
            }
        )
    }
}

/* ============================================================= references */

@Composable
fun ReferencesScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var folders by remember { mutableStateOf<List<JsonObject>?>(null) }
    var query by remember { mutableStateOf("") }
    var searchFolders by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var searchFiles by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var activeFolder by remember { mutableStateOf<JsonObject?>(null) }
    var files by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var showFolderForm by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf("") }
    val canWrite = ctx.profile?.canWriteReferences() == true

    LaunchedEffect(refresh, ctx.churchId) {
        val result = apiResult { ctx.api.listOf("/reference-folders") }
        result.onSuccess { folders = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل المراجع.") }
    }
    LaunchedEffect(activeFolder?.s("id", "folder_id"), refresh) {
        val id = activeFolder?.s("id", "folder_id") ?: return@LaunchedEffect
        files = null
        files = apiResult { ctx.api.listOf("/reference-folders/$id/images") }.getOrNull() ?: emptyList()
    }
    LaunchedEffect(query, ctx.churchId) {
        val q = query.trim()
        if (q.isEmpty()) { searchFolders = emptyList(); searchFiles = emptyList(); return@LaunchedEffect }
        searching = true
        val result = apiResult { ctx.api.objOf("/reference-folders/search", mapOf("q" to q)) }
        searching = false
        result.onSuccess {
            searchFolders = it?.list("folders").orEmpty()
            searchFiles = it?.list("files").orEmpty()
        }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "المراجع",
            subtitle = "مكتبة الفولدرات والملفات",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                if (canWrite) {
                    RoundGlyph("＋", onClick = { folderName = ""; showFolderForm = true }, tint = NavyDark, bg = Gold, size = 34.dp)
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
            item { SearchField(query, { query = it }, "ابحث في الفولدرات والملفات...") }
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }

            if (query.isNotBlank()) {
                if (searching) item { LoadingBox(label = "جاري البحث...") }
                if (searchFolders.isNotEmpty()) {
                    item { SectionHeader("فولدرات", "${searchFolders.size}") }
                    items(searchFolders, key = { "sf-" + it.s("id", "folder_id") }) { f ->
                        FolderRow(f) { activeFolder = f; files = null }
                    }
                }
                if (searchFiles.isNotEmpty()) {
                    item { SectionHeader("ملفات", "${searchFiles.size}") }
                    items(searchFiles, key = { "sfile-" + it.s("id", "image_id", "file_id") }) { file ->
                        FileRow(file)
                    }
                }
                if (!searching && searchFolders.isEmpty() && searchFiles.isEmpty()) {
                    item { EmptyBox("لا نتائج", "مفيش نتائج مطابقة للبحث.", "🔍") }
                }
            } else {
                when {
                    folders == null -> item { LoadingBox() }
                    folders!!.isEmpty() -> item { EmptyBox("مفيش فولدرات", "لسه مفيش مراجع مضافة.", "📚") }
                    else -> items(folders!!, key = { it.s("id", "folder_id") }) { f ->
                        FolderRow(f) { activeFolder = f; files = null }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    activeFolder?.let { folder ->
        Sheet("📁 ${folder.s("name").ifBlank { "فولدر" }}", onDismiss = { activeFolder = null; files = null }) {
            when {
                files == null -> LoadingBox(label = "جاري تحميل الملفات...")
                files!!.isEmpty() -> EmptyBox("مفيش ملفات", "الفولدر ده فاضي.", "📄")
                else -> files!!.forEach { file -> FileRow(file) }
            }
        }
    }

    if (showFolderForm) {
        FormSheet(
            title = "فولدر جديد",
            fields = listOf(FormField("name", "اسم الفولدر", folderName)),
            submitLabel = "إنشاء",
            onDismiss = { showFolderForm = false },
            onSubmit = { values ->
                scope.launch {
                    val result = apiResult {
                        ctx.api.mutate("POST", "/reference-folders", jsonObjectOf("name" to jStr(values["name"].orEmpty().trim())))
                    }
                    if (result.isSuccess) { showFolderForm = false; refresh += 1; ctx.say("تم إنشاء الفولدر.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإنشاء.") ?: "")
                }
            }
        )
    }
}

@Composable
private fun FolderRow(folder: JsonObject, onClick: () -> Unit) {
    ListCard(
        title = folder.s("name").ifBlank { "فولدر" },
        subtitle = "${folder.i("images_count", "files_count", "count")} ملف",
        leading = { Text("📁", style = MaterialTheme.typography.titleLarge) },
        onClick = onClick
    )
}

@Composable
private fun FileRow(file: JsonObject) {
    val name = file.s("title", "file_name", "name").ifBlank { "ملف" }
    ListCard(
        title = name,
        subtitle = listOfNotNull(file.sOrNull("note"), file.sOrNull("folder_name"), file.sOrNull("created_at")).joinToString(" · ").ifBlank { null },
        leading = { Text("📄", style = MaterialTheme.typography.titleLarge) }
    )
}

/* ============================================================= subscription */

@Composable
fun SubscriptionScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    val isSuper = ctx.profile?.roleKey == "super_admin"
    LaunchedEffect(refresh, ctx.churchId) {
        if (isSuper && ctx.churchId.isNullOrBlank()) {
            data = null
            error = null
            return@LaunchedEffect
        }
        val result = apiResult {
            val churchId = if (isSuper) ctx.churchId else (ctx.churchId ?: ctx.profile?.churchId)
            ctx.api.objOf("/saas/subscription", if (churchId != null) mapOf("church_id" to churchId) else emptyMap())
        }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الاشتراك.") }
    }
    val sub = data?.o("subscription") ?: data
    val plan = sub?.o("plan") ?: sub

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الاشتراك",
            subtitle = "باقة الكنيسة وتاريخ التجديد",
            onBack = { ctx.pop() },
            actions = { RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp) }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ChurchChips(ctx) }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                isSuper && ctx.churchId.isNullOrBlank() -> item { EmptyBox("اختار كنيسة", "اختار كنيسة من فوق لعرض اشتراكها.", "⛪") }
                data == null -> item { LoadingBox() }
                else -> {
                    item {
                        FsCard(gradient = PosterGradients[0], padding = 20.dp) {
                            Text("الباقة الحالية", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                            Text(
                                plan?.s("name", "plan_name").orEmpty().ifBlank { "بدون باقة" },
                                style = MaterialTheme.typography.headlineMedium, color = Color.White
                            )
                            Text(
                                listOfNotNull(
                                    sub?.sOrNull("status_label", "status"),
                                    sub?.sOrNull("expiry_date", "expires_at")?.let { "ينتهي في $it" },
                                    sub?.sOrNull("days_left", "remaining_days")?.let { "متبقي $it يوم" }
                                ).joinToString(" · ").ifBlank { "—" },
                                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                    val usage = sub?.o("usage") ?: sub?.o("limits") ?: sub
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("الأشخاص", "${formatNumber(usage?.n("persons_used", "persons"))} / ${formatNumber(usage?.n("persons_limit", "max_persons"))}", "👥", Primary, Modifier.weight(1f))
                            StatTile("الخدام", "${formatNumber(usage?.n("servants_used", "teachers"))}", "🧑‍🏫", Teal, Modifier.weight(1f))
                        }
                    }
                    val features = ((data?.list("features") ?: emptyList()) + (plan?.list("features") ?: emptyList())).distinct()
                    if (features.isNotEmpty()) {
                        item {
                            FsCard {
                                Text("مميزات الباقة", style = MaterialTheme.typography.titleMedium, color = Navy)
                                features.forEach { f ->
                                    val name = f.s("name", "title").ifBlank { f.s("key") }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(if (f.b("enabled", "included") || f.s("enabled").isEmpty()) "✓" else "✕", color = if (f.b("enabled", "included") || f.s("enabled").isEmpty()) Success else Info)
                                        Spacer(Modifier.width(8.dp))
                                        Text(name, style = MaterialTheme.typography.bodyMedium, color = Navy)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/* ============================================================= notifications */

@Composable
fun NotificationsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<JsonObject?>(null) }
    var log by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val canSend = ctx.profile?.canSendNotifications() == true

    LaunchedEffect(refresh, ctx.selectedClassId, tab) {
        val result = apiResult {
            if (tab == 0) {
                val params = ctx.selectedClassId?.let { mapOf("class_id" to it) } ?: emptyMap()
                ctx.api.objOf("/notifications/status", params) to emptyList<JsonObject>()
            } else {
                val params = ctx.selectedClassId?.let { mapOf("class_id" to it) } ?: emptyMap()
                null to ctx.api.listOf("/notifications/log", params)
            }
        }
        result.onSuccess { (s, l) ->
            if (tab == 0) status = s else log = l
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل الإشعارات.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الإشعارات",
            subtitle = ctx.selectedClass?.name ?: "إرسال ومتابعة التنبيهات",
            onBack = { ctx.pop() },
            actions = { RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp) }
        )
        TabsBar(listOf(if (canSend) "إرسال" else "الحالة", "السجل"), tab, { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }
            if (tab == 0) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("المشتركين", formatNumber(status?.n("subscribed", "subscribers", "total")), "📲", Primary, Modifier.weight(1f))
                        StatTile("المفعّلين", formatNumber(status?.n("active", "enabled", "ready")), "🔔", Teal, Modifier.weight(1f))
                    }
                }
                if (canSend) {
                    item {
                        FsCard {
                            Text("إرسال إشعار", style = MaterialTheme.typography.titleMedium, color = Navy)
                            OutlinedField("عنوان الإشعار", title, { title = it })
                            OutlinedField("نص الإشعار", body, { body = it })
                            FsButton(
                                if (sending) "جاري الإرسال..." else "إرسال للفصل المحدد",
                                enabled = !sending && title.isNotBlank() && body.isNotBlank(),
                                onClick = {
                                    scope.launch {
                                        sending = true
                                        val payload = jsonObjectOf(
                                            "title" to jStr(title.trim()),
                                            "body" to jStr(body.trim()),
                                            "class_id" to jOptNum(ctx.selectedClassId)
                                        )
                                        val result = apiResult { ctx.api.mutate("POST", "/notifications/send", payload) }
                                        sending = false
                                        if (result.isSuccess) { title = ""; body = ""; ctx.say("تم إرسال الإشعار."); refresh += 1 }
                                        else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإرسال.") ?: "")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                when {
                    log == null -> item { LoadingBox() }
                    log!!.isEmpty() -> item { EmptyBox("مفيش سجل", "لسه مفيش إشعارات مرسلة.", "📨") }
                    else -> items(log!!, key = { it.s("id", "log_id") }) { row ->
                        ListCard(
                            title = row.s("title").ifBlank { "إشعار" },
                            subtitle = listOfNotNull(row.sOrNull("body"), row.sOrNull("created_at")).joinToString(" · "),
                            meta = listOfNotNull(
                                row.sOrNull("sent_by_name", "sender_name"),
                                row.n("sent_count", "delivered")?.let { "تم الإرسال لـ ${formatNumber(it)}" }
                            ).joinToString(" · ").ifBlank { null },
                            leading = { Text("📨", style = MaterialTheme.typography.titleLarge) }
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/* ================================================================== inbox */

@Composable
fun InboxScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var unread by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh) {
        val result = apiResult {
            val list = ctx.api.listOf("/notifications/inbox")
            val count = runCatching {
                val raw = ctx.api.request("GET", "/notifications/inbox/unread").data
                (raw as? JsonObject)?.n("count", "unread")?.toInt() ?: list.count { !it.b("is_read", "read") }
            }.getOrDefault(0)
            list to count
        }
        result.onSuccess { (list, count) -> rows = list; unread = count; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل صندوق الرسائل.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "صندوق الرسائل",
            subtitle = if (unread > 0) "$unread رسالة غير مقروءة" else "كل الرسائل مقروءة",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                if (unread > 0) {
                    RoundGlyph("✓✓", onClick = {
                        scope.launch {
                            val result = apiResult { ctx.api.mutate("PATCH", "/notifications/inbox/read-all", jsonObjectOf()) }
                            if (result.isSuccess) { refresh += 1; ctx.say("تم تعليم الكل كمقروء.") }
                            else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر التنفيذ.") ?: "")
                        }
                    }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }
            when {
                rows == null -> item { LoadingBox() }
                rows!!.isEmpty() -> item { EmptyBox("مفيش رسائل", "الصندوق فاضي حالياً.", "📬") }
                else -> items(rows!!, key = { it.s("id", "inbox_id") }) { msg ->
                    val read = msg.b("is_read", "read")
                    FsCard(onClick = {
                        if (!read) {
                            scope.launch {
                                apiResult { ctx.api.mutate("PATCH", "/notifications/inbox/${msg.s("id", "inbox_id")}/read", jsonObjectOf()) }
                                refresh += 1
                            }
                        }
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (read) "📭" else "📬", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(msg.s("title").ifBlank { "رسالة" }, style = MaterialTheme.typography.titleSmall, color = Navy)
                                Text(msg.s("body").ifBlank { msg.s("message") }, style = MaterialTheme.typography.bodySmall, color = Info)
                                msg.sOrNull("created_at")?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Info) }
                            }
                            if (!read) FsBadge("جديدة", Primary, PrimarySoft)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/* ============================================================ boy account */

@Composable
fun BoyAccountScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        val result = apiResult { ctx.api.objOf("/boy/me/overview") }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل بياناتك.") }
    }
    val boy = data?.o("boy")
    val name = boy?.s("full_name", "big_name", "name")?.ifBlank { null }
        ?: ctx.profile?.displayName?.ifBlank { null } ?: "ملفي"
    val stats = data?.o("stats") ?: data?.o("summary") ?: data
    val trips = data?.list("trips").orEmpty()
    val tasks = data?.list("tasks").orEmpty()
    val tokens = data?.n("tokens", "balance", "tokens_balance") ?: boy?.n("tokens", "balance")

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "ملفي",
            subtitle = ctx.roleLabel(),
            actions = { RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp) }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                FsCard(gradient = PosterGradients[0], padding = 20.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(name, 56.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text(
                                listOfNotNull(
                                    boy?.sOrNull("class_name") ?: ctx.profile?.assignments?.firstOrNull { it.roleKey == "user" }?.className,
                                    boy?.sOrNull("phone") ?: ctx.profile?.phone
                                ).joinToString(" · ").ifBlank { "—" },
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f)
                            )
                        }
                        FsButton("تعديل", onClick = { editing = true }, kind = "soft")
                    }
                    Text(
                        "رصيد الطايو: ${formatNumber(tokens)}",
                        style = MaterialTheme.typography.titleMedium, color = Gold
                    )
                }
            }
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }
            if (data == null && error == null) item { LoadingBox() }
            if (data != null) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("نسبة الحضور", "${formatNumber(stats?.n("attendance_percent", "attendance"))}%", "📅", Primary, Modifier.weight(1f))
                        StatTile("حضور القداس", "${formatNumber(stats?.n("liturgy_percent", "liturgy"))}%", "⛪", Teal, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("حفظ المسابقات", formatNumber(stats?.n("tasks_received", "recitation", "received")), "🏆", Orange, Modifier.weight(1f))
                        StatTile("الرحلات", "${trips.size}", "🚌", Purple, Modifier.weight(1f))
                    }
                }
                if (trips.isNotEmpty()) {
                    item { SectionHeader("الرحلات", "${trips.size}") }
                    items(trips, key = { "trip-" + it.s("id", "trip_id") }) { trip ->
                        val tripId = trip.s("trip_id", "id")
                        val paid = trip.b("paid", "is_paid")
                        ListCard(
                            title = trip.s("trip_name", "name", "title").ifBlank { "رحلة" },
                            subtitle = listOfNotNull(
                                trip.sOrNull("trip_date", "date"),
                                trip.sOrNull("amount", "price")?.let { "الاشتراك: $it" }
                            ).joinToString(" · "),
                            leading = { Text("🚌", style = MaterialTheme.typography.titleLarge) },
                            trailing = {
                                if (paid) FsBadge("مدفوع", Success, SuccessSoft)
                                else FsButton("ادفع من الطايو", onClick = {
                                    scope.launch {
                                        val result = apiResult { ctx.api.mutate("POST", "/boy/me/trips/$tripId/pay-tokens", jsonObjectOf()) }
                                        if (result.isSuccess) { refresh += 1; ctx.say("تم الدفع من الطايو.") }
                                        else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الدفع.") ?: "")
                                    }
                                }, kind = "soft")
                            }
                        )
                    }
                }
                if (tasks.isNotEmpty()) {
                    item { SectionHeader("المسابقات", "${tasks.size}") }
                    items(tasks, key = { "task-" + it.s("id", "task_id", "task_name") }) { task ->
                        ListCard(
                            title = task.s("task_name", "name", "title").ifBlank { "مسابقة" },
                            subtitle = listOfNotNull(task.sOrNull("date"), task.sOrNull("value", "status")).joinToString(" · ").ifBlank { null },
                            leading = { Text("🏆", style = MaterialTheme.typography.titleLarge) }
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    if (editing) {
        FormSheet(
            title = "تعديل بياناتي",
            fields = listOf(
                FormField("phone", "رقم الهاتف", ctx.profile?.phone.orEmpty()),
                FormField("phone_2", "رقم إضافي", ""),
                FormField("zone", "الزنقة / المنطقة", ""),
                FormField("address", "العنوان", "", multiline = true)
            ),
            submitLabel = "حفظ",
            onDismiss = { editing = false },
            onSubmit = { values ->
                scope.launch {
                    val payload = jsonObjectOf(
                        "phone" to jStrOpt(values["phone"]),
                        "phone_2" to jStrOpt(values["phone_2"]),
                        "zone" to jStrOpt(values["zone"]),
                        "address" to jStrOpt(values["address"])
                    )
                    val result = apiResult { ctx.api.mutate("PATCH", "/boy/me/profile", payload) }
                    if (result.isSuccess) {
                        editing = false
                        refresh += 1
                        ctx.say("تم حفظ البيانات.")
                        ctx.reloadSession()
                    } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                }
            }
        )
    }
}
