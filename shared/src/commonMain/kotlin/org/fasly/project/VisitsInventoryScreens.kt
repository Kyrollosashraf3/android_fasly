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
import kotlinx.serialization.json.JsonObject
import org.fasly.project.auth.canManageInventory
import org.fasly.project.auth.canManageVisitSlots
import org.fasly.project.auth.canRequestInventory
import org.fasly.project.auth.canRespondVisitRequests

/* ================================================================ visits */

@Composable
fun VisitsScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var fathers by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var fatherId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(todayIso()) }
    var slots by remember { mutableStateOf<List<JsonObject>?>(null) }
    var myRequests by remember { mutableStateOf<List<JsonObject>?>(null) }
    var pendingRequests by remember { mutableStateOf<List<JsonObject>?>(null) }
    var visits by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var requestDuration by remember { mutableStateOf("15") }
    var booking by remember { mutableStateOf(false) }
    val profile = ctx.profile
    val canRespond = profile?.canRespondVisitRequests() == true
    val canSlots = profile?.canManageVisitSlots() == true

    LaunchedEffect(refresh) {
        val result = apiResult {
            val f = ctx.api.listOf("/visit-fathers")
            val mine = ctx.api.listOf("/visit-requests", mapOf("mine" to "true"))
            val pending = if (canRespond) ctx.api.listOf("/visit-requests", mapOf("status" to "pending")) else emptyList()
            val log = ctx.api.listOf("/visits")
            f to Triple(mine, pending, log)
        }
        result.onSuccess { (f, rest) ->
            fathers = f
            if (fatherId == null) fatherId = f.firstOrNull()?.sOrNull("father_id", "id", "assignment_id")
            myRequests = rest.first
            pendingRequests = rest.second
            visits = rest.third
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل مواعيد الاعتراف.") }
    }
    LaunchedEffect(fatherId, date, refresh) {
        val id = fatherId ?: return@LaunchedEffect
        slots = null
        slots = apiResult {
            ctx.api.listOf("/visit-slots/available", mapOf("father_id" to id, "date" to date))
        }.getOrNull() ?: emptyList()
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = if (profile?.roleKey == "abona" || profile?.roleKey == "assistant") "المواعيد والاعترافات" else "الاعتراف",
            subtitle = "احجز ميعاد اعتراف وتابع حجوزاتك",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        val tabs = buildList {
            add("احجز اعتراف")
            add("حجوزاتي")
            if (canRespond) add("الطلبات (${pendingRequests?.size ?: 0})")
            add("سجل الاعتراف")
        }
        TabsBar(tabs, tab.coerceIn(0, tabs.size - 1), { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }
            val tabName = tabs.getOrElse(tab) { tabs.first() }

            if (tabName == "احجز اعتراف") {
                item {
                    FsCard {
                        Text("اختر الأب", style = MaterialTheme.typography.labelLarge, color = Navy)
                        if (fathers.isEmpty()) {
                            Text("مفيش آباء متاحين حالياً.", style = MaterialTheme.typography.bodySmall, color = Info)
                        } else ChipRow {
                            fathers.forEach { f ->
                                FsChip(
                                    f.s("father_name", "full_name", "person_name").ifBlank { "أبونا" },
                                    fatherId == f.s("father_id", "id", "assignment_id"),
                                    { fatherId = f.s("father_id", "id", "assignment_id") }
                                )
                            }
                        }
                        Text("التاريخ", style = MaterialTheme.typography.labelLarge, color = Navy)
                        ChipRow {
                            listOf("اليوم" to todayIso(), "أمس" to lastFridayIso()).forEach { (label, value) ->
                                FsChip(label, date == value, { date = value })
                            }
                        }
                        Text("مدة الاعتراف", style = MaterialTheme.typography.labelLarge, color = Navy)
                        ChipRow {
                            listOf("10", "15", "20", "30").forEach { m ->
                                FsChip("$m دقيقة", requestDuration == m, { requestDuration = m })
                            }
                        }
                        OutlinedField("التاريخ (YYYY-MM-DD)", date, { date = it })
                    }
                }
                item {
                    SectionHeader("المواعيد المتاحة", "${slots?.size ?: 0}")
                }
                when {
                    slots == null -> item { LoadingBox(label = "جاري تحميل المواعيد...") }
                    slots!!.isEmpty() -> item { EmptyBox("مفيش مواعيد متاحة", "جرّب تاريخ تاني أو أب تاني.", "🕊️") }
                    else -> items(slots!!) { slot ->
                        ListCard(
                            title = "${slot.s("time_from", "start_time").ifBlank { "?" }} ← ${slot.s("time_to", "end_time").ifBlank { "?" }}",
                            subtitle = "ميعاد متاح يوم $date",
                            leading = { Text("🕊️", style = MaterialTheme.typography.titleLarge) },
                            trailing = {
                                FsButton("احجز", onClick = {
                                    scope.launch {
                                        booking = true
                                        val result = apiResult {
                                            ctx.api.mutate(
                                                "POST", "/visit-requests",
                                                jsonObjectOf(
                                                    "father_id" to jNum(fatherId),
                                                    "person_id" to jOptNum(profile?.personId),
                                                    "visit_date" to jStr(date),
                                                    "visit_time" to jStrOpt(slot.sOrNull("time_from", "start_time")),
                                                    "minutes" to jNum(requestDuration)
                                                )
                                            )
                                        }
                                        booking = false
                                        if (result.isSuccess) {
                                            ctx.say("تم إرسال طلب الحجز.")
                                            tab = 1
                                            refresh += 1
                                        } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الحجز.") ?: "")
                                    }
                                }, kind = "soft", enabled = !booking)
                            }
                        )
                    }
                }
            } else if (tabName == "حجوزاتي") {
                when {
                    myRequests == null -> item { LoadingBox() }
                    myRequests!!.isEmpty() -> item { EmptyBox("مفيش حجوزات", "لسه مفيش طلبات حجز.", "📭") }
                    else -> items(myRequests!!) { req ->
                        RequestCard(req, canCancel = true, onCancel = {
                            scope.launch {
                                val result = apiResult { ctx.api.mutate("POST", "/visit-requests/${req.s("id", "request_id")}/cancel", jsonObjectOf()) }
                                if (result.isSuccess) { refresh += 1; ctx.say("تم إلغاء الطلب.") }
                                else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإلغاء.") ?: "")
                            }
                        })
                    }
                }
            } else if (tabName.startsWith("الطلبات")) {
                when {
                    pendingRequests == null -> item { LoadingBox() }
                    pendingRequests!!.isEmpty() -> item { EmptyBox("مفيش طلبات معلقة", "كل الطلبات تم الرد عليها.", "👌") }
                    else -> items(pendingRequests!!) { req ->
                        RequestCard(
                            req,
                            canCancel = false,
                            onApprove = {
                                scope.launch {
                                    val result = apiResult {
                                        ctx.api.mutate("POST", "/visit-requests/${req.s("id", "request_id")}/approve", jsonObjectOf())
                                    }
                                    if (result.isSuccess) { refresh += 1; ctx.say("تم قبول الطلب.") }
                                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر القبول.") ?: "")
                                }
                            },
                            onReject = {
                                scope.launch {
                                    val result = apiResult {
                                        ctx.api.mutate("POST", "/visit-requests/${req.s("id", "request_id")}/reject", jsonObjectOf("reason" to jStr("")))
                                    }
                                    if (result.isSuccess) { refresh += 1; ctx.say("تم رفض الطلب.") }
                                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الرفض.") ?: "")
                                }
                            }
                        )
                    }
                }
            } else {
                when {
                    visits == null -> item { LoadingBox() }
                    visits!!.isEmpty() -> item { EmptyBox("مفيش سجل اعتراف", "لسه مفيش اعترافات مسجلة.", "📖") }
                    else -> items(visits!!) { v ->
                        val name = v.s("person_name", "full_name", "boy_name").ifBlank { "—" }
                        ListCard(
                            title = name,
                            subtitle = listOfNotNull(
                                v.sOrNull("visit_date", "date"),
                                v.sOrNull("father_name")?.let { "مع $it" },
                                v.sOrNull("note")
                            ).joinToString(" · "),
                            meta = v.sOrNull("next_visit_date")?.let { "الزيارة القادمة: $it" },
                            leading = { Avatar(name, 40.dp) }
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun RequestCard(
    req: JsonObject,
    canCancel: Boolean,
    onCancel: (() -> Unit)? = null,
    onApprove: (() -> Unit)? = null,
    onReject: (() -> Unit)? = null
) {
    val name = req.s("person_name", "full_name", "boy_name").ifBlank { "—" }
    val status = req.s("status").ifBlank { "pending" }
    val statusColor = when (status) {
        "approved", "confirmed" -> Success
        "rejected", "cancelled" -> Danger
        else -> Orange
    }
    val statusLabel = when (status) {
        "approved", "confirmed" -> "مقبول"
        "rejected" -> "مرفوض"
        "cancelled" -> "ملغي"
        "pending" -> "قيد المراجعة"
        else -> status
    }
    FsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = Navy)
                Text(
                    listOfNotNull(
                        req.sOrNull("visit_date", "date"),
                        req.sOrNull("visit_time", "time")?.let { "الساعة $it" },
                        req.sOrNull("minutes")?.let { "$it دقيقة" },
                        req.sOrNull("father_name")
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Info
                )
            }
            FsBadge(statusLabel, statusColor, statusColor.copy(alpha = 0.12f))
        }
        req.sOrNull("note")?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Info) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onApprove != null) FsButton("قبول", onClick = onApprove, modifier = Modifier.weight(1f), kind = "soft", glyph = "✓")
            if (onReject != null) FsButton("رفض", onClick = onReject, modifier = Modifier.weight(1f), kind = "outline", glyph = "✕")
            if (canCancel && onCancel != null) FsButton("إلغاء الطلب", onClick = onCancel, modifier = Modifier.fillMaxWidth(), kind = "outline")
        }
    }
}

/* ============================================================= visit map */

@Composable
fun VisitMapScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult {
            ctx.api.objOf("/locations/map", mapOf("class_id" to ctx.selectedClassId.orEmpty(), "person_type" to "boy"))
        }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل خريطة الافتقاد.") }
    }
    val stops = data?.list("stops", "boys", "rows", "points").orEmpty()
    val route = (data?.list("route", "legs", "ordered") ?: emptyList()).ifEmpty { stops }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "خريطة الافتقاد",
            subtitle = ctx.selectedClass?.name ?: "مسار زيارة بيوت الأولاد",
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
                FsCard(gradient = PosterGradients[7], padding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🗺️", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("مسار الزيارة", style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text(
                                "${route.size} بيت في المسار · الأقرب أولاً",
                                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f)
                            )
                        }
                    }
                }
            }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                data == null -> item { LoadingBox() }
                route.isEmpty() -> item { EmptyBox("مفيش مواقع", "الأولاد لسه مسجلوش مواقع بيوتهم.", "📍") }
                else -> items(route) { point ->
                    val name = point.s("full_name", "boy_name", "name").ifBlank { "ولد" }
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(
                            point.sOrNull("address"),
                            point.sOrNull("zone"),
                            point.sOrNull("phone")
                        ).joinToString(" · "),
                        meta = point.sOrNull("distance_m", "distance")?.let { "المسافة: $it" },
                        leading = { Text("📍", style = MaterialTheme.typography.titleLarge) },
                        trailing = { RoundGlyph("👁", onClick = { point.sOrNull("boy_id", "assignment_id")?.let { ctx.push(Dest.BoyProfile(it, name)) } }, size = 32.dp) }
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/* ============================================================ inventory */

@Composable
fun InventoryScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var items by remember { mutableStateOf<List<JsonObject>?>(null) }
    var requests by remember { mutableStateOf<List<JsonObject>?>(null) }
    var movements by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var cart by remember { mutableStateOf<Map<String, Pair<String, String>>>(emptyMap()) } // itemId -> (name, qty)
    var showRequest by remember { mutableStateOf(false) }
    var showItemForm by remember { mutableStateOf(false) }
    var requestAction by remember { mutableStateOf<Pair<JsonObject, String>?>(null) }
    val canManage = ctx.profile?.canManageInventory() == true
    val canRequest = ctx.profile?.canRequestInventory() == true

    LaunchedEffect(refresh, tab) {
        val result = apiResult {
            val i = if (tab == 0) ctx.api.listOf("/inventory/items") else emptyList()
            val r = ctx.api.listOf("/inventory/requests")
            val m = if (tab == 3) ctx.api.listOf("/inventory/movements") else emptyList()
            Triple(i, r, m)
        }
        result.onSuccess { (i, r, m) -> items = i; requests = r; movements = m; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل المخزن.") }
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "وسائل الإيضاح",
            subtitle = if (canManage) "المخزن والطلبات والتسليم" else "المتاح والطلبات",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
                if (cart.isNotEmpty()) {
                    RoundGlyph("🛒", onClick = { showRequest = true }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
            }
        )
        val tabs = buildList {
            add("المتاح")
            add("طلباتي")
            if (canManage) { add("كل الطلبات"); add("الحركات") }
        }
        TabsBar(tabs, tab.coerceIn(0, tabs.size - 1), { tab = it })
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            error?.let { item { ErrorBox(it, onRetry = { refresh += 1 }) } }
            val tabName = tabs.getOrElse(tab) { tabs.first() }
            if (tabName == "المتاح") {
                item { SearchField(query, { query = it }, "ابحث عن وسيلة...") }
                if (canManage) {
                    item {
                        FsButton("＋ إضافة وسيلة جديدة", onClick = { showItemForm = true }, kind = "soft", modifier = Modifier.fillMaxWidth())
                    }
                }
                when {
                    items == null -> item { LoadingBox() }
                    else -> {
                        val list = items!!.filter {
                            query.isBlank() || it.s("name").contains(query.trim(), ignoreCase = true) ||
                                it.s("category_name").contains(query.trim(), ignoreCase = true)
                        }
                        if (list.isEmpty()) item { EmptyBox("مفيش وسائل", "لسه مفيش وسائل إيضاح مسجلة.", "📦") }
                        else items(list, key = { it.s("id", "item_id") }) { item ->
                            val id = item.s("id", "item_id")
                            val qty = item.n("qty_on_hand", "qty", "available") ?: 0.0
                            val inCart = cart[id]
                            ListCard(
                                title = item.s("name").ifBlank { "وسيلة #$id" },
                                subtitle = listOfNotNull(
                                    item.sOrNull("category_name"),
                                    item.sOrNull("unit"),
                                    item.sOrNull("location_name", "location")
                                ).joinToString(" · ").ifBlank { null },
                                meta = "المتاح: ${formatNumber(qty)}",
                                leading = { Text("📦", style = MaterialTheme.typography.titleLarge) },
                                trailing = if (canRequest) {
                                    {
                                        FsButton(
                                            if (inCart != null) "✓ في السلة" else "أضف",
                                            onClick = {
                                                cart = if (inCart != null) cart - id
                                                else cart + (id to (item.s("name") to "1"))
                                            },
                                            kind = if (inCart != null) "soft" else "outline"
                                        )
                                    }
                                } else null
                            )
                        }
                    }
                }
            } else if (tabName == "طلباتي" || tabName == "كل الطلبات") {
                val mine = (requests ?: emptyList()).filter { row ->
                    tabName == "كل الطلبات" || row.b("mine") || row.sOrNull("user_id") == ctx.profile?.id
                }
                when {
                    requests == null -> item { LoadingBox() }
                    mine.isEmpty() -> item { EmptyBox("مفيش طلبات", "لسه مفيش طلبات في القائمة.", "🧾") }
                    else -> items(mine, key = { it.s("id") }) { req ->
                        val status = req.s("status").ifBlank { "pending" }
                        FsCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(req.s("purpose", "title").ifBlank { "طلب #${req.s("id")}" }, style = MaterialTheme.typography.titleSmall, color = Navy)
                                    Text(
                                        listOfNotNull(
                                            req.sOrNull("status_label") ?: status,
                                            req.sOrNull("needed_date", "date"),
                                            req.sOrNull("class_name")
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = Info
                                    )
                                }
                                FsBadge(
                                    status,
                                    when (status) { "pending" -> Orange; "approved" -> Primary; "closed", "delivered" -> Success; "rejected", "cancelled" -> Danger; else -> Info },
                                    Color(0xFFEDF0F7)
                                )
                            }
                            if (canManage && status == "pending") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FsButton("اعتماد", onClick = { requestAction = req to "approve" }, kind = "soft", modifier = Modifier.weight(1f))
                                    FsButton("رفض", onClick = { requestAction = req to "reject" }, kind = "outline", modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                when {
                    movements == null -> item { LoadingBox() }
                    movements!!.isEmpty() -> item { EmptyBox("مفيش حركات", "لسه مفيش حركات مخزن.", "🔄") }
                    else -> items(movements!!, key = { it.s("id") }) { mv ->
                        ListCard(
                            title = "${mv.s("item_name").ifBlank { "صنف" }} · ${formatNumber(mv.n("qty", "quantity"))}",
                            subtitle = listOfNotNull(mv.sOrNull("kind", "movement_type"), mv.sOrNull("note"), mv.sOrNull("created_at")).joinToString(" · "),
                            meta = mv.sOrNull("created_by_name")?.let { "بواسطة $it" },
                            leading = { Text("🔄", style = MaterialTheme.typography.titleLarge) }
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    if (showRequest) {
        FormSheet(
            title = "إرسال طلب وسائل (${cart.size} صنف)",
            fields = listOf(
                FormField("purpose", "الغرض من الطلب", ""),
                FormField("needed_date", "التاريخ المطلوب (YYYY-MM-DD)", todayIso()),
                FormField("class_id", "الفصل", ctx.selectedClassId.orEmpty(), options = ctx.classes.map { it.id to it.name })
            ),
            submitLabel = "إرسال الطلب",
            onDismiss = { showRequest = false },
            onSubmit = { values ->
                scope.launch {
                    val lines = cart.map { (id, pair) ->
                        jsonObjectOf("item_id" to jNum(id), "qty" to kotlinx.serialization.json.JsonPrimitive(pair.second.toDoubleOrNull() ?: 1.0))
                    }
                    val body = jsonObjectOf(
                        "purpose" to jStrOpt(values["purpose"]),
                        "needed_date" to jStrOpt(values["needed_date"]),
                        "class_id" to jOptNum(values["class_id"] ?: ctx.selectedClassId),
                        "lines" to jsonArrayOf(lines)
                    )
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/requests", body) }
                    if (result.isSuccess) {
                        showRequest = false
                        cart = emptyMap()
                        refresh += 1
                        ctx.say("تم إرسال الطلب.")
                    } else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر إرسال الطلب.") ?: "")
                }
            }
        )
    }

    if (showItemForm) {
        FormSheet(
            title = "وسيلة جديدة",
            fields = listOf(
                FormField("name", "اسم الوسيلة", ""),
                FormField("unit", "الوحدة", "قطعة"),
                FormField("initial_qty", "الكمية الحالية", "0", number = true),
                FormField("location", "المكان", ""),
                FormField("description", "الوصف", "", multiline = true)
            ),
            submitLabel = "إضافة",
            onDismiss = { showItemForm = false },
            onSubmit = { values ->
                scope.launch {
                    val body = jsonObjectOf(
                        "name" to jStr(values["name"].orEmpty().trim()),
                        "unit" to jStr(values["unit"].orEmpty().ifBlank { "قطعة" }),
                        "initial_qty" to (values["initial_qty"]?.toDoubleOrNull()?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: jNum("0")),
                        "location" to jStrOpt(values["location"]),
                        "description" to jStrOpt(values["description"])
                    )
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/items", body) }
                    if (result.isSuccess) { showItemForm = false; refresh += 1; ctx.say("تمت إضافة الوسيلة.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر الإضافة.") ?: "")
                }
            }
        )
    }

    requestAction?.let { (req, actionName) ->
        val path = if (actionName == "approve") "approve" else "reject"
        ConfirmDialog(
            if (actionName == "approve") "اعتماد الطلب" else "رفض الطلب",
            if (actionName == "approve") "سيتم اعتماد الطلب «${req.s("purpose", "title").ifBlank { req.s("id") }}»." else "سيتم رفض الطلب.",
            confirmLabel = if (actionName == "approve") "اعتماد" else "رفض",
            danger = actionName != "approve",
            onConfirm = {
                scope.launch {
                    val body = if (actionName == "reject") jsonObjectOf("reason" to jStr("")) else jsonObjectOf()
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/requests/${req.s("id")}/$path", body) }
                    if (result.isSuccess) { refresh += 1; ctx.say("تم تنفيذ الإجراء.") }
                    else ctx.say(result.exceptionOrNull()?.fsMessage("تعذر التنفيذ.") ?: "")
                }
            },
            onDismiss = { requestAction = null }
        )
    }
}

/** Small labelled text field used inside cards. */
@Composable
internal fun OutlinedField(label: String, value: String, onChange: (String) -> Unit) {
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )
}
