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
import org.fasly.project.auth.canRunPromotions
import org.fasly.project.auth.canSetTokenBudget
import org.fasly.project.auth.canWriteTokens
import org.fasly.project.data.DirectoryRow
import org.fasly.project.data.boysOf

/* =============================================================== tokens */

@Composable
fun TokensScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var budget by remember { mutableStateOf<JsonObject?>(null) }
    var standings by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var selectedBoy by remember { mutableStateOf<DirectoryRow?>(null) }
    var wallet by remember { mutableStateOf<JsonObject?>(null) }
    var walletLoading by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf<String?>(null) } // send | adjust | teamSend | adjustBudget
    var activeTeam by remember { mutableStateOf<JsonObject?>(null) }
    var search by remember { mutableStateOf("") }
    val (dir, _) = rememberDirectory(ctx)
    val boys = (dir ?: emptyList()).boysOf(ctx.selectedClassId)
    val canWrite = ctx.profile?.canWriteTokens() == true
    val canBudget = ctx.profile?.canSetTokenBudget() == true

    LaunchedEffect(refresh, ctx.selectedClassId, tab) {
        val result = apiResult {
            val classId = ctx.selectedClassId.orEmpty()
            val b = runCatching { ctx.api.listOf("/wallet/budgets", mapOf("class_id" to classId)).firstOrNull() }.getOrNull()
            val s = if (tab == 1) runCatching { ctx.api.listOf("/wallet/teams/standings", mapOf("class_id" to classId)) }.getOrDefault(emptyList()) else emptyList()
            b to s
        }
        result.onSuccess { (b, s) -> budget = b; standings = s; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل الطايو.") }
    }
    LaunchedEffect(selectedBoy?.assignmentId, refresh) {
        val id = selectedBoy?.assignmentId ?: return@LaunchedEffect
        walletLoading = true
        wallet = apiResult { ctx.api.objOf("/wallet/boys/$id") }.getOrNull()
        walletLoading = false
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الطايو",
            subtitle = ctx.selectedClass?.name ?: "محافظ الأولاد وترتيب الفرق",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        TabsBar(listOf("الأولاد", "الفرق"), tab, { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item {
                FsCard(gradient = PosterGradients[2], padding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("رصيد الفصل", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(
                                budget?.let { "المستخدم ${formatNumber(it.n("used"))} من ${formatNumber(it.n("limit_amount"))} · المتبقي ${formatNumber(it.n("remaining"))}" }
                                    ?: "لسه مفيش حد طايو للفصل ده",
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f)
                            )
                        }
                        if (canBudget) {
                            FsButton("تحديد الحد", onClick = { action = "budget" }, kind = "soft")
                        }
                    }
                }
            }
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }
            if (tab == 0) {
                item { SearchField(search, { search = it }, "ابحث باسم الولد...") }
                val visibleBoys = boys.filter {
                    matchesArabicSearch(it.fullName, search) ||
                        (search.isNotBlank() && it.phone.contains(search.trim()))
                }
                when {
                    dir == null -> item { LoadingBox() }
                    boys.isEmpty() -> item { EmptyBox("مفيش أولاد", "لا يوجد أولاد في هذا الفصل.", "👦") }
                    visibleBoys.isEmpty() -> item { EmptyBox("لا توجد نتائج", "جرّب بحث تاني.", "🔍") }
                    else -> items(visibleBoys, key = { it.assignmentId }) { boy ->
                        ListCard(
                            title = boy.fullName,
                            subtitle = boy.className.ifBlank { null },
                            leading = { Avatar(boy.fullName, 40.dp) },
                            onClick = {
                                selectedBoy = boy
                                wallet = null
                                action = "send"
                            },
                            trailing = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (canWrite) {
                                        RoundGlyph("＋", onClick = { selectedBoy = boy; wallet = null; action = "send" }, size = 32.dp, tint = NavyDark, bg = Gold)
                                        RoundGlyph("±", onClick = { selectedBoy = boy; wallet = null; action = "adjust" }, size = 32.dp, tint = Primary, bg = PrimarySoft)
                                    }
                                    RoundGlyph("👁", onClick = { selectedBoy = boy; wallet = null }, size = 32.dp)
                                }
                            }
                        )
                    }
                }
            } else {
                when {
                    standings == null -> item { EmptyBox("اختر الفصل", "ترتيب الفرق يظهر بعد اختيار الفصل.", "🏅") }
                    standings!!.isEmpty() -> item { EmptyBox("مفيش فرق", "لا توجد فرق في الفصل ده.", "🚩") }
                    else -> items(standings!!, key = { it.s("team_id") }) { row ->
                        ListCard(
                            title = row.s("team_name").ifBlank { "فريق" },
                            subtitle = "رصيد: ${formatNumber(row.n("balance"))} · استلم: ${formatNumber(row.n("total_received"))} · خصم: ${formatNumber(row.n("total_deducted"))}",
                            leading = { Avatar(row.s("team_name"), 40.dp) },
                            trailing = if (canWrite) {
                                {
                                    RoundGlyph("＋", onClick = { activeTeam = row; action = "teamSend" }, size = 32.dp, tint = NavyDark, bg = Gold)
                                }
                            } else null
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    // Boy wallet details + actions
    selectedBoy?.let { boy ->
        val balance = wallet?.n("balance")
        Sheet("طايو ${boy.fullName}", onDismiss = { selectedBoy = null; action = null; wallet = null }) {
            FsCard(gradient = PosterGradients[3], padding = 18.dp) {
                Text("الرصيد الحالي", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                Text(
                    if (walletLoading) "..." else formatNumber(balance),
                    style = MaterialTheme.typography.headlineLarge, color = Color.White
                )
            }
            if (canWrite) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsButton("إرسال طايو", onClick = { action = "send" }, modifier = Modifier.weight(1f), glyph = "🎁")
                    FsButton("تعديل", onClick = { action = "adjust" }, kind = "soft", modifier = Modifier.weight(1f), glyph = "±")
                }
            }
            val txs = wallet?.list("transactions").orEmpty()
            if (txs.isNotEmpty()) {
                Text("الحركات", style = MaterialTheme.typography.titleMedium, color = Navy)
                txs.take(20).forEach { tx ->
                    ListCard(
                        title = "${formatNumber(tx.n("amount"))} طايو",
                        subtitle = tx.s("note").ifBlank { tx.s("kind") },
                        meta = listOfNotNull(
                            tx.sOrNull("created_at")?.take(10)?.let { formatDateAr(it) },
                            tx.sOrNull("created_by_name")
                        ).joinToString(" · ")
                    )
                }
            }
        }
    }

    // Forms driven by the action state
    when (action) {
        "send", "adjust" -> {
            val boy = selectedBoy
            if (boy != null) {
                FormSheet(
                    title = if (action == "send") "إرسال طايو لـ ${boy.fullName}" else "تعديل طايو ${boy.fullName}",
                    fields = listOfNotNull(
                        if (action == "adjust") FormField(
                            "direction", "الاتجاه", "charge",
                            options = listOf("charge" to "شحن", "deduct" to "خصم")
                        ) else null,
                        FormField("amount", "العدد", "", number = true),
                        FormField("note", "ملاحظة", "")
                    ),
                    submitLabel = "تنفيذ",
                    onDismiss = { action = null },
                    onSubmit = { values ->
                        scope.launch {
                            val amount = (values["amount"]?.trim()?.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }
                            if (amount <= 0.0) { ctx.say("أدخل عدداً صحيحاً."); return@launch }
                            val body = if (action == "send") {
                                jsonObjectOf(
                                    "boy_assignment_id" to jNum(boy.assignmentId),
                                    "amount" to kotlinx.serialization.json.JsonPrimitive(amount),
                                    "note" to jStrOpt(values["note"])
                                )
                            } else {
                                jsonObjectOf(
                                    "boy_assignment_id" to jNum(boy.assignmentId),
                                    "direction" to jStr(values["direction"] ?: "charge"),
                                    "amount" to kotlinx.serialization.json.JsonPrimitive(amount),
                                    "note" to jStrOpt(values["note"])
                                )
                            }
                            val result = apiResult {
                                ctx.api.mutate("POST", if (action == "send") "/wallet/send" else "/wallet/adjust", body)
                            }
                            if (result.isSuccess) {
                                val wasSend = action == "send"
                                val isDeduct = action == "adjust" && (values["direction"] ?: "charge") == "deduct"
                                action = null
                                refresh += 1
                                ctx.say(
                                    when {
                                        wasSend -> "تم إرسال الطايو واتخصم من رصيد الفصل."
                                        isDeduct -> "تم خصم الطايو واتزاد رصيد الفصل."
                                        else -> "تم شحن الطايو واتخصم من رصيد الفصل."
                                    }
                                )
                            } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر تنفيذ العملية.") ?: "")
                        }
                    }
                )
            }
        }
        "teamSend" -> {
            val team = activeTeam
            if (team != null) {
                FormSheet(
                    title = "إرسال طايو لفريق ${team.s("team_name")}",
                    fields = listOf(
                        FormField("amount", "العدد", "", number = true),
                        FormField("note", "ملاحظة", "")
                    ),
                    submitLabel = "إرسال",
                    onDismiss = { action = null; activeTeam = null },
                    onSubmit = { values ->
                        scope.launch {
                            val amount = (values["amount"]?.trim()?.toDoubleOrNull() ?: 0.0).let { kotlin.math.abs(it) }
                            if (amount <= 0.0) { ctx.say("أدخل عدداً صحيحاً."); return@launch }
                            val result = apiResult {
                                ctx.api.mutate(
                                    "POST", "/wallet/teams/send",
                                    jsonObjectOf(
                                        "team_id" to jNum(team.s("team_id")),
                                        "amount" to kotlinx.serialization.json.JsonPrimitive(amount),
                                        "note" to jStrOpt(values["note"])
                                    )
                                )
                            }
                            if (result.isSuccess) { action = null; activeTeam = null; refresh += 1; ctx.say("تم إرسال الطايو للفريق.") }
                            else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإرسال.") ?: "")
                        }
                    }
                )
            }
        }
        "budget" -> {
            FormSheet(
                title = "حد طايو الفصل",
                fields = listOf(
                    FormField("limit_amount", "الحد الأقصى", budget?.sOrNull("limit_amount") ?: "", number = true)
                ),
                submitLabel = "حفظ",
                onDismiss = { action = null },
                onSubmit = { values ->
                    scope.launch {
                        val limit = values["limit_amount"]?.trim()?.toDoubleOrNull() ?: 0.0
                        val result = apiResult {
                            ctx.api.mutate(
                                "PUT", "/wallet/budgets",
                                jsonObjectOf(
                                    "class_id" to jOptNum(ctx.selectedClassId),
                                    "limit_amount" to kotlinx.serialization.json.JsonPrimitive(limit)
                                )
                            )
                        }
                        if (result.isSuccess) { action = null; refresh += 1; ctx.say("تم حفظ الحد.") }
                        else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                    }
                }
            )
        }
    }
}

/* =========================================================== promotions */

@Composable
fun PromotionsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var years by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var fromYear by remember { mutableStateOf<String?>(null) }
    var toYear by remember { mutableStateOf<String?>(null) }
    var fromClass by remember { mutableStateOf<String?>(null) }
    var toClass by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<List<JsonObject>?>(null) }
    var previewing by remember { mutableStateOf(false) }
    var committing by remember { mutableStateOf(false) }
    var showYearForm by remember { mutableStateOf(false) }
    var editingYear by remember { mutableStateOf<JsonObject?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    var pastYears by remember { mutableStateOf<List<JsonObject>?>(null) }
    var activePast by remember { mutableStateOf<String?>(null) }
    var pastDetail by remember { mutableStateOf<JsonObject?>(null) }

    LaunchedEffect(refresh, ctx.churchId) {
        val result = apiResult { ctx.api.listOf("/service-years") }
        result.onSuccess { rows ->
            years = rows.sortedByDescending { it.s("name") }
            error = null
            if (fromYear == null) years!!.firstOrNull()?.sOrNull("id")?.let { fromYear = it }
            if (toYear == null) years!!.getOrNull(1)?.sOrNull("id")?.let { toYear = it }
        }.onFailure { error = it.fsMessage("تعذر تحميل سنوات الخدمة.") }
    }
    LaunchedEffect(tab) {
        if (tab == 2 && pastYears == null) {
            pastYears = apiResult { ctx.api.listOf("/promotions/past-years") }.getOrNull() ?: emptyList()
        }
    }
    LaunchedEffect(activePast) {
        val id = activePast ?: return@LaunchedEffect
        pastDetail = null
        pastDetail = apiResult { ctx.api.objOf("/promotions/past-years/$id") }.getOrNull()
    }

    val yearList = years.orEmpty()
    val fromYearObj = yearList.firstOrNull { it.s("id") == fromYear }
    val toYearObj = yearList.firstOrNull { it.s("id") == toYear }
    val fromClasses = ctx.classes.filter { sameYear(it.academicYear, fromYearObj?.s("name")) }
    val toClasses = ctx.classes.filter { sameYear(it.academicYear, toYearObj?.s("name")) }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الترقية السنوية",
            subtitle = "ترقية الأولاد وإقفال تعيينات الخدام",
            onBack = { ctx.pop() },
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1; pastYears = null; pastDetail = null }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        TabsBar(listOf("الترقية", "السنوات", "السنوات الماضية"), tab, { tab = it; preview = null })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ChurchChips(ctx, onChanged = { refresh += 1; preview = null }) }
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }
            if (tab == 0) {
                item {
                    FsCard {
                        Text("١. اختر السنة الحالية والقادمة", style = MaterialTheme.typography.titleMedium, color = Navy)
                        Text("من سنة", style = MaterialTheme.typography.labelLarge, color = Info)
                        ChipRow {
                            yearList.forEach { y -> FsChip(y.s("name"), fromYear == y.s("id"), { fromYear = y.s("id") }) }
                        }
                        Text("إلى سنة", style = MaterialTheme.typography.labelLarge, color = Info)
                        ChipRow {
                            yearList.forEach { y -> FsChip(y.s("name"), toYear == y.s("id"), { toYear = y.s("id") }) }
                        }
                    }
                }
                item {
                    FsCard {
                        Text("٢. اختر الفصول", style = MaterialTheme.typography.titleMedium, color = Navy)
                        Text("من فصل (سنة ${fromYearObj?.s("name").orEmpty()})", style = MaterialTheme.typography.labelLarge, color = Info)
                        if (fromClasses.isEmpty()) {
                            Text("مفيش فصول مسجلة على السنة دي.", style = MaterialTheme.typography.bodySmall, color = Info)
                        } else ChipRow {
                            fromClasses.forEach { k -> FsChip(k.name, fromClass == k.id, { fromClass = k.id }) }
                        }
                        Text("إلى فصل (سنة ${toYearObj?.s("name").orEmpty()})", style = MaterialTheme.typography.labelLarge, color = Info)
                        if (toClasses.isEmpty()) {
                            Text("مفيش فصول مسجلة على السنة القادمة.", style = MaterialTheme.typography.bodySmall, color = Info)
                        } else ChipRow {
                            toClasses.forEach { k -> FsChip(k.name, toClass == k.id, { toClass = k.id }) }
                        }
                        FsButton(
                            if (previewing) "جاري المعاينة..." else "معاينة الترقية",
                            enabled = !previewing && fromYear != null && toYear != null && fromYear != toYear,
                            onClick = {
                                scope.launch {
                                    previewing = true
                                    val result = apiResult {
                                        ctx.api.mutate(
                                            "POST", "/promotions/preview",
                                            jsonObjectOf(
                                                "from_year_id" to jNum(fromYear),
                                                "to_year_id" to jNum(toYear),
                                                "from_class_id" to jOptNum(fromClass),
                                                "to_class_id" to jOptNum(toClass)
                                            )
                                        ).asObj()
                                    }
                                    previewing = false
                                    result.onSuccess { preview = it?.list("items") ?: emptyList(); ctx.say("تمت المعاينة.") }
                                        .onFailure { ctx.say(it.fsMessage("تعذر المعاينة.")) }
                                    // preview endpoint is POST
                                }
                            },
                            kind = "soft",
                            modifier = Modifier.fillMaxWidth()
                        )
                        // Note: preview is a POST; handled below with a dedicated call
                    }
                }
                preview?.let { items ->
                    item {
                        FsCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("٣. نتيجة المعاينة", style = MaterialTheme.typography.titleMedium, color = Navy)
                                    Text("${items.size} تعيين هيتحرك للسنة الجديدة", style = MaterialTheme.typography.bodySmall, color = Info)
                                }
                                FsButton(
                                    if (committing) "جاري التنفيذ..." else "تنفيذ الترقية",
                                    enabled = !committing && items.isNotEmpty(),
                                    onClick = {
                                        scope.launch {
                                            committing = true
                                            val decisions = items.map { item ->
                                                jsonObjectOf(
                                                    "assignment_id" to jNum(item.s("assignment_id")),
                                                    "action" to jStr("promote"),
                                                    "to_class_id" to jOptNum(toClass)
                                                )
                                            }
                                            val result = apiResult {
                                                ctx.api.mutate(
                                                    "POST", "/promotions/commit",
                                                    jsonObjectOf(
                                                        "from_year_id" to jNum(fromYear),
                                                        "to_year_id" to jNum(toYear),
                                                        "decisions" to jsonArrayOf(decisions)
                                                    )
                                                ).asObj()
                                            }
                                            committing = false
                                            result.onSuccess { res ->
                                                ctx.say("تمت الترقية: ${res?.i("created") ?: 0} تعيين جديد.")
                                                preview = null
                                                refresh += 1
                                            }.onFailure { ctx.say(it.fsMessage("تعذر تنفيذ الترقية.")) }
                                        }
                                    },
                                    kind = "primary"
                                )
                            }
                        }
                    }
                    items(items.take(60)) { item ->
                        ListCard(
                            title = item.s("full_name", "boy_name", "person_name").ifBlank { "طالب #${item.s("assignment_id")}" },
                            subtitle = "${item.s("from_class_name").ifBlank { "—" }} ← ${toClass?.let { id -> toClasses.firstOrNull { it.id == id }?.name } ?: item.s("proposed_class_name").ifBlank { "—" }}",
                            leading = { Avatar(item.s("full_name", "boy_name", "person_name"), 38.dp) }
                        )
                    }
                }
                item {
                    FsCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("إقفال تعيينات الخدام", style = MaterialTheme.typography.titleMedium, color = Navy)
                                Text("يوقف تعيينات الخدام والأمناء النشطة للسنة الحالية.", style = MaterialTheme.typography.bodySmall, color = Info)
                            }
                            FsButton("إقفال", onClick = { confirmClose = true }, kind = "outline")
                        }
                    }
                }
            } else if (tab == 1) {
                item {
                    FsCard(onClick = { editingYear = null; showYearForm = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("➕", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(8.dp))
                            Text("إضافة سنة خدمة", style = MaterialTheme.typography.titleMedium, color = Navy)
                        }
                    }
                }
                when {
                    years == null -> item { LoadingBox() }
                    yearList.isEmpty() -> item { EmptyBox("مفيش سنوات", "أضف سنة خدمة أولاً.", "🎓") }
                    else -> items(yearList, key = { it.s("id") }) { year ->
                        ListCard(
                            title = year.s("name").ifBlank { "سنة #${year.s("id")}" },
                            subtitle = listOfNotNull(
                                if (year.b("is_current")) "السنة الحالية" else null,
                                year.sOrNull("start_date"),
                                year.sOrNull("end_date")
                            ).joinToString(" · ").ifBlank { null },
                            leading = { Text("🎓", style = MaterialTheme.typography.titleLarge) },
                            trailing = {
                                RoundGlyph("✏️", onClick = { editingYear = year; showYearForm = true }, size = 32.dp)
                            }
                        )
                    }
                }
            } else {
                when {
                    pastYears == null -> item { LoadingBox(label = "جاري تحميل السنوات الماضية...") }
                    pastYears!!.isEmpty() -> item { EmptyBox("مفيش سنوات ماضية", "لا توجد سنوات سابقة فيها بيانات.", "🗂️") }
                    else -> {
                        item {
                            ChipRow {
                                pastYears!!.forEach { year ->
                                    FsChip(year.s("name"), activePast == year.s("id"), {
                                        activePast = if (activePast == year.s("id")) null else year.s("id")
                                    })
                                }
                            }
                        }
                        if (activePast != null) {
                            item {
                                val rows = pastDetail?.list("rows").orEmpty()
                                when {
                                    pastDetail == null -> LoadingBox(label = "جاري تحميل بيانات السنة...")
                                    rows.isEmpty() -> EmptyBox("مفيش بيانات", "السنة دي مفيهاش سجلات.", "📭")
                                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rows.take(80).forEach { row ->
                                            val name = row.s("full_name", "boy_name", "person_name", "name").ifBlank { "—" }
                                            ListCard(
                                                title = name,
                                                subtitle = "حضور ${formatNumber(row.n("attendance_percent"))}% · قداس ${formatNumber(row.n("liturgy_percent"))}% · افتقاد ${row.i("follow_ups_count")} · طايو ${row.i("tokens_received")}",
                                                leading = { Avatar(name, 36.dp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showYearForm) {
        val current = editingYear
        FormSheet(
            title = if (current == null) "سنة خدمة جديدة" else "تعديل السنة",
            fields = listOf(
                FormField("name", "اسم السنة", current?.s("name").orEmpty(), hint = "مثال: 2026/2027"),
                FormField("start_date", "تبدأ (YYYY-MM-DD)", current?.sOrNull("start_date").orEmpty()),
                FormField("end_date", "تنتهي (YYYY-MM-DD)", current?.sOrNull("end_date").orEmpty())
            ),
            onDismiss = { showYearForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "name" to jStr(values["name"].orEmpty().trim()),
                        "start_date" to jStrOpt(values["start_date"]),
                        "end_date" to jStrOpt(values["end_date"])
                    )
                    val result = apiResult {
                        if (current == null) ctx.api.mutate("POST", "/service-years", body)
                        else ctx.api.mutate("PATCH", "/service-years/${current.s("id")}", body)
                    }
                    if (result.isSuccess) { showYearForm = false; refresh += 1; ctx.say("تم حفظ السنة.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحفظ.") ?: "")
                }
            }
        )
    }
    if (confirmClose) {
        ConfirmDialog(
            "إقفال تعيينات الخدام؟",
            "هيتم وقف تعيينات الخدام والأمناء النشطة. مش هيتغير أدوار أبونا ولا السكرتارية ولا وسائل الإيضاح.",
            confirmLabel = "إقفال التعيينات",
            onConfirm = {
                scope.launch {
                    val result = apiResult {
                        ctx.api.obtOfSafe("/promotions/servants/close", jsonObjectOf("to_year_id" to jOptNum(toYear)))
                    }
                    if (result.isSuccess) ctx.say("تم إقفال ${result.getOrNull()?.i("closed") ?: 0} تعيين خادم.")
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإقفال.") ?: "")
                }
            },
            onDismiss = { confirmClose = false }
        )
    }
}

/** POST helper returning the response as an object. */
internal suspend fun org.fasly.project.api.ApiClient.obtOfSafe(path: String, body: kotlinx.serialization.json.JsonElement?): JsonObject? =
    mutate("POST", path, body).asObj()

private fun sameYear(classYear: String?, yearName: String?): Boolean {
    val a = classYear?.trim().orEmpty()
    val b = yearName?.trim().orEmpty()
    if (a.isEmpty() || b.isEmpty()) return false
    return a == b || a.contains(b) || b.contains(a)
}
