package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.fasly.project.auth.canManageInventory
import org.fasly.project.auth.canManageVisitSlots
import org.fasly.project.auth.canRecordVisits
import org.fasly.project.auth.canRequestInventory
import org.fasly.project.auth.canRespondVisitRequests
import org.fasly.project.auth.canSeeVisitOverview

/* ============================================================== helpers */

@Composable
private fun FsChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FsChip(text, selected, onClick, glyph = null)
}

private fun timeToMin(value: String?): Int? {
    val parts = value.orEmpty().trim().take(5).split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

private fun minToTime(total: Int): String =
    "${(total / 60).toString().padStart(2, '0')}:${(total % 60).toString().padStart(2, '0')}"

private fun hm(value: String?): String {
    val text = value.orEmpty().trim()
    return if (text.length >= 5) text.take(5) else text
}

private fun addDays(iso: String, days: Int): String {
    val millis = isoToMillis(iso) ?: return iso
    return millisToIso(millis + days * 86_400_000L)
}

private fun addMonths(iso: String, months: Int): String {
    val parts = iso.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: return iso
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return iso
    val d = parts.getOrNull(2)?.toIntOrNull() ?: 1
    val total = y * 12 + (m - 1) + months
    val ny = total / 12
    val nm = total % 12 + 1
    val lastDay = when (nm) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        else -> if ((ny % 4 == 0 && ny % 100 != 0) || ny % 400 == 0) 29 else 28
    }
    return "${ny.toString().padStart(4, '0')}-${nm.toString().padStart(2, '0')}-${d.coerceAtMost(lastDay).toString().padStart(2, '0')}"
}

private fun monthRange(anchor: String): Pair<String, String> {
    val parts = anchor.split("-")
    val y = (parts.getOrNull(0)?.toIntOrNull() ?: 2024).toString().padStart(4, '0')
    val m = (parts.getOrNull(1)?.toIntOrNull() ?: 1).toString().padStart(2, '0')
    val first = "$y-$m-01"
    val nextMonth = addMonths(first, 1)
    return first to addDays(nextMonth, -1)
}

private fun weekdayOf(iso: String): Int {
    val millis = isoToMillis(iso) ?: return 0
    val days = millis / 86_400_000L
    return (((days + 4) % 7 + 7) % 7).toInt()
}

private fun nextFriday(): String {
    val today = todayIso()
    val dow = weekdayOf(today)
    var delta = (5 - dow + 7) % 7
    if (delta == 0) delta = 0
    return addDays(today, delta)
}

private fun qtyUnit(value: Double?, unit: String?): String {
    val number = formatNumber(value ?: 0.0)
    val u = unit?.takeIf { it.isNotBlank() } ?: return number
    return "$number $u"
}

private fun dateShort(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    return formatDateAr(iso).substringAfter(" ", "")
}

private fun newPersonBody(
    name: String,
    phone: String,
    phone2: String,
    gender: String,
    birthDate: String,
    zone: String,
    address: String,
    nationalId: String,
    note: String,
    classId: String?
): JsonElement = jsonObjectOf(
    "full_name" to jStr(name.trim()),
    "gender" to jStrOpt(gender),
    "birth_date" to jStrOpt(birthDate),
    "phone" to jStrOpt(phone),
    "phone_2" to jStrOpt(phone2),
    "zone" to jStrOpt(zone),
    "address" to jStrOpt(address),
    "national_id" to jStrOpt(nationalId),
    "note" to jStrOpt(note),
    "class_id" to jOptNum(classId)
)

private fun statusLabelVisit(status: String): String = when (status) {
    "approved" -> "اتقبل"
    "rejected" -> "اترفض"
    "cancelled" -> "اتلغى"
    "completed" -> "اتسلّم"
    else -> "في الانتظار"
}

private fun statusColorVisit(status: String): Color = when (status) {
    "approved", "completed" -> Success
    "rejected", "cancelled" -> Danger
    else -> Orange
}

private fun statusLabelInv(status: String): String = when (status) {
    "approved" -> "اتقبل"
    "rejected" -> "اترفض"
    "cancelled" -> "اتلغى"
    "completed" -> "اتسلّم"
    "closed" -> "مقفول"
    else -> "في الانتظار"
}

private fun statusColorInv(status: String): Color = when (status) {
    "approved", "completed", "closed" -> Success
    "rejected", "cancelled" -> Danger
    else -> Orange
}

private fun movementLabel(type: String): String = when (type) {
    "in" -> "دخول"
    "out" -> "خروج"
    "return" -> "رجوع"
    "write_off" -> "إتلاف"
    "adjust" -> "تعديل رصيد"
    else -> type
}

@Composable
private fun ToggleChip(label: String, checked: Boolean, onClick: () -> Unit) {
    FsChip(label, checked, onClick, glyph = if (checked) "✓" else null)
}

@Composable
private fun PersonChips(
    persons: List<JsonObject>,
    query: String,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    if (persons.isEmpty()) {
        Text("جاري تحميل الأشخاص...", style = MaterialTheme.typography.bodySmall, color = Info)
        return
    }
    val matched = persons.filter { matchesArabicSearch(it.s("full_name", "name"), query) }
    if (matched.isEmpty()) {
        Text("مفيش شخص بالاسم ده.", style = MaterialTheme.typography.bodySmall, color = Info)
        return
    }
    ChipRow {
        matched.take(30).forEach { row ->
            val id = row.s("id", "person_id")
            FsChip(row.s("full_name", "name"), selectedId == id) { onSelect(id) }
        }
    }
}

/* ================================================================ visits */

@Composable
fun VisitsScreen(ctx: AppCtx) {
    var refresh by remember { mutableStateOf(0) }
    val profile = ctx.profile
    val canRespond = profile?.canRespondVisitRequests() == true
    val canRecord = profile?.canRecordVisits() == true
    val canSlots = profile?.canManageVisitSlots() == true
    val canOverview = profile?.canSeeVisitOverview() == true
    val tabs = buildList {
        add("book" to "احجز اعتراف")
        add("mine" to "حجوزاتي")
        if (canRespond) add("requests" to "الطلبات")
        if (canRecord) {
            add("noshow" to "حجز ولم يأتي")
            add("log" to "سجل الاعتراف")
            add("lookup" to "كشف")
        }
        if (canSlots) add("schedule" to "الجدولة")
        if (canOverview) add("overview" to "المواظبة")
    }
    val defaultKey = when (profile?.roleKey) {
        "super_admin" -> "overview"
        "abona", "assistant" -> "requests"
        else -> "book"
    }
    var tab by remember { mutableStateOf(tabs.indexOfFirst { it.first == defaultKey }.coerceAtLeast(0)) }
    val activeKey = tabs.getOrElse(tab.coerceIn(0, tabs.size - 1)) { tabs.first() }.first

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "الاعتراف",
            subtitle = "احجز ميعادك، وتابع طلبات الاعتراف والمواظبة.",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        TabsBar(tabs.map { it.second }, tab.coerceIn(0, tabs.size - 1), { tab = it })
        Box(Modifier.fillMaxSize()) {
            when (activeKey) {
                "book" -> VisitBookTab(ctx, refresh) { tab = tabs.indexOfFirst { it.first == "mine" }.coerceAtLeast(0) }
                "mine" -> VisitMineTab(ctx, refresh)
                "requests" -> VisitRequestsTab(ctx, refresh)
                "noshow" -> VisitNoShowTab(ctx, refresh)
                "log" -> VisitLogTab(ctx, refresh)
                "lookup" -> VisitLookupTab(ctx, refresh)
                "schedule" -> VisitScheduleTab(ctx, refresh)
                else -> VisitOverviewTab(ctx, refresh)
            }
        }
    }
}

/* --------------------------------------------------------------- book tab */

@Composable
private fun VisitBookTab(ctx: AppCtx, refresh: Int, onBooked: () -> Unit) {
    val scope = rememberCoroutineScope()
    val profile = ctx.profile
    var fathers by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var persons by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var fatherId by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(todayIso()) }
    var minutes by remember { mutableStateOf(20) }
    var time by remember { mutableStateOf("") }
    var slots by remember { mutableStateOf<List<JsonObject>?>(null) }
    var mode by remember { mutableStateOf("existing") }
    var personId by remember { mutableStateOf(profile?.personId.orEmpty()) }
    var personQuery by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newGender by remember { mutableStateOf("m") }
    var newClassId by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val fathersLoaded = remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        val result = apiResult { ctx.api.listOf("/visit-fathers") to ctx.api.listOf("/persons") }
        result.onSuccess { (f, p) ->
            fathers = f
            persons = p
            if (fatherId.isBlank() && f.size == 1) fatherId = f.first().s("father_id", "id")
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل المواعيد.") }
        fathersLoaded.value = true
    }
    LaunchedEffect(fatherId, date, refresh) {
        time = ""
        if (fatherId.isBlank() || date.isBlank()) {
            slots = emptyList()
            return@LaunchedEffect
        }
        slots = null
        val result = apiResult { ctx.api.listOf("/visit-slots/available", mapOf("father_id" to fatherId, "date" to date)) }
        result.onSuccess { slots = it }.onFailure { slots = emptyList(); error = it.fsMessage("تعذر تحميل المواعيد المتاحة.") }
    }
    LaunchedEffect(minutes, fatherId, date) { time = "" }

    fun submit() {
        if (fatherId.isBlank()) { error = "اختار الأب أولًا."; return }
        if (mode == "existing" && personId.isBlank()) { error = "اختار الشخص اللي هيعترف."; return }
        if (mode == "new" && newName.isBlank()) { error = "اكتب اسم الشخص الجديد."; return }
        if (time.isBlank()) { error = "اختار وقت البداية."; return }
        busy = true
        error = null
        scope.launch {
            val body = jsonObjectOf(
                "father_id" to jNum(fatherId),
                "visit_date" to jStr(date),
                "visit_time" to jStr(time),
                "minutes" to jNum(minutes.toString()),
                if (mode == "new") "new_person" to newPersonBody(
                    newName, newPhone, "", newGender, "", "", "", "", "", newClassId.ifBlank { null }
                ) else "person_id" to jOptNum(personId)
            )
            val result = apiResult { ctx.api.mutate("POST", "/visit-requests", body) }
            busy = false
            result.onSuccess {
                ctx.say("الطلب اتبعت لأبونا")
                onBooked()
            }.onFailure {
                error = if ((it as? org.fasly.project.api.ApiException)?.statusCode == 409) "الميعاد اتحجز، اختار ميعاد تاني" else it.fsMessage("تعذر الحجز.")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg) } }
        item {
            FsCard {
                Text("الأب", style = MaterialTheme.typography.labelLarge, color = Navy)
                if (fathers.isEmpty()) {
                    Text("مفيش آباء متاحين.", style = MaterialTheme.typography.bodySmall, color = Info)
                } else ChipRow {
                    fathers.forEach { f ->
                        val id = f.s("father_id", "id", "assignment_id")
                        FsChip(f.s("father_name", "full_name").ifBlank { "أبونا" }, fatherId == id) {
                            fatherId = id
                            error = null
                        }
                    }
                }
                OutlinedField("اليوم (YYYY-MM-DD)", date, { date = it; error = null })
                Text("مدة الاعتراف", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    listOf(10, 15, 20, 25, 30).forEach { value ->
                        FsChip("$value دقيقة", minutes == value) { minutes = value }
                    }
                }
            }
        }
        item {
            FsCard {
                Text("الميعاد", style = MaterialTheme.typography.labelLarge, color = Navy)
                when {
                    fatherId.isBlank() || date.isBlank() -> Text(
                        "اختار الأب واليوم عشان نشوف المواعيد المتاحة.",
                        style = MaterialTheme.typography.bodySmall, color = Info
                    )
                    slots == null -> LoadingBox(label = "جارٍ تحميل المواعيد المتاحة...")
                    slots!!.isEmpty() -> Text(
                        "مفيش مواعيد متاحة في اليوم ده. جرّب يوم تاني.",
                        style = MaterialTheme.typography.bodySmall, color = Info
                    )
                    else -> {
                        val windows = slots!!
                        var any = false
                        windows.forEach { w ->
                            val from = timeToMin(w.s("time_from", "start_time"))
                            val to = timeToMin(w.s("time_to", "end_time"))
                            if (from != null && to != null) {
                                val starts = buildList {
                                    var start = from
                                    while (start + minutes <= to) {
                                        add(start)
                                        start += 5
                                    }
                                }
                                if (starts.isNotEmpty()) {
                                    any = true
                                    Text(
                                        "من ${hm(w.s("time_from", "start_time"))} لـ ${hm(w.s("time_to", "end_time"))}",
                                        style = MaterialTheme.typography.bodySmall, color = Info
                                    )
                                    ChipRow {
                                        starts.forEach { start ->
                                            val label = minToTime(start)
                                            FsChip(label, time == label) { time = label }
                                        }
                                    }
                                }
                            }
                        }
                        if (!any) Text(
                            "مفيش مواعيد مناسبة للمدة دي في اليوم ده.",
                            style = MaterialTheme.typography.bodySmall, color = Info
                        )
                        if (time.isNotBlank()) {
                            val from = timeToMin(time) ?: 0
                            Text(
                                "الميعاد من $time لـ ${minToTime(from + minutes)}",
                                style = MaterialTheme.typography.labelLarge, color = Primary
                            )
                        }
                    }
                }
            }
        }
        item {
            FsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الشخص اللي هيعترف", style = MaterialTheme.typography.labelLarge, color = Navy, modifier = Modifier.weight(1f))
                }
                ChipRow {
                    FsChip("شخص موجود", mode == "existing") { mode = "existing" }
                    FsChip("+ شخص جديد", mode == "new") { mode = "new" }
                }
                if (mode == "existing") {
                    SearchField(personQuery, { personQuery = it; error = null }, "ابحث بالاسم")
                    PersonChips(persons, personQuery, personId) { personId = it; error = null }
                    val selected = persons.firstOrNull { it.s("id", "person_id") == personId }
                    selected?.let {
                        Text(
                            "المختار: ${it.s("full_name", "name")}",
                            style = MaterialTheme.typography.bodySmall, color = Primary
                        )
                    }
                } else {
                    OutlinedField("الاسم بالكامل", newName, { newName = it; error = null })
                    OutlinedField("التليفون", newPhone, { newPhone = it })
                    ChipRow {
                        FsChip("ذكر", newGender == "m") { newGender = "m" }
                        FsChip("أنثى", newGender == "f") { newGender = "f" }
                    }
                    if (ctx.classes.isNotEmpty()) {
                        Text("الفصل (اختياري)", style = MaterialTheme.typography.labelLarge, color = Navy)
                        ChipRow {
                            FsChip("بدون فصل", newClassId.isBlank()) { newClassId = "" }
                            ctx.classes.forEach { c -> FsChip(c.name, newClassId == c.id) { newClassId = c.id } }
                        }
                    }
                }
            }
        }
        item {
            FsButton(
                if (busy) "جارٍ الإرسال..." else "احجز",
                onClick = { submit() },
                enabled = !busy && fathers.isNotEmpty() && !slots.isNullOrEmpty(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

/* --------------------------------------------------------------- mine tab */

@Composable
private fun VisitMineTab(ctx: AppCtx, refresh: Int) {
    val scope = rememberCoroutineScope()
    val profile = ctx.profile
    var requests by remember { mutableStateOf<List<JsonObject>?>(null) }
    var visits by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var day by remember { mutableStateOf(todayIso()) }
    var search by remember { mutableStateOf("") }
    var cancelId by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, localRefresh) {
        val result = apiResult {
            val mine = ctx.api.listOf("/visit-requests", mapOf("mine" to "true"))
            val history = profile?.personId?.takeIf { it.isNotBlank() }
                ?.let { ctx.api.listOf("/visits", mapOf("person_id" to it)) }
                ?: emptyList()
            mine to history
        }
        result.onSuccess { (mine, history) ->
            requests = mine
            visits = history
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل الحجوزات.") }
    }

    val term = search.trim()
    val shown = (requests ?: emptyList()).filter { row ->
        if (term.isNotBlank()) matchesArabicSearch(row.s("person_name"), term)
        else day.isBlank() || row.s("visit_date") == day
    }
    val history = (visits ?: emptyList()).sortedByDescending { it.s("visit_date") }
    val nextVisit = history.firstOrNull { it.sOrNull("next_visit_date") != null }?.sOrNull("next_visit_date")
        ?: history.firstOrNull()?.sOrNull("next_visit_date")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                OutlinedField("التاريخ", day, { day = it })
                SearchField(search, { search = it }, "ابحث بالاسم — بيجيب الطلب في أي تاريخ")
                if (term.isNotBlank() || day != todayIso()) {
                    FsButton("رجوع للنهاردة", onClick = { search = ""; day = todayIso() }, kind = "soft", modifier = Modifier.fillMaxWidth())
                }
            }
        }
        when {
            requests == null -> item { LoadingBox() }
            shown.isEmpty() -> item {
                EmptyBox(
                    if (term.isNotBlank()) "مفيش حجز بالاسم ده" else "مفيش حجوزات في اليوم ده",
                    if (term.isNotBlank()) "جرّب جزء من الاسم أو امسح البحث." else "غيّر التاريخ أو احجز اعتراف جديد.",
                    "📅"
                )
            }
            else -> items(shown, key = { it.s("id") }) { req ->
                VisitRequestCard(req, canCancel = true) { cancelId = req.s("id") }
            }
        }
        item {
            SectionHeader("تواريخ اعترافاتي")
            if (profile?.personId.isNullOrBlank()) {
                Text("حسابك مش مربوط بشخص، فمفيش تواريخ اعتراف لعرضها.", style = MaterialTheme.typography.bodySmall, color = Info)
            } else if (visits == null) {
                Text("جارٍ تحميل التواريخ...", style = MaterialTheme.typography.bodySmall, color = Info)
            } else if (history.isEmpty()) {
                Text("مفيش اعترافات مسجلة ليك لسه.", style = MaterialTheme.typography.bodySmall, color = Info)
            } else {
                nextVisit?.let {
                    Text("ميعادك الجاي المقترح: ${dateShort(it)}", style = MaterialTheme.typography.bodySmall, color = Primary)
                }
                ChipRow {
                    history.forEach { row -> FsChip(dateShort(row.s("visit_date")), false) {} }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    cancelId?.let { id ->
        ConfirmDialog(
            "إلغاء الحجز",
            "متأكد إنك عايز تلغي الحجز؟",
            confirmLabel = "إلغاء الحجز",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("POST", "/visit-requests/$id/cancel", jsonObjectOf()) }
                    result.onSuccess { ctx.say("الطلب اتلغى"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الإلغاء.")) }
                }
            },
            onDismiss = { cancelId = null }
        )
    }
}

@Composable
private fun VisitRequestCard(
    req: JsonObject,
    canCancel: Boolean,
    onCancel: (() -> Unit)? = null,
    onApprove: (() -> Unit)? = null,
    onReschedule: (() -> Unit)? = null,
    onReject: (() -> Unit)? = null,
    onRecord: (() -> Unit)? = null
) {
    val name = req.s("person_name", "full_name", "boy_name").ifBlank { "—" }
    val status = req.s("status").ifBlank { "pending" }
    val color = statusColorVisit(status)
    FsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = Navy)
                Text(
                    listOfNotNull(
                        req.sOrNull("father_name")?.let { "عند $it" },
                        req.sOrNull("visit_date"),
                        req.sOrNull("visit_time")?.let { hm(it) },
                        req.sOrNull("minutes")?.let { "$it دقيقة" },
                        req.sOrNull("requested_by_name")?.takeIf { it.isNotBlank() }?.let { "طلب من $it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Info
                )
            }
            FsBadge(statusLabelVisit(status), color, color.copy(alpha = 0.12f))
        }
        req.sOrNull("orig_visit_date")?.let {
            Text("اتغير من $it ${hm(req.s("orig_visit_time"))}", style = MaterialTheme.typography.labelSmall, color = Info)
        }
        if (status == "rejected" && req.sOrNull("reject_reason") != null) {
            Text("سبب الرفض: ${req.s("reject_reason")}", style = MaterialTheme.typography.bodySmall, color = Danger)
        }
        if (onApprove != null || onReschedule != null || onReject != null || onRecord != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onApprove != null) FsButton("قبول", onClick = onApprove, modifier = Modifier.weight(1f), kind = "soft", glyph = "✓")
                if (onReschedule != null) FsButton("تعديل وقبول", onClick = onReschedule, modifier = Modifier.weight(1f), kind = "outline", glyph = "📅")
                if (onReject != null) FsButton("رفض", onClick = onReject, modifier = Modifier.weight(1f), kind = "outline", glyph = "✕")
                if (onRecord != null) FsButton("سجّل الاعتراف", onClick = onRecord, modifier = Modifier.weight(1f), kind = "soft", glyph = "📝")
            }
        }
        if (canCancel && onCancel != null) {
            FsButton("إلغاء الطلب", onClick = onCancel, modifier = Modifier.fillMaxWidth(), kind = "outline")
        }
    }
}

/* ----------------------------------------------------------- requests tab */

@Composable
private fun VisitRequestsTab(ctx: AppCtx, refresh: Int) {
    val scope = rememberCoroutineScope()
    val profile = ctx.profile
    var status by remember { mutableStateOf("pending") }
    var fatherId by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var fathers by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var rejecting by remember { mutableStateOf<JsonObject?>(null) }
    var reason by remember { mutableStateOf("") }
    var rescheduling by remember { mutableStateOf<JsonObject?>(null) }
    var recording by remember { mutableStateOf<JsonObject?>(null) }
    val canRecord = profile?.canRecordVisits() == true

    LaunchedEffect(refresh, localRefresh, status, fatherId, date) {
        val result = apiResult {
            val f = if (fathers.isEmpty()) ctx.api.listOf("/visit-fathers") else fathers
            val list = ctx.api.listOf(
                "/visit-requests",
                mapOf(
                    "status" to if (status == "all") "" else status,
                    "father_id" to fatherId,
                    "date_from" to date,
                    "date_to" to date
                )
            )
            f to list
        }
        result.onSuccess { (f, list) ->
            fathers = f
            rows = list
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل الطلبات.") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                ChipRow {
                    FsChip("في الانتظار", status == "pending") { status = "pending" }
                    FsChip("مقبولة", status == "approved") { status = "approved" }
                    FsChip("الكل", status == "all") { status = "all" }
                }
                if (profile?.roleKey != "abona" && fathers.size > 1) {
                    ChipRow {
                        FsChip("كل الآباء", fatherId.isBlank()) { fatherId = "" }
                        fathers.forEach { f ->
                            val id = f.s("father_id", "id")
                            FsChip(f.s("father_name", "full_name"), fatherId == id) { fatherId = id }
                        }
                    }
                }
                OutlinedField("فلتر التاريخ (YYYY-MM-DD)", date, { date = it })
            }
        }
        when {
            rows == null -> item { LoadingBox() }
            rows!!.isEmpty() -> item { EmptyBox("مفيش طلبات", "مفيش طلبات في الحالة دي. جرّب تبويب تاني أو امسح الفلاتر.", "📭") }
            else -> items(rows!!, key = { it.s("id") }) { req ->
                val st = req.s("status").ifBlank { "pending" }
                VisitRequestCard(
                    req,
                    canCancel = false,
                    onApprove = if (st == "pending") ({
                        scope.launch {
                            val result = apiResult { ctx.api.mutate("POST", "/visit-requests/${req.s("id")}/approve", jsonObjectOf()) }
                            result.onSuccess { ctx.say("الطلب اتقبل"); localRefresh += 1 }
                                .onFailure { ctx.say(it.fsMessage("تعذر القبول.")) }
                        }
                    }) else null,
                    onReschedule = if (st == "pending") ({ rescheduling = req }) else null,
                    onReject = if (st == "pending") ({ rejecting = req; reason = "" }) else null,
                    onRecord = if (st == "approved" && canRecord) ({ recording = req }) else null,
                    onCancel = if (st == "approved") ({
                        scope.launch {
                            val result = apiResult { ctx.api.mutate("POST", "/visit-requests/${req.s("id")}/cancel", jsonObjectOf()) }
                            result.onSuccess { ctx.say("الطلب اتلغى"); localRefresh += 1 }
                                .onFailure { ctx.say(it.fsMessage("تعذر الإلغاء.")) }
                        }
                    }) else null
                )
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    rejecting?.let { req ->
        Sheet("رفض الطلب", { rejecting = null }) {
            Text("${req.s("person_name")} — ${req.s("visit_date")}", style = MaterialTheme.typography.bodySmall, color = Info)
            OutlinedField("سبب الرفض (اختياري)", reason, { reason = it })
            FsButton("رفض الطلب", onClick = {
                val current = req
                val r = reason.trim()
                rejecting = null
                scope.launch {
                    val result = apiResult {
                        ctx.api.mutate("POST", "/visit-requests/${current.s("id")}/reject", if (r.isBlank()) jsonObjectOf() else jsonObjectOf("reason" to jStr(r)))
                    }
                    result.onSuccess { ctx.say("الطلب اترفض"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الرفض.")) }
                }
            }, kind = "danger", modifier = Modifier.fillMaxWidth())
        }
    }

    rescheduling?.let { req ->
        RescheduleVisitSheet(ctx, req, { rescheduling = null }) {
            rescheduling = null
            ctx.say("الطلب اتقبل بالميعاد الجديد")
            localRefresh += 1
        }
    }

    recording?.let { req ->
        RecordVisitSheet(
            ctx = ctx,
            presetPersonId = req.s("person_id").ifBlank { null },
            presetPersonName = req.s("person_name"),
            requestId = req.s("id"),
            visitDate = req.s("visit_date"),
            onDismiss = { recording = null },
            onSaved = { recording = null; localRefresh += 1 }
        )
    }
}

@Composable
private fun RescheduleVisitSheet(ctx: AppCtx, req: JsonObject, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var date by remember { mutableStateOf(req.s("visit_date").ifBlank { todayIso() }) }
    var minutes by remember { mutableStateOf(req.i("minutes").takeIf { it > 0 } ?: 20) }
    var time by remember { mutableStateOf(hm(req.s("visit_time"))) }
    var slots by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val fatherId = req.s("father_id", "father_assignment_id")

    LaunchedEffect(date) {
        slots = null
        if (fatherId.isBlank() || date.isBlank()) { slots = emptyList(); return@LaunchedEffect }
        slots = apiResult { ctx.api.listOf("/visit-slots/available", mapOf("father_id" to fatherId, "date" to date)) }
            .getOrNull() ?: emptyList()
    }

    Sheet("تعديل وقبول", onDismiss) {
        Text("${req.s("person_name")} — عند ${req.s("father_name")}", style = MaterialTheme.typography.bodySmall, color = Info)
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Danger) }
        OutlinedField("التاريخ (YYYY-MM-DD)", date, { date = it; time = "" })
        ChipRow {
            listOf(10, 15, 20, 25, 30).forEach { value -> FsChip("$value دقيقة", minutes == value) { minutes = value; time = "" } }
        }
        when {
            slots == null -> LoadingBox(label = "جارٍ تحميل المواعيد...")
            slots!!.isEmpty() -> Text("مفيش مواعيد متاحة في اليوم ده.", style = MaterialTheme.typography.bodySmall, color = Info)
            else -> slots!!.forEach { w ->
                val from = timeToMin(w.s("time_from"))
                val to = timeToMin(w.s("time_to"))
                if (from != null && to != null) {
                    val starts = buildList { var s = from; while (s + minutes <= to) { add(s); s += 5 } }
                    if (starts.isNotEmpty()) {
                        Text("من ${hm(w.s("time_from"))} لـ ${hm(w.s("time_to"))}", style = MaterialTheme.typography.bodySmall, color = Info)
                        ChipRow {
                            starts.forEach { s ->
                                val label = minToTime(s)
                                FsChip(label, time == label) { time = label }
                            }
                        }
                    }
                }
            }
        }
        FsButton("قبول بالميعاد الجديد", onClick = {
            if (time.isBlank()) { error = "اختار وقت البداية."; return@FsButton }
            scope.launch {
                val result = apiResult {
                    ctx.api.mutate(
                        "POST", "/visit-requests/${req.s("id")}/approve",
                        jsonObjectOf("visit_date" to jStr(date), "visit_time" to jStr(time), "minutes" to jNum(minutes.toString()))
                    )
                }
                result.onSuccess { onSaved() }
                    .onFailure {
                        error = if ((it as? org.fasly.project.api.ApiException)?.statusCode == 409) "الميعاد ده بيتعارض مع طلب تاني" else it.fsMessage("تعذر القبول.")
                    }
            }
        }, enabled = time.isNotBlank(), modifier = Modifier.fillMaxWidth())
    }
}

/* -------------------------------------------------------------- no-show tab */

@Composable
private fun VisitNoShowTab(ctx: AppCtx, refresh: Int) {
    var requests by remember { mutableStateOf<List<JsonObject>?>(null) }
    var visits by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var day by remember { mutableStateOf("") }
    var localRefresh by remember { mutableStateOf(0) }
    var recording by remember { mutableStateOf<JsonObject?>(null) }

    LaunchedEffect(refresh, localRefresh) {
        val result = apiResult {
            ctx.api.listOf("/visit-requests", mapOf("status" to "approved")) to ctx.api.listOf("/visits")
        }
        result.onSuccess { (r, v) -> requests = r; visits = v; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل الحجوزات.") }
    }

    val today = todayIso()
    val seen = (visits ?: emptyList()).map { "${it.s("person_id")}|${it.s("visit_date")}" }.toSet()
    val rows = (requests ?: emptyList())
        .filter { row ->
            row.s("status") == "approved" &&
                row.s("visit_date").let { it.isNotBlank() && it <= today } &&
                (day.isBlank() || row.s("visit_date") == day) &&
                "${row.s("person_id")}|${row.s("visit_date")}" !in seen
        }
        .sortedByDescending { it.s("visit_date") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                OutlinedField("فلتر يوم الحجز (YYYY-MM-DD)", day, { day = it })
                if (day.isNotBlank()) {
                    FsButton("كل الأيام", { day = "" }, kind = "soft", modifier = Modifier.fillMaxWidth())
                }
                Text(
                    "الطلبات اللي اتقبلت وعدّ يومها ومفيش اعتراف متسجل لنفس الشخص في نفس اليوم.",
                    style = MaterialTheme.typography.bodySmall, color = Info
                )
            }
        }
        when {
            requests == null || visits == null -> item { LoadingBox() }
            rows.isEmpty() -> item { EmptyBox("مفيش حجوزات من غير اعتراف", "كل اللي حجز اتسجل له اعتراف، أو مفيش حجوزات عدّى يومها.", "✓") }
            else -> items(rows, key = { it.s("id") }) { req ->
                VisitRequestCard(req, canCancel = false, onRecord = { recording = req })
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    recording?.let { req ->
        RecordVisitSheet(
            ctx = ctx,
            presetPersonId = req.s("person_id").ifBlank { null },
            presetPersonName = req.s("person_name"),
            requestId = req.s("id"),
            visitDate = req.s("visit_date"),
            onDismiss = { recording = null },
            onSaved = { recording = null; localRefresh += 1 }
        )
    }
}

/* --------------------------------------------------------------- log tab */

@Composable
private fun VisitLogTab(ctx: AppCtx, refresh: Int) {
    val scope = rememberCoroutineScope()
    var persons by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var personId by remember { mutableStateOf("") }
    var personQuery by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var visits by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var showRecord by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }

    LaunchedEffect(refresh) {
        persons = apiResult { ctx.api.listOf("/persons") }.getOrDefault(emptyList())
    }
    LaunchedEffect(refresh, localRefresh, personId, date) {
        val result = apiResult {
            ctx.api.listOf("/visits", mapOf("person_id" to personId, "date_from" to date, "date_to" to date))
        }
        result.onSuccess { visits = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل سجل الاعتراف.") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                SearchField(personQuery, { personQuery = it }, "فلتر بالشخص")
                if (personQuery.isNotBlank() || personId.isNotBlank()) {
                    PersonChips(persons, personQuery, personId) { personId = it }
                    if (personId.isNotBlank()) {
                        FsButton("مسح فلتر الشخص", { personId = ""; personQuery = "" }, kind = "soft", modifier = Modifier.fillMaxWidth())
                    }
                }
                OutlinedField("فلتر التاريخ (YYYY-MM-DD)", date, { date = it })
                if (personId.isNotBlank() || date.isNotBlank()) {
                    FsButton("مسح الفلاتر", { personId = ""; personQuery = ""; date = "" }, kind = "outline", modifier = Modifier.fillMaxWidth())
                }
                FsButton("＋ تسجيل اعتراف", { showRecord = true }, modifier = Modifier.fillMaxWidth())
            }
        }
        when {
            visits == null -> item { LoadingBox() }
            visits!!.isEmpty() -> item { EmptyBox("مفيش اعترافات مسجلة", "سجّل أول اعتراف من زرار «تسجيل اعتراف».", "📖") }
            else -> items(visits!!, key = { it.s("id") }) { v ->
                val name = v.s("person_name", "full_name").ifBlank { "—" }
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(name, 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                listOfNotNull(
                                    v.sOrNull("visit_date"),
                                    v.sOrNull("father_name")?.let { "عند $it" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                        }
                    }
                    v.sOrNull("next_visit_date")?.let {
                        Text("الجاي: $it ${hm(v.s("next_visit_time"))}".trim(), style = MaterialTheme.typography.labelSmall, color = Primary)
                    }
                    v.sOrNull("note")?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Info)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FsButton("تعديل", { editing = v }, kind = "soft", modifier = Modifier.weight(1f), glyph = "✎")
                        FsButton("حذف", { deleting = v }, kind = "outline", modifier = Modifier.weight(1f), glyph = "🗑")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (showRecord) {
        RecordVisitSheet(ctx, onDismiss = { showRecord = false }, onSaved = { showRecord = false; localRefresh += 1 })
    }
    editing?.let { row ->
        RecordVisitSheet(
            ctx = ctx,
            presetPersonId = row.s("person_id").ifBlank { null },
            presetPersonName = row.s("person_name"),
            editing = row,
            onDismiss = { editing = null },
            onSaved = { editing = null; localRefresh += 1 }
        )
    }
    deleting?.let { row ->
        ConfirmDialog(
            "حذف الاعتراف",
            "هتحذف اعتراف ${row.s("person_name")} يوم ${row.s("visit_date")}. مش هينفع نرجّعه.",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/visits/${row.s("id")}") }
                    result.onSuccess { ctx.say("الاعتراف اتحذف"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الحذف.")) }
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

/* ------------------------------------------------------------ lookup tab */

@Composable
private fun VisitLookupTab(ctx: AppCtx, refresh: Int) {
    var persons by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var personQuery by remember { mutableStateOf("") }
    var personId by remember { mutableStateOf("") }
    var visits by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var recording by remember { mutableStateOf(false) }
    val personName = persons.firstOrNull { it.s("id", "person_id") == personId }?.s("full_name", "name").orEmpty()

    LaunchedEffect(refresh) {
        persons = apiResult { ctx.api.listOf("/persons") }.getOrDefault(emptyList())
    }
    LaunchedEffect(personId, refresh, localRefresh) {
        if (personId.isBlank()) { visits = null; return@LaunchedEffect }
        val result = apiResult { ctx.api.listOf("/visits", mapOf("person_id" to personId)) }
        result.onSuccess { visits = it.sortedBy { row -> row.s("visit_date") }; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل الاعترافات.") }
    }

    val rows = visits.orEmpty()
    val gaps = buildList {
        for (index in 1 until rows.size) {
            val from = isoToMillis(rows[index - 1].s("visit_date")) ?: continue
            val to = isoToMillis(rows[index].s("visit_date")) ?: continue
            add(Triple(rows[index - 1].s("visit_date"), rows[index].s("visit_date"), ((to - from) / 86_400_000L).toInt()))
        }
    }
    val avgGap = if (gaps.isEmpty()) null else gaps.sumOf { it.third } / gaps.size
    val notes = rows.filter { it.sOrNull("note") != null }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                SearchField(personQuery, { personQuery = it; personId = "" }, "اكتب اسم الشخص لعمل كشف...")
                PersonChips(persons, personQuery, personId) { personId = it }
                if (personId.isNotBlank()) {
                    FsButton("＋ تسجيل اعتراف", { recording = true }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        when {
            personId.isBlank() -> item { EmptyBox("اختار شخص لعمل كشف", "اكتب اسم الشخص، وهتلاقي تاريخ اعترافاته والفواصل بينها وملاحظاته.", "🔍") }
            visits == null -> item { LoadingBox() }
            rows.isEmpty() -> item { EmptyBox("مفيش اعترافات مسجلة", "مفيش اعترافات مسجلة لـ$personName لسه.", "📅") }
            else -> {
                item {
                    FsCard {
                        Text(personName, style = MaterialTheme.typography.titleMedium, color = Navy)
                        Text(
                            listOfNotNull(
                                "${rows.size} اعتراف",
                                "آخر مرة ${dateShort(rows.last().s("visit_date"))}",
                                avgGap?.let { "متوسط الفاصل $it يوم" }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = Info
                        )
                        ChipRow { rows.forEach { row -> FsChip(dateShort(row.s("visit_date")), false) {} } }
                        if (gaps.isNotEmpty()) {
                            Text("الفترات بين الاعترافات", style = MaterialTheme.typography.labelLarge, color = Navy)
                            val maxGap = (gaps.maxOfOrNull { it.third } ?: 1).coerceAtLeast(1)
                            gaps.forEach { gap ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text("${dateShort(gap.first)} → ${dateShort(gap.second)}", style = MaterialTheme.typography.labelSmall, color = Info, modifier = Modifier.weight(1f))
                                    Box(
                                        Modifier
                                            .width((72 * (gap.third.toFloat() / maxGap)).coerceAtLeast(6f).dp)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Primary)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("${gap.third} يوم", style = MaterialTheme.typography.labelSmall, color = Navy)
                                }
                            }
                        }
                    }
                }
                item {
                    FsCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("الملاحظات (${notes.size})", style = MaterialTheme.typography.titleSmall, color = Navy, modifier = Modifier.weight(1f))
                            FsButton("تسجيل اعتراف", { recording = true }, kind = "soft")
                        }
                        if (notes.isEmpty()) {
                            Text("مفيش ملاحظات مكتوبة عنه.", style = MaterialTheme.typography.bodySmall, color = Info)
                        } else notes.forEach { row ->
                            Text("${dateShort(row.s("visit_date"))} · ${row.s("note")}", style = MaterialTheme.typography.bodySmall, color = Navy)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (recording) {
        RecordVisitSheet(
            ctx = ctx,
            presetPersonId = personId,
            presetPersonName = personName,
            onDismiss = { recording = false },
            onSaved = { recording = false; localRefresh += 1 }
        )
    }
}

/* ---------------------------------------------------------- record sheet */

@Composable
private fun RecordVisitSheet(
    ctx: AppCtx,
    presetPersonId: String? = null,
    presetPersonName: String? = null,
    requestId: String? = null,
    visitDate: String? = null,
    editing: JsonObject? = null,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val lockPerson = !presetPersonId.isNullOrBlank() || editing != null
    var persons by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var personId by remember { mutableStateOf(presetPersonId ?: editing?.s("person_id").orEmpty()) }
    var personQuery by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("existing") }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newGender by remember { mutableStateOf("m") }
    var newClassId by remember { mutableStateOf("") }
    var vDate by remember { mutableStateOf(visitDate ?: editing?.sOrNull("visit_date") ?: todayIso()) }
    var note by remember { mutableStateOf(editing?.s("note").orEmpty()) }
    var nextDate by remember { mutableStateOf(editing?.sOrNull("next_visit_date").orEmpty()) }
    var nextTime by remember { mutableStateOf(hm(editing?.s("next_visit_time"))) }
    var nextMinutes by remember { mutableStateOf(editing?.i("next_visit_minutes")?.takeIf { it > 0 } ?: 20) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val lockedName = presetPersonName?.takeIf { it.isNotBlank() }
        ?: editing?.s("person_name")?.takeIf { it.isNotBlank() }
        ?: persons.firstOrNull { it.s("id", "person_id") == personId }?.s("full_name", "name")
        ?: "—"

    LaunchedEffect(Unit) {
        if (!lockPerson) persons = apiResult { ctx.api.listOf("/persons") }.getOrDefault(emptyList())
    }

    fun save() {
        if (!lockPerson && mode == "existing" && personId.isBlank()) { error = "اختار الشخص."; return }
        if (!lockPerson && mode == "new" && newName.isBlank()) { error = "اكتب اسم الشخص الجديد."; return }
        if (vDate.isBlank()) { error = "تاريخ الاعتراف مطلوب."; return }
        if (nextDate.isNotBlank() && nextDate < vDate) { error = "ميعاد الاعتراف الجاي لا يسبق تاريخ الاعتراف."; return }
        busy = true
        error = null
        scope.launch {
            val nextParts = if (nextDate.isNotBlank()) listOf<Pair<String, JsonElement?>>(
                "next_visit_date" to jStr(nextDate),
                "next_visit_time" to jStrOpt(nextTime),
                "next_visit_minutes" to if (nextTime.isNotBlank()) jNum(nextMinutes.toString()) else null
            ) else listOf("next_visit_date" to JsonNull)
            val result = if (editing != null) {
                apiResult {
                    ctx.api.mutate(
                        "PATCH", "/visits/${editing.s("id")}",
                        jsonObjectOf("visit_date" to jStr(vDate), "note" to jStr(note), *nextParts.toTypedArray())
                    )
                }
            } else {
                val who = if (mode == "new") {
                    listOf<Pair<String, JsonElement?>>(
                        "new_person" to newPersonBody(newName, newPhone, "", newGender, "", "", "", "", "", newClassId.ifBlank { null })
                    )
                } else listOf("person_id" to jOptNum(personId))
                apiResult {
                    ctx.api.mutate(
                        "POST", "/visits",
                        jsonObjectOf(
                            *who.toTypedArray(),
                            "visit_date" to jStr(vDate),
                            "note" to jStrOpt(note),
                            *nextParts.toTypedArray(),
                            "request_id" to jOptNum(requestId)
                        )
                    )
                }
            }
            busy = false
            result.onSuccess {
                ctx.say(if (editing != null) "الاعتراف اتعدل" else "الاعتراف اتسجل")
                onSaved()
            }.onFailure { error = it.fsMessage("تعذر الحفظ.") }
        }
    }

    Sheet(if (editing != null) "تعديل الاعتراف" else "تسجيل اعتراف", onDismiss) {
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Danger) }
        if (lockPerson) {
            FsCard {
                Text(lockedName, style = MaterialTheme.typography.titleSmall, color = Navy)
            }
        } else {
            Text("الشخص", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                FsChip("شخص موجود", mode == "existing") { mode = "existing" }
                FsChip("+ شخص جديد", mode == "new") { mode = "new" }
            }
            if (mode == "existing") {
                SearchField(personQuery, { personQuery = it }, "ابحث بالاسم")
                PersonChips(persons, personQuery, personId) { personId = it; error = null }
            } else {
                OutlinedField("الاسم بالكامل", newName, { newName = it; error = null })
                OutlinedField("التليفون", newPhone, { newPhone = it })
                ChipRow {
                    FsChip("ذكر", newGender == "m") { newGender = "m" }
                    FsChip("أنثى", newGender == "f") { newGender = "f" }
                }
                if (ctx.classes.isNotEmpty()) {
                    ChipRow {
                        FsChip("بدون فصل", newClassId.isBlank()) { newClassId = "" }
                        ctx.classes.forEach { c -> FsChip(c.name, newClassId == c.id) { newClassId = c.id } }
                    }
                }
            }
        }
        OutlinedField("تاريخ الاعتراف (YYYY-MM-DD)", vDate, { vDate = it; error = null })
        OutlinedField("ميعاد الاعتراف الجاي (اختياري)", nextDate, { nextDate = it; error = null })
        if (nextDate.isNotBlank()) {
            OutlinedField("وقت الاعتراف الجاي (HH:MM)", nextTime, { nextTime = it })
            ChipRow {
                listOf(10, 15, 20, 25, 30, 45).forEach { value -> FsChip("$value دقيقة", nextMinutes == value) { nextMinutes = value } }
            }
        }
        OutlinedField("الملاحظة (ظاهرة لأبونا بس)", note, { note = it })
        requestId?.takeIf { it.isNotBlank() }?.let {
            if (editing == null) Text("هذا الاعتراف مرتبط بطلب حجز.", style = MaterialTheme.typography.bodySmall, color = Info)
        }
        FsButton(if (busy) "جارٍ الحفظ..." else "حفظ", { save() }, enabled = !busy, modifier = Modifier.fillMaxWidth())
    }
}

/* ---------------------------------------------------------- schedule tab */

@Composable
private fun VisitScheduleTab(ctx: AppCtx, refresh: Int) {
    val scope = rememberCoroutineScope()
    var fathers by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var fatherId by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("week") }
    var anchor by remember { mutableStateOf(todayIso()) }
    var slots by remember { mutableStateOf<List<JsonObject>?>(null) }
    var requests by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var editingSlot by remember { mutableStateOf<JsonObject?>(null) }
    var showSlotForm by remember { mutableStateOf(false) }
    var deletingSlot by remember { mutableStateOf<JsonObject?>(null) }
    var showBulk by remember { mutableStateOf(false) }

    val dateFrom = if (mode == "week") anchor else monthRange(anchor).first
    val dateTo = if (mode == "week") addDays(anchor, 6) else monthRange(anchor).second

    LaunchedEffect(refresh) {
        val result = apiResult { ctx.api.listOf("/visit-fathers") }
        result.onSuccess { f ->
            fathers = f
            if (fatherId.isBlank() && f.isNotEmpty()) {
                val own = if (ctx.profile?.roleKey == "abona") f.firstOrNull { it.s("father_name") == ctx.profile?.displayName } else null
                fatherId = (own ?: f.first()).s("father_id", "id")
            }
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل الآباء.") }
    }
    LaunchedEffect(fatherId, dateFrom, dateTo, refresh, localRefresh) {
        if (fatherId.isBlank()) { slots = emptyList(); return@LaunchedEffect }
        slots = null
        val result = apiResult {
            val s = ctx.api.listOf("/visit-slots", mapOf("father_id" to fatherId, "date_from" to dateFrom, "date_to" to dateTo))
            val r = ctx.api.listOf("/visit-requests", mapOf("father_id" to fatherId, "date_from" to dateFrom, "date_to" to dateTo))
            s to r
        }
        result.onSuccess { (s, r) -> slots = s; requests = r; error = null }
            .onFailure { slots = emptyList(); error = it.fsMessage("تعذر تحميل الجدولة.") }
    }

    val activeReq = requests.filter { it.s("status") == "pending" || it.s("status") == "approved" }
    fun bookedCount(slot: JsonObject): Int {
        val from = timeToMin(slot.s("time_from")) ?: return 0
        val to = timeToMin(slot.s("time_to")) ?: return 0
        return activeReq.count { req ->
            if (req.s("visit_date") != slot.s("date")) return@count false
            val start = timeToMin(req.s("visit_time")) ?: return@count false
            start >= from && start < to
        }
    }
    val grouped = slots.orEmpty().groupBy { it.s("date") }.toList().sortedBy { it.first }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                if (fathers.isNotEmpty()) {
                    ChipRow {
                        fathers.forEach { f ->
                            val id = f.s("father_id", "id")
                            FsChip(f.s("father_name", "full_name"), fatherId == id) { fatherId = id }
                        }
                    }
                }
                ChipRow {
                    FsChip("أسبوع", mode == "week") { mode = "week" }
                    FsChip("شهر", mode == "month") { mode = "month" }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsButton("السابق", {
                        anchor = if (mode == "week") addDays(anchor, -7) else addMonths(anchor, -1)
                    }, kind = "soft")
                    FsButton("التالي", {
                        anchor = if (mode == "week") addDays(anchor, 7) else addMonths(anchor, 1)
                    }, kind = "soft")
                }
                OutlinedField("بداية الفترة (YYYY-MM-DD)", anchor, { anchor = it.ifBlank { todayIso() } })
                Text("$dateFrom — $dateTo", style = MaterialTheme.typography.bodySmall, color = Info)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsButton("أيام متكررة", { showBulk = true }, kind = "soft", enabled = fatherId.isNotBlank(), modifier = Modifier.weight(1f))
                    FsButton("＋ نافذة جديدة", { editingSlot = null; showSlotForm = true }, enabled = fatherId.isNotBlank(), modifier = Modifier.weight(1f))
                }
            }
        }
        when {
            fatherId.isBlank() -> item { EmptyBox("اختار الأب", "اختار الأب عشان نعرض مواعيده.", "📅") }
            slots == null -> item { LoadingBox() }
            grouped.isEmpty() -> item { EmptyBox("مفيش نوافذ في الفترة دي", "ضيف نافذة جديدة أو جرّب أسبوع/شهر تاني.", "📅") }
            else -> grouped.forEach { (date, daySlots) ->
                item {
                    Text(formatDateAr(date), style = MaterialTheme.typography.titleSmall, color = Navy, modifier = Modifier.padding(top = 4.dp))
                }
                items(daySlots, key = { it.s("id") }) { slot ->
                    val booked = bookedCount(slot)
                    FsCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${hm(slot.s("time_from"))} — ${hm(slot.s("time_to"))}", style = MaterialTheme.typography.titleSmall, color = Navy)
                                Text(if (booked > 0) "$booked طلب محجوز" else "فاضي", style = MaterialTheme.typography.bodySmall, color = if (booked > 0) Orange else Info)
                            }
                            RoundGlyph("✎", onClick = { editingSlot = slot; showSlotForm = true }, size = 32.dp)
                            Spacer(Modifier.width(6.dp))
                            RoundGlyph("🗑", onClick = { deletingSlot = slot }, tint = Danger, bg = Danger.copy(alpha = 0.12f), size = 32.dp)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (showSlotForm) {
        val slot = editingSlot
        var sDate by remember(slot) { mutableStateOf(slot?.sOrNull("date") ?: todayIso()) }
        var from by remember(slot) { mutableStateOf(hm(slot?.s("time_from")).ifBlank { "16:00" }) }
        var to by remember(slot) { mutableStateOf(hm(slot?.s("time_to")).ifBlank { "19:00" }) }
        Sheet(if (slot != null) "تعديل النافذة" else "نافذة جديدة", { showSlotForm = false }) {
            OutlinedField("اليوم (YYYY-MM-DD)", sDate, { sDate = it })
            OutlinedField("من (HH:MM)", from, { from = it })
            OutlinedField("إلى (HH:MM)", to, { to = it })
            FsButton("حفظ", {
                if (to <= from) { ctx.say("وقت النهاية لازم يكون بعد البداية."); return@FsButton }
                scope.launch {
                    val result = if (slot != null) {
                        apiResult {
                            ctx.api.mutate("PATCH", "/visit-slots/${slot.s("id")}", jsonObjectOf("date" to jStr(sDate), "time_from" to jStr(from), "time_to" to jStr(to)))
                        }
                    } else {
                        apiResult {
                            ctx.api.mutate(
                                "POST", "/visit-slots",
                                jsonObjectOf("father_id" to jNum(fatherId), "date" to jStr(sDate), "time_from" to jStr(from), "time_to" to jStr(to))
                            )
                        }
                    }
                    result.onSuccess { ctx.say(if (slot != null) "النافذة اتعدلت" else "النافذة اتضافت"); showSlotForm = false; localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الحفظ.")) }
                }
            }, modifier = Modifier.fillMaxWidth())
        }
    }

    deletingSlot?.let { slot ->
        ConfirmDialog(
            "حذف النافذة",
            "هتحذف نافذة يوم ${slot.s("date")} من ${hm(slot.s("time_from"))} لـ ${hm(slot.s("time_to"))}.",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/visit-slots/${slot.s("id")}") }
                    result.onSuccess { ctx.say("النافذة اتحذفت"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الحذف.")) }
                }
            },
            onDismiss = { deletingSlot = null }
        )
    }

    if (showBulk) {
        val weekdays = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
        var days by remember { mutableStateOf(setOf(5)) }
        var weeks by remember { mutableStateOf("4") }
        var from by remember { mutableStateOf("16:00") }
        var to by remember { mutableStateOf("19:00") }
        var saving by remember { mutableStateOf(false) }
        Sheet("إضافة أيام متكررة", { showBulk = false }) {
            Text("أيام الأسبوع", style = MaterialTheme.typography.labelLarge, color = Navy)
            ChipRow {
                weekdays.forEachIndexed { index, label ->
                    FsChip(label, index in days) { days = if (index in days) days - index else days + index }
                }
            }
            OutlinedField("عدد الأسابيع", weeks, { weeks = it })
            OutlinedField("من (HH:MM)", from, { from = it })
            OutlinedField("إلى (HH:MM)", to, { to = it })
            FsButton(if (saving) "جارٍ الإضافة..." else "إضافة", enabled = !saving, onClick = {
                if (days.isEmpty()) { ctx.say("اختار يوم واحد على الأقل."); return@FsButton }
                if (to <= from) { ctx.say("وقت النهاية لازم يكون بعد البداية."); return@FsButton }
                val weekCount = (weeks.toIntOrNull() ?: 1).coerceIn(1, 12)
                saving = true
                scope.launch {
                    val today = todayIso()
                    val base = addDays(today, -weekdayOf(today))
                    var saved = 0
                    var failed = 0
                    for (week in 0 until weekCount) {
                        for (day in days.sorted()) {
                            val target = addDays(base, week * 7 + day)
                            if (target < today) continue
                            val result = apiResult {
                                ctx.api.mutate(
                                    "POST", "/visit-slots",
                                    jsonObjectOf("father_id" to jNum(fatherId), "date" to jStr(target), "time_from" to jStr(from), "time_to" to jStr(to))
                                )
                            }
                            if (result.isSuccess) saved += 1 else failed += 1
                        }
                    }
                    saving = false
                    if (saved > 0) ctx.say("اتضافت $saved نافذة" + if (failed > 0) "، وفشلت $failed" else "")
                    else ctx.say("مفيش نوافذ اتضافت. راجع الأيام والأوقات.")
                    showBulk = false
                    localRefresh += 1
                }
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/* ----------------------------------------------------------- overview tab */

@Composable
private fun VisitOverviewTab(ctx: AppCtx, refresh: Int) {
    var status by remember { mutableStateOf("all") }
    var classId by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(60) }
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var recording by remember { mutableStateOf<JsonObject?>(null) }
    val canRecord = ctx.profile?.canRecordVisits() == true

    LaunchedEffect(refresh, localRefresh, classId, days) {
        val result = apiResult {
            ctx.api.listOf("/visits/overview", mapOf("class_id" to classId, "days" to days.toString()))
        }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل المواظبة.") }
    }

    val counts = remember(rows) {
        val all = rows.orEmpty()
        mapOf(
            "all" to all.size,
            "regular" to all.count { it.s("status") == "regular" },
            "overdue" to all.count { it.s("status") == "overdue" },
            "never" to all.count { it.s("status") == "never" }
        )
    }
    val filtered = rows.orEmpty().filter { row ->
        (status == "all" || row.s("status") == status) && matchesArabicSearch(row.s("name"), search)
    }
    val className = { id: String -> ctx.classes.firstOrNull { it.id == id }?.name ?: "—" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("overdue" to "متأخر", "never" to "لم يعترف", "regular" to "مواظب").forEach { (key, label) ->
                        FsCard(
                            modifier = Modifier.weight(1f),
                            onClick = { status = if (status == key) "all" else key },
                            padding = 10.dp
                        ) {
                            Text("${counts[key] ?: 0}", style = MaterialTheme.typography.titleLarge, color = Navy)
                            Text(label, style = MaterialTheme.typography.labelSmall, color = Info)
                        }
                    }
                }
                ChipRow {
                    FsChip("الكل (${counts["all"] ?: 0})", status == "all") { status = "all" }
                    FsChip("مواظب (${counts["regular"] ?: 0})", status == "regular") { status = "regular" }
                    FsChip("متأخر (${counts["overdue"] ?: 0})", status == "overdue") { status = "overdue" }
                    FsChip("لم يعترف (${counts["never"] ?: 0})", status == "never") { status = "never" }
                }
                if (ctx.classes.size > 1) {
                    ChipRow {
                        FsChip("كل الفصول", classId.isBlank()) { classId = "" }
                        ctx.classes.forEach { c -> FsChip(c.name, classId == c.id) { classId = c.id } }
                    }
                }
                SearchField(search, { search = it }, "ابحث بالاسم...")
                ChipRow {
                    listOf(30, 45, 60, 90).forEach { value ->
                        FsChip("متأخر بعد $value يوم", days == value) { days = value }
                    }
                }
            }
        }
        when {
            rows == null -> item { LoadingBox() }
            filtered.isEmpty() -> item { EmptyBox("مفيش نتائج", "مفيش حد مطابق للفلتر الحالي. جرّب تغيّر الحالة أو تمسح البحث.", "📊") }
            else -> items(filtered, key = { it.s("person_id") }) { row ->
                val st = row.s("status").ifBlank { "never" }
                val color = when (st) {
                    "regular" -> Success
                    "overdue" -> Orange
                    else -> Info
                }
                val label = when (st) {
                    "regular" -> "مواظب"
                    "overdue" -> "متأخر"
                    else -> "لم يعترف"
                }
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(row.s("name"), 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.s("name") + if (row.b("has_upcoming_request")) " 📅" else "", style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                listOfNotNull(
                                    className(row.s("class_id")).takeIf { it != "—" },
                                    row.sOrNull("last_visit_date")?.let { "آخر اعتراف $it" } + (row.sOrNull("last_father_name")?.let { " · $it" } ?: ""),
                                    row.sOrNull("next_visit_date")?.let { "الجاي $it" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                        }
                        FsBadge(label, color, color.copy(alpha = 0.12f))
                    }
                    row.n("days_since_last")?.let { value ->
                        Text("منذ ${formatNumber(value)} يوم", style = MaterialTheme.typography.labelSmall, color = Info)
                    }
                    if (canRecord) {
                        FsButton("سجّل اعتراف", { recording = row }, kind = "soft", modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    recording?.let { row ->
        RecordVisitSheet(
            ctx = ctx,
            presetPersonId = row.s("person_id"),
            presetPersonName = row.s("name"),
            onDismiss = { recording = null },
            onSaved = { recording = null; localRefresh += 1 }
        )
    }
}

/* ============================================================= visit map */

@Composable
fun VisitMapScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, ctx.selectedClassId) {
        val result = apiResult {
            ctx.api.objOf("/locations/map", mapOf("class_id" to ctx.selectedClassId.orEmpty(), "person_type" to "boys"))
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
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ClassChips(ctx) }
            item {
                Text("${route.size} بيت في المسار · الأقرب أولاً", style = MaterialTheme.typography.bodySmall, color = Info)
            }
            when {
                error != null && data == null -> item { ErrorBox(error ?: "", onRetry = { refresh += 1 }) }
                data == null -> item { LoadingBox() }
                route.isEmpty() -> item { EmptyBox("مفيش مواقع", "الأولاد لسه مسجلوش مواقع بيوتهم.", "📍") }
                else -> items(route) { point ->
                    val name = point.s("full_name", "boy_name", "name").ifBlank { "ولد" }
                    ListCard(
                        title = name,
                        subtitle = listOfNotNull(point.sOrNull("address"), point.sOrNull("zone"), point.sOrNull("phone")).joinToString(" · "),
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

data class CartLine(
    val itemId: String,
    val name: String,
    val unit: String,
    val available: Double,
    val qty: Double
)

@Composable
fun InventoryScreen(ctx: AppCtx) {
    val canManage = ctx.profile?.canManageInventory() == true
    val canRequest = ctx.profile?.canRequestInventory() == true
    val tabs = buildList {
        add("available" to "الوسائل المتاحة")
        add("mine" to "طلباتي")
        add("holdings" to "عهدتي")
        if (canManage) {
            add("store" to "المخزن")
            add("requests" to "الطلبات")
            add("issue" to "تسليم")
            add("outstanding" to "ما لم يرجع")
            add("movements" to "الحركات")
        }
    }
    var tab by remember { mutableStateOf(if (canManage) tabs.indexOfFirst { it.first == "store" }.coerceAtLeast(0) else 0) }
    var refresh by remember { mutableStateOf(0) }
    var issueRequest by remember { mutableStateOf<JsonObject?>(null) }
    var cart by remember { mutableStateOf<Map<String, CartLine>>(emptyMap()) }
    val activeKey = tabs.getOrElse(tab.coerceIn(0, tabs.size - 1)) { tabs.first() }.first

    fun pickTab(key: String) {
        if (key != "issue") issueRequest = null
        tab = tabs.indexOfFirst { it.first == key }.coerceAtLeast(0)
    }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "وسائل الإيضاح",
            subtitle = "اطلب اللي محتاجه، وتابع العهدة والمخزن.",
            onBack = if (!ctx.isRoot) ({ ctx.pop() }) else null,
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
                if (cart.isNotEmpty()) {
                    RoundGlyph("🛒", onClick = { pickTab("available") }, tint = NavyDark, bg = Gold, size = 34.dp)
                }
            }
        )
        TabsBar(tabs.map { it.second }, tab.coerceIn(0, tabs.size - 1), { pickTab(tabs[it].first) })
        Box(Modifier.fillMaxSize()) {
            when (activeKey) {
                "available" -> InvAvailableTab(ctx, refresh, canManage, cart) { cart = it }
                "mine" -> InvMineTab(ctx, refresh)
                "holdings" -> InvHoldingsTab(ctx, refresh)
                "store" -> InvStoreTab(ctx, refresh) { pickTab(it) }
                "requests" -> InvRequestsTab(ctx, refresh) { req ->
                    issueRequest = req
                    pickTab("issue")
                }
                "issue" -> InvIssueTab(ctx, refresh, issueRequest) { refresh += 1 }
                "outstanding" -> InvOutstandingTab(ctx, refresh)
                else -> InvMovementsTab(ctx, refresh)
            }
        }
    }
}

/* ----------------------------------------------------- available tab */

@Composable
private fun InvAvailableTab(
    ctx: AppCtx,
    refresh: Int,
    staff: Boolean,
    cart: Map<String, CartLine>,
    onCart: (Map<String, CartLine>) -> Unit
) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<JsonObject>?>(null) }
    var categories by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf("") }
    var availableOnly by remember { mutableStateOf(true) }
    var showReview by remember { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }
    var neededDate by remember { mutableStateOf(nextFriday()) }
    var purpose by remember { mutableStateOf("") }
    var classId by remember { mutableStateOf(ctx.selectedClassId.orEmpty()) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(refresh, localRefresh) {
        val result = apiResult {
            ctx.api.listOf("/inventory/items") to ctx.api.listOf("/inventory/categories")
        }
        result.onSuccess { (i, c) -> items = i; categories = c; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل الوسائل.") }
    }
    LaunchedEffect(ctx.selectedClassId) {
        if (classId.isBlank()) classId = ctx.selectedClassId.orEmpty()
    }

    fun setQty(item: JsonObject, qty: Double) {
        val id = item.s("id")
        val max = item.n("available") ?: 0.0
        val next = qty.coerceIn(0.0, max)
        val copy = cart.toMutableMap()
        if (next <= 0) copy.remove(id) else copy[id] = CartLine(id, item.s("name"), item.s("unit"), max, next)
        onCart(copy)
    }

    val term = search.trim()
    val rows = items.orEmpty().filter { item ->
        val available = item.n("available") ?: 0.0
        (term.isBlank() || matchesArabicSearch(item.s("name"), term) || matchesArabicSearch(item.s("category_name"), term)) &&
            (categoryId.isBlank() || item.s("category_id") == categoryId) &&
            (!availableOnly || available > 0)
    }
    val cartLines = cart.values.toList()
    val cartCount = cartLines.sumOf { it.qty }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                SearchField(search, { search = it }, "ابحث عن وسيلة...")
                ChipRow {
                    FsChip("الكل", categoryId.isBlank()) { categoryId = "" }
                    categories.forEach { c ->
                        val id = c.s("id")
                        FsChip(c.s("name"), categoryId == id) { categoryId = if (categoryId == id) "" else id }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToggleChip("المتاح فقط", availableOnly) { availableOnly = !availableOnly }
                    if (canRequestInventory(ctx)) {
                        FsButton("مش لاقي حاجة؟ اطلب صنف", { showCustom = true }, kind = "soft")
                    }
                }
            }
        }
        if (cartLines.isNotEmpty()) {
            item {
                FsCard {
                    Text("${cartLines.size} صنف · ${formatNumber(cartCount)} كمية", style = MaterialTheme.typography.titleSmall, color = Navy)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FsButton("تفريغ", { onCart(emptyMap()) }, kind = "outline", modifier = Modifier.weight(1f))
                        FsButton("استكمال الطلب", { showReview = true }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        when {
            items == null -> item { LoadingBox() }
            rows.isEmpty() -> item { EmptyBox("مفيش وسائل", "مفيش نتائج مطابقة. جرّب تمسح البحث أو تغيّر التصنيف.", "📦") }
            else -> items(rows, key = { it.s("id") }) { item ->
                val id = item.s("id")
                val available = item.n("available") ?: 0.0
                val line = cart[id]
                val isLow = item.b("is_low")
                val returnable = item.b("is_returnable")
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.s("name").ifBlank { "وسيلة #$id" }, style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                listOfNotNull(
                                    item.sOrNull("category_name"),
                                    item.sOrNull("location_name")?.takeIf { it.isNotBlank() },
                                    "المتاح: ${qtyUnit(available, item.s("unit"))}"
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                            if (staff) {
                                Text(
                                    "الرصيد: ${formatNumber(item.n("qty_on_hand"))} · المحجوز: ${formatNumber(item.n("reserved"))}",
                                    style = MaterialTheme.typography.labelSmall, color = Info
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FsBadge(
                                when {
                                    available <= 0 -> "خلص"
                                    isLow -> "قليل"
                                    else -> "متاح"
                                },
                                when {
                                    available <= 0 -> Info
                                    isLow -> Orange
                                    else -> Success
                                },
                                when {
                                    available <= 0 -> Color(0xFFEDF0F7)
                                    isLow -> Orange.copy(alpha = 0.12f)
                                    else -> Success.copy(alpha = 0.12f)
                                }
                            )
                            if (returnable) FsBadge("بيرجع", Primary, PrimarySoft)
                        }
                    }
                    if (available > 0 && canRequestInventory(ctx)) {
                        if (line == null) {
                            FsButton("＋ أضف", { setQty(item, 1.0) }, kind = "soft", modifier = Modifier.fillMaxWidth())
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FsButton("−", { setQty(item, line.qty - 1) }, kind = "outline", modifier = Modifier.weight(1f))
                                Text(formatNumber(line.qty), style = MaterialTheme.typography.titleMedium, color = Navy)
                                FsButton("＋", { setQty(item, line.qty + 1) }, kind = "soft", enabled = line.qty < available, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (showReview) {
        Sheet("مراجعة الطلب (${cartLines.size} صنف)", { showReview = false }) {
            cartLines.forEach { line ->
                val item = items.orEmpty().firstOrNull { it.s("id") == line.itemId }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(line.name, style = MaterialTheme.typography.titleSmall, color = Navy)
                        Text(qtyUnit(line.qty, line.unit), style = MaterialTheme.typography.bodySmall, color = Info)
                    }
                    if (item != null) {
                        FsButton("−", { setQty(item, line.qty - 1) }, kind = "outline")
                        Text(formatNumber(line.qty), style = MaterialTheme.typography.titleSmall, color = Navy)
                        FsButton("＋", { setQty(item, line.qty + 1) }, kind = "soft", enabled = line.qty < line.available)
                    }
                }
            }
            OutlinedField("الغرض من الطلب", purpose, { purpose = it })
            OutlinedField("محتاجه امتى (YYYY-MM-DD)", neededDate, { neededDate = it })
            if (ctx.classes.isNotEmpty()) {
                Text("الفصل", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("بدون فصل", classId.isBlank()) { classId = "" }
                    ctx.classes.forEach { c -> FsChip(c.name, classId == c.id) { classId = c.id } }
                }
            }
            FsButton(if (busy) "جارٍ الإرسال..." else "ابعت الطلب", enabled = !busy && cartLines.isNotEmpty(), onClick = {
                busy = true
                scope.launch {
                    val lineJson = cartLines.map { line ->
                        jsonObjectOf("item_id" to jNum(line.itemId), "qty" to JsonPrimitive(line.qty))
                    }
                    val body = jsonObjectOf(
                        "needed_date" to jStrOpt(neededDate),
                        "class_id" to jOptNum(classId),
                        "purpose" to jStrOpt(purpose),
                        "lines" to jsonArrayOf(lineJson)
                    )
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/requests", body) }
                    busy = false
                    result.onSuccess {
                        ctx.say("الطلب اتبعت لخادم الوسائل")
                        onCart(emptyMap())
                        purpose = ""
                        neededDate = nextFriday()
                        showReview = false
                        localRefresh += 1
                    }.onFailure {
                        ctx.say(it.fsMessage("تعذر إرسال الطلب."))
                        localRefresh += 1
                    }
                }
            }, modifier = Modifier.fillMaxWidth())
        }
    }

    if (showCustom) {
        var cName by remember { mutableStateOf("") }
        var cUnit by remember { mutableStateOf("قطعة") }
        var cQty by remember { mutableStateOf("1") }
        var cNote by remember { mutableStateOf("") }
        var cCategoryId by remember { mutableStateOf("") }
        var cPurpose by remember { mutableStateOf(purpose) }
        var cDate by remember { mutableStateOf(neededDate) }
        var cClassId by remember { mutableStateOf(classId) }
        Sheet("طلب صنف مش موجود", { showCustom = false }) {
            OutlinedField("اسم الصنف المطلوب", cName, { cName = it })
            OutlinedField("الوحدة", cUnit, { cUnit = it })
            OutlinedField("الكمية", cQty, { cQty = it })
            if (categories.isNotEmpty()) {
                Text("التصنيف", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("بدون تصنيف", cCategoryId.isBlank()) { cCategoryId = "" }
                    categories.forEach { c -> FsChip(c.s("name"), cCategoryId == c.s("id")) { cCategoryId = c.s("id") } }
                }
            }
            OutlinedField("الغرض (اختياري)", cPurpose, { cPurpose = it })
            OutlinedField("محتاجه امتى (YYYY-MM-DD)", cDate, { cDate = it })
            if (ctx.classes.isNotEmpty()) {
                ChipRow {
                    FsChip("بدون فصل", cClassId.isBlank()) { cClassId = "" }
                    ctx.classes.forEach { c -> FsChip(c.name, cClassId == c.id) { cClassId = c.id } }
                }
            }
            OutlinedField("ملاحظة (اختياري)", cNote, { cNote = it })
            FsButton("ابعت الطلب", onClick = {
                if (cName.isBlank()) { ctx.say("اكتب اسم الصنف المطلوب."); return@FsButton }
                val qty = cQty.toDoubleOrNull()
                if (qty == null || qty < 1) { ctx.say("حدد الكمية."); return@FsButton }
                scope.launch {
                    val custom = jsonObjectOf(
                        "name" to jStr(cName.trim()),
                        "unit" to jStr(cUnit.ifBlank { "قطعة" }),
                        "category_id" to jOptNum(cCategoryId),
                        "qty" to JsonPrimitive(qty),
                        "note" to jStrOpt(cNote)
                    )
                    val body = jsonObjectOf(
                        "needed_date" to jStrOpt(cDate),
                        "class_id" to jOptNum(cClassId),
                        "purpose" to jStrOpt(cPurpose),
                        "lines" to jsonArrayOf(emptyList()),
                        "custom_lines" to jsonArrayOf(listOf(custom))
                    )
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/requests", body) }
                    result.onSuccess {
                        ctx.say("الطلب اتبعت لخادم الوسائل")
                        showCustom = false
                        localRefresh += 1
                    }.onFailure { ctx.say(it.fsMessage("تعذر إرسال الطلب.")) }
                }
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun canRequestInventory(ctx: AppCtx): Boolean = ctx.profile?.canRequestInventory() == true

/* ---------------------------------------------------------- mine tab */

@Composable
private fun InvMineTab(ctx: AppCtx, refresh: Int) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var cancelId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh, localRefresh) {
        val result = apiResult { ctx.api.listOf("/inventory/requests", mapOf("mine" to "true")) }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الطلبات.") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        when {
            rows == null -> item { LoadingBox() }
            rows!!.isEmpty() -> item { EmptyBox("مفيش طلبات لسه", "اطلب من تبويب «الوسائل المتاحة».", "🧾") }
            else -> items(rows!!, key = { it.s("id") }) { req ->
                InvRequestCard(req, cancellable = req.s("status") in setOf("pending", "approved") && req.list("lines").all { (it.n("qty_issued") ?: 0.0) <= 0.0 }) {
                    cancelId = req.s("id")
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    cancelId?.let { id ->
        ConfirmDialog(
            "إلغاء الطلب",
            "متأكد؟ الكميات المحجوزة هترجع للمخزن.",
            confirmLabel = "تأكيد الإلغاء",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/requests/$id/cancel", jsonObjectOf()) }
                    result.onSuccess { ctx.say("الطلب اتلغى"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الإلغاء.")) }
                }
            },
            onDismiss = { cancelId = null }
        )
    }
}

@Composable
private fun InvRequestCard(
    req: JsonObject,
    cancellable: Boolean = false,
    onCancel: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null
) {
    val status = req.s("status").ifBlank { "pending" }
    val color = statusColorInv(status)
    FsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    req.s("requested_by_name").ifBlank { "طلب #${req.s("id")}" } +
                        (req.sOrNull("class_name")?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.titleSmall, color = Navy
                )
                Text(
                    listOfNotNull(
                        "طلب #${req.s("id")}",
                        req.sOrNull("requested_at"),
                        req.sOrNull("needed_date")?.let { "محتاجه: $it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Info
                )
            }
            FsBadge(statusLabelInv(status), color, color.copy(alpha = 0.12f))
        }
        req.sOrNull("purpose")?.let {
            Text("الغرض: $it", style = MaterialTheme.typography.bodySmall, color = Info)
        }
        req.list("lines").forEach { line ->
            val unit = line.s("unit")
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(line.s("item_name").ifBlank { "صنف" }, style = MaterialTheme.typography.bodyMedium, color = Navy, modifier = Modifier.weight(1f))
                    if (line.b("is_new_item")) FsBadge("مش في المخزن", Orange, Orange.copy(alpha = 0.12f))
                    Spacer(Modifier.width(6.dp))
                    Text(qtyUnit(line.n("qty_requested"), unit), style = MaterialTheme.typography.bodySmall, color = Navy)
                }
                val approved = line.n("qty_approved")
                val issued = line.n("qty_issued") ?: 0.0
                val requested = line.n("qty_requested") ?: 0.0
                if (approved != null && approved < requested) {
                    Text("اتقبل منه ${formatNumber(approved)} من ${formatNumber(requested)}", style = MaterialTheme.typography.labelSmall, color = Orange)
                }
                if (issued > 0) {
                    Text("اتسلّم ${qtyUnit(issued, unit)}", style = MaterialTheme.typography.labelSmall, color = Success)
                }
            }
        }
        if (status == "rejected" && req.sOrNull("reject_reason") != null) {
            Text("سبب الرفض: ${req.s("reject_reason")}", style = MaterialTheme.typography.bodySmall, color = Danger)
        }
        if (cancellable && onCancel != null) {
            FsButton("إلغاء الطلب", onCancel, kind = "outline", modifier = Modifier.fillMaxWidth())
        }
        footer?.invoke()
    }
}

/* -------------------------------------------------------- holdings tab */

@Composable
private fun InvHoldingsTab(ctx: AppCtx, refresh: Int) {
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }

    LaunchedEffect(refresh, localRefresh) {
        val result = apiResult { ctx.api.listOf("/inventory/outstanding", mapOf("mine" to "true")) }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل العهدة.") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        when {
            rows == null -> item { LoadingBox() }
            rows!!.isEmpty() -> item { EmptyBox("مفيش عهدة عندك", "مفيش حاجة اتسلّمت لك ولسه ما رجعتش.", "📋") }
            else -> items(rows!!, key = { "${it.s("issue_id")}-${it.s("item_id")}" }) { row ->
                val overdue = row.b("is_overdue")
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(row.s("item_name"), style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text("اتسلّمت ${dateShort(row.sOrNull("issued_at"))}", style = MaterialTheme.typography.bodySmall, color = Info)
                        }
                        if (overdue) FsBadge("متأخر", Orange, Orange.copy(alpha = 0.12f))
                    }
                    Text(
                        listOfNotNull(
                            "المتبقي: ${qtyUnit(row.n("remaining"), row.s("unit"))}",
                            row.sOrNull("expected_return_date")?.let { "الرجوع المتوقع: $it" },
                            "${formatNumber(row.n("days_out"))} يوم"
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Info
                    )
                    if (overdue) {
                        Text("متأخر عن ميعاد الرجوع", style = MaterialTheme.typography.labelSmall, color = Danger)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

/* ----------------------------------------------------------- store tab */

@Composable
private fun InvStoreTab(ctx: AppCtx, refresh: Int, onOpenTab: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<JsonObject>?>(null) }
    var summary by remember { mutableStateOf<JsonObject?>(null) }
    var categories by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var locations by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf("") }
    var lowOnly by remember { mutableStateOf(false) }
    var itemForm by remember { mutableStateOf<JsonObject?>(null) }
    var showItemForm by remember { mutableStateOf(false) }
    var stockItem by remember { mutableStateOf<JsonObject?>(null) }
    var showStock by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf<JsonObject?>(null) }
    var writingOff by remember { mutableStateOf<JsonObject?>(null) }
    var deleting by remember { mutableStateOf<JsonObject?>(null) }
    var historyItem by remember { mutableStateOf<JsonObject?>(null) }
    var showCategories by remember { mutableStateOf(false) }
    var showLocations by remember { mutableStateOf(false) }

    LaunchedEffect(refresh, localRefresh) {
        val result = apiResult {
            val i = ctx.api.listOf("/inventory/items")
            val s = ctx.api.objOf("/inventory/summary")
            val c = ctx.api.listOf("/inventory/categories")
            val l = ctx.api.listOf("/inventory/locations")
            listOf(i, c, l) to s
        }
        result.onSuccess { (lists, s) ->
            items = lists[0]; categories = lists[1]; locations = lists[2]; summary = s
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل المخزن.") }
    }

    val rows = items.orEmpty().filter { item ->
        matchesArabicSearch(item.s("name"), search) &&
            matchesArabicSearch(item.s("category_name"), if (categoryId.isBlank()) "" else "") &&
            (categoryId.isBlank() || item.s("category_id") == categoryId) &&
            (!lowOnly || item.b("is_low"))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                val counters = listOf(
                    Triple("أصناف", summary?.n("items_count"), ""),
                    Triple("قليل", summary?.n("low_stock_count"), "low"),
                    Triple("طلبات في الانتظار", summary?.n("pending_requests"), "requests"),
                    Triple("مستنية تسليم", summary?.n("approved_waiting_issue"), "requests"),
                    Triple("ما لم يرجع", summary?.n("outstanding_lines"), "outstanding"),
                    Triple("متأخر", summary?.n("overdue_lines"), "outstanding")
                )
                counters.chunked(3).forEach { chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        chunk.forEach { (label, value, target) ->
                            FsCard(
                                modifier = Modifier.weight(1f),
                                padding = 10.dp,
                                onClick = {
                                    when (target) {
                                        "low" -> lowOnly = true
                                        "requests", "outstanding" -> onOpenTab(target)
                                        else -> { lowOnly = false; categoryId = ""; search = "" }
                                    }
                                }
                            ) {
                                Text(formatNumber(value ?: 0.0), style = MaterialTheme.typography.titleMedium, color = Navy)
                                Text(label, style = MaterialTheme.typography.labelSmall, color = Info, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        item {
            FsCard {
                SearchField(search, { search = it }, "ابحث عن صنف...")
                ChipRow {
                    FsChip("كل التصنيفات", categoryId.isBlank()) { categoryId = "" }
                    categories.forEach { c ->
                        val id = c.s("id")
                        FsChip(c.s("name"), categoryId == id) { categoryId = if (categoryId == id) "" else id }
                    }
                }
                ToggleChip("القليل فقط", lowOnly) { lowOnly = !lowOnly }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsButton("التصنيفات", { showCategories = true }, kind = "outline", modifier = Modifier.weight(1f))
                    FsButton("الأماكن", { showLocations = true }, kind = "outline", modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsButton("إدخال كمية", { stockItem = null; showStock = true }, kind = "soft", modifier = Modifier.weight(1f))
                    FsButton("＋ صنف جديد", { itemForm = null; showItemForm = true }, modifier = Modifier.weight(1f))
                }
            }
        }
        when {
            items == null -> item { LoadingBox() }
            rows.isEmpty() -> item { EmptyBox("مفيش أصناف", "ضيف أول صنف للمخزن، أو امسح الفلاتر.", "📦") }
            else -> items(rows, key = { it.s("id") }) { item ->
                val isLow = item.b("is_low")
                val returnable = item.b("is_returnable")
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.s("name"), style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                listOfNotNull(
                                    item.sOrNull("category_name"),
                                    item.sOrNull("location_name")?.takeIf { it.isNotBlank() }
                                ).joinToString(" · ").ifBlank { "—" },
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                        }
                        if (isLow) FsBadge("قليل", Orange, Orange.copy(alpha = 0.12f))
                    }
                    Text(
                        "الرصيد: ${formatNumber(item.n("qty_on_hand"))} · المحجوز: ${formatNumber(item.n("reserved"))} · المتاح: ${qtyUnit(item.n("available"), item.s("unit"))}",
                        style = MaterialTheme.typography.bodySmall, color = Navy
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FsBadge(if (returnable) "بيرجع" else "مرة واحدة", if (returnable) Primary else Info, if (returnable) PrimarySoft else Color(0xFFEDF0F7))
                        Spacer(Modifier.weight(1f))
                        RoundGlyph("👁", onClick = { historyItem = item }, size = 30.dp)
                        RoundGlyph("✎", onClick = { itemForm = item; showItemForm = true }, size = 30.dp)
                        RoundGlyph("＋", onClick = { stockItem = item; showStock = true }, size = 30.dp)
                        RoundGlyph("±", onClick = { adjusting = item }, size = 30.dp)
                        RoundGlyph("⚠", onClick = { writingOff = item }, tint = Danger, bg = Danger.copy(alpha = 0.12f), size = 30.dp)
                        RoundGlyph("🗑", onClick = { deleting = item }, tint = Danger, bg = Danger.copy(alpha = 0.12f), size = 30.dp)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    if (showItemForm) {
        ItemFormSheet(ctx, itemForm, categories, locations, { showItemForm = false }) {
            showItemForm = false
            localRefresh += 1
        }
    }
    if (showStock) {
        StockInSheet(ctx, stockItem, items.orEmpty(), locations, { showStock = false }) {
            showStock = false
            localRefresh += 1
        }
    }
    adjusting?.let { item ->
        AdjustSheet(ctx, item, { adjusting = null }) { adjusting = null; localRefresh += 1 }
    }
    writingOff?.let { item ->
        WriteOffSheet(ctx, item, { writingOff = null }) { writingOff = null; localRefresh += 1 }
    }
    historyItem?.let { item -> ItemHistorySheet(ctx, item) { historyItem = null } }
    if (showCategories) {
        CategoriesSheet(ctx, categories, { showCategories = false }) { localRefresh += 1 }
    }
    if (showLocations) {
        LocationsSheet(ctx, locations, { showLocations = false }) { localRefresh += 1 }
    }
    deleting?.let { item ->
        ConfirmDialog(
            "حذف الصنف",
            "هيتأرشف «${item.s("name")}» مش هيتمسح من الحركات القديمة. متأكد؟",
            confirmLabel = "حذف",
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("DELETE", "/inventory/items/${item.s("id")}") }
                    result.onSuccess { ctx.say("الصنف اتحذف"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الحذف.")) }
                }
            },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun ItemFormSheet(
    ctx: AppCtx,
    item: JsonObject?,
    categories: List<JsonObject>,
    locations: List<JsonObject>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(item?.s("name").orEmpty()) }
    var categoryId by remember { mutableStateOf(item?.sOrNull("category_id").orEmpty()) }
    var unit by remember { mutableStateOf(item?.s("unit")?.ifBlank { "قطعة" } ?: "قطعة") }
    var threshold by remember { mutableStateOf(item?.sOrNull("low_stock_threshold").orEmpty()) }
    var locationId by remember { mutableStateOf(item?.sOrNull("location_id").orEmpty()) }
    var description by remember { mutableStateOf(item?.s("description").orEmpty()) }
    var initialQty by remember { mutableStateOf("0") }
    var returnable by remember { mutableStateOf(item?.let { it.b("is_returnable") } ?: true) }

    Sheet(if (item != null) "تعديل الصنف" else "صنف جديد", onDismiss) {
        OutlinedField("الاسم", name, { name = it })
        Text("التصنيف", style = MaterialTheme.typography.labelLarge, color = Navy)
        ChipRow {
            FsChip("بدون تصنيف", categoryId.isBlank()) { categoryId = "" }
            categories.forEach { c -> FsChip(c.s("name"), categoryId == c.s("id")) { categoryId = c.s("id") } }
        }
        OutlinedField("الوحدة", unit, { unit = it })
        OutlinedField("حد التنبيه (يظهر «قليل» عنده)", threshold, { threshold = it })
        if (item == null) OutlinedField("رصيد ابتدائي", initialQty, { initialQty = it })
        Text("المكان", style = MaterialTheme.typography.labelLarge, color = Navy)
        ChipRow {
            FsChip("بدون مكان", locationId.isBlank()) { locationId = "" }
            locations.forEach { l -> FsChip(l.s("name"), locationId == l.s("id")) { locationId = l.s("id") } }
        }
        OutlinedField("الوصف", description, { description = it })
        ToggleChip("بيرجع بعد الاستخدام (عهدة)", returnable) { returnable = !returnable }
        FsButton("حفظ", onClick = {
            if (name.isBlank()) { ctx.say("اسم الصنف مطلوب."); return@FsButton }
            scope.launch {
                val base = listOf<Pair<String, JsonElement?>>(
                    "name" to jStr(name.trim()),
                    "category_id" to jOptNum(categoryId),
                    "unit" to jStr(unit.trim().ifBlank { "قطعة" }),
                    "is_returnable" to jBool(returnable),
                    "low_stock_threshold" to jStrOpt(threshold),
                    "location_id" to jOptNum(locationId),
                    "description" to jStr(description.trim())
                )
                val result = if (item != null) {
                    apiResult { ctx.api.mutate("PATCH", "/inventory/items/${item.s("id")}", jsonObjectOf(*base.toTypedArray())) }
                } else {
                    apiResult {
                        ctx.api.mutate(
                            "POST", "/inventory/items",
                            jsonObjectOf(*base.toTypedArray(), "initial_qty" to JsonPrimitive(initialQty.toDoubleOrNull() ?: 0.0))
                        )
                    }
                }
                result.onSuccess { ctx.say(if (item != null) "الصنف اتعدل" else "الصنف اتضاف"); onSaved() }
                    .onFailure { ctx.say(it.fsMessage("تعذر الحفظ.")) }
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun StockInSheet(
    ctx: AppCtx,
    presetItem: JsonObject?,
    items: List<JsonObject>,
    locations: List<JsonObject>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var itemId by remember { mutableStateOf(presetItem?.s("id").orEmpty()) }
    var qty by remember { mutableStateOf("1") }
    var locationId by remember { mutableStateOf(presetItem?.sOrNull("location_id").orEmpty()) }
    var note by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }

    Sheet("إدخال كمية", onDismiss) {
        if (presetItem == null) {
            Text("الصنف", style = MaterialTheme.typography.labelLarge, color = Navy)
            SearchField(query, { query = it }, "ابحث عن صنف...")
            ChipRow {
                items.filter { matchesArabicSearch(it.s("name"), query) }.take(30).forEach { row ->
                    FsChip("${row.s("name")} (${row.s("unit")})", itemId == row.s("id")) { itemId = row.s("id") }
                }
            }
        } else {
            FsCard { Text("${presetItem.s("name")} (${presetItem.s("unit")})", style = MaterialTheme.typography.titleSmall, color = Navy) }
        }
        OutlinedField("الكمية", qty, { qty = it })
        Text("مكان التخزين", style = MaterialTheme.typography.labelLarge, color = Navy)
        ChipRow {
            FsChip("بدون مكان", locationId.isBlank()) { locationId = "" }
            locations.forEach { l -> FsChip(l.s("name"), locationId == l.s("id")) { locationId = l.s("id") } }
        }
        OutlinedField("ملاحظة (اختياري)", note, { note = it })
        FsButton("إدخال", onClick = {
            val amount = qty.toDoubleOrNull()
            if (itemId.isBlank() || amount == null || amount <= 0) { ctx.say("ضيف صنف وكمية."); return@FsButton }
            scope.launch {
                val body = jsonObjectOf(
                    "note" to jStrOpt(note),
                    "location_id" to jOptNum(locationId),
                    "lines" to jsonArrayOf(listOf(jsonObjectOf("item_id" to jNum(itemId), "qty" to JsonPrimitive(amount))))
                )
                val result = apiResult { ctx.api.mutate("POST", "/inventory/stock-in", body) }
                result.onSuccess { ctx.say("الكمية دخلت المخزن"); onSaved() }
                    .onFailure { ctx.say(it.fsMessage("تعذر الإدخال.")) }
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AdjustSheet(ctx: AppCtx, item: JsonObject, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var newQty by remember { mutableStateOf(formatNumber(item.n("qty_on_hand"))) }
    var reason by remember { mutableStateOf("") }
    Sheet("ضبط الرصيد — ${item.s("name")}", onDismiss) {
        Text(
            "الرصيد الحالي ${formatNumber(item.n("qty_on_hand"))} ${item.s("unit")}، والمحجوز ${formatNumber(item.n("reserved"))}.",
            style = MaterialTheme.typography.bodySmall, color = Info
        )
        OutlinedField("الكمية الفعلية", newQty, { newQty = it })
        OutlinedField("سبب التعديل", reason, { reason = it })
        FsButton("حفظ", onClick = {
            val amount = newQty.toDoubleOrNull()
            if (amount == null || amount < 0) { ctx.say("اكتب الكمية الفعلية."); return@FsButton }
            if (reason.isBlank()) { ctx.say("سبب التعديل مطلوب."); return@FsButton }
            scope.launch {
                val result = apiResult {
                    ctx.api.mutate("POST", "/inventory/items/${item.s("id")}/adjust", jsonObjectOf("new_qty" to JsonPrimitive(amount), "reason" to jStr(reason.trim())))
                }
                result.onSuccess { ctx.say("الرصيد اتظبط"); onSaved() }
                    .onFailure { ctx.say(it.fsMessage("تعذر التعديل.")) }
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun WriteOffSheet(ctx: AppCtx, item: JsonObject, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var qty by remember { mutableStateOf("1") }
    var reason by remember { mutableStateOf("") }
    Sheet("إتلاف كمية — ${item.s("name")}", onDismiss) {
        Text("المتاح ${formatNumber(item.n("available"))}", style = MaterialTheme.typography.bodySmall, color = Info)
        OutlinedField("الكمية", qty, { qty = it })
        OutlinedField("السبب", reason, { reason = it })
        FsButton("تسجيل الإتلاف", onClick = {
            val amount = qty.toDoubleOrNull()
            if (amount == null || amount < 1) { ctx.say("حدد كمية."); return@FsButton }
            if (reason.isBlank()) { ctx.say("سبب الإتلاف مطلوب."); return@FsButton }
            scope.launch {
                val result = apiResult {
                    ctx.api.mutate("POST", "/inventory/items/${item.s("id")}/write-off", jsonObjectOf("qty" to JsonPrimitive(amount), "reason" to jStr(reason.trim())))
                }
                result.onSuccess { ctx.say("الإتلاف اتسجل"); onSaved() }
                    .onFailure { ctx.say(it.fsMessage("تعذر التسجيل.")) }
            }
        }, kind = "danger", modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ItemHistorySheet(ctx: AppCtx, item: JsonObject, onDismiss: () -> Unit) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(refresh) {
        val result = apiResult { ctx.api.objOf("/inventory/items/${item.s("id")}/history") }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل تاريخ الصنف.") }
    }
    Sheet(item.s("name"), onDismiss) {
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Danger) }
        when {
            data == null -> LoadingBox()
            else -> {
                val totals = data?.o("totals") ?: data
                FsCard {
                    Text(
                        "الرصيد: ${formatNumber(totals?.n("qty_on_hand"))} · محجوز: ${formatNumber(totals?.n("reserved"))} · متاح: ${formatNumber(totals?.n("available"))}",
                        style = MaterialTheme.typography.bodySmall, color = Navy
                    )
                    Text(
                        "مع الخدام: ${formatNumber(totals?.n("held"))} · داخل: ${formatNumber(totals?.n("total_in"))} · خارج: ${formatNumber(totals?.n("total_out"))}",
                        style = MaterialTheme.typography.bodySmall, color = Info
                    )
                }
                val requests = data?.list("requests").orEmpty()
                val issues = data?.list("issues").orEmpty()
                val movements = data?.list("movements").orEmpty()
                Text("الطلبات عليه (${requests.size})", style = MaterialTheme.typography.titleSmall, color = Navy)
                if (requests.isEmpty()) Text("محدش طلب الصنف ده لسه.", style = MaterialTheme.typography.bodySmall, color = Info)
                else requests.forEach { row ->
                    Text(
                        "طلب #${row.s("request_id")} — ${row.s("requested_by_name").ifBlank { "بدون اسم" }} · ${statusLabelInv(row.s("status"))}",
                        style = MaterialTheme.typography.bodySmall, color = Navy
                    )
                    Text(
                        "مطلوب ${formatNumber(row.n("qty_requested"))}" +
                            (row.n("qty_approved")?.let { " · مقبول ${formatNumber(it)}" } ?: "") +
                            ((row.n("qty_issued") ?: 0.0).let { if (it > 0) " · اتسلّم ${formatNumber(it)}" else "" }),
                        style = MaterialTheme.typography.labelSmall, color = Info
                    )
                }
                Text("التسليمات والاسترجاع (${issues.size})", style = MaterialTheme.typography.titleSmall, color = Navy)
                if (issues.isEmpty()) Text("الصنف ده ما اتسلّمش لحد لسه.", style = MaterialTheme.typography.bodySmall, color = Info)
                else issues.forEach { row ->
                    Text(
                        "${row.s("person_name").ifBlank { "—" }}${if (row.sOrNull("voided_at") != null) " (ملغي)" else ""}",
                        style = MaterialTheme.typography.bodySmall, color = Navy
                    )
                    Text(
                        "${formatNumber(row.n("qty"))} · رجع ${formatNumber(row.n("qty_returned"))} · ضايع ${formatNumber(row.n("qty_lost"))} · باقي ${formatNumber(row.n("remaining"))}",
                        style = MaterialTheme.typography.labelSmall, color = Info
                    )
                }
                Text("الحركات (${movements.size})", style = MaterialTheme.typography.titleSmall, color = Navy)
                if (movements.isEmpty()) Text("مفيش حركات على الصنف.", style = MaterialTheme.typography.bodySmall, color = Info)
                else movements.forEach { row ->
                    Text(
                        "${movementLabel(row.s("type"))} · ${if ((row.n("qty") ?: 0.0) > 0) "+" else ""}${formatNumber(row.n("qty"))} · ${row.s("created_at")}",
                        style = MaterialTheme.typography.bodySmall, color = Navy
                    )
                    row.sOrNull("note")?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Info) }
                }
            }
        }
    }
}

@Composable
private fun CategoriesSheet(ctx: AppCtx, categories: List<JsonObject>, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    Sheet("التصنيفات", onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { OutlinedField("تصنيف جديد", name, { name = it }) }
            FsButton("إضافة", {
                if (name.isBlank()) return@FsButton
                scope.launch {
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/categories", jsonObjectOf("name" to jStr(name.trim()))) }
                    result.onSuccess { name = ""; ctx.say("التصنيف اتضاف"); onChanged() }
                        .onFailure { ctx.say(it.fsMessage("تعذر الإضافة.")) }
                }
            }, kind = "soft")
        }
        categories.forEach { c ->
            val id = c.s("id")
            if (editingId == id) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { OutlinedField("الاسم", editName, { editName = it }) }
                    FsButton("حفظ", {
                        scope.launch {
                            val result = apiResult { ctx.api.mutate("PATCH", "/inventory/categories/$id", jsonObjectOf("name" to jStr(editName.trim()))) }
                            result.onSuccess { editingId = null; ctx.say("التصنيف اتعدل"); onChanged() }
                                .onFailure { ctx.say(it.fsMessage("تعذر التعديل.")) }
                        }
                    }, kind = "soft")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.s("name"), style = MaterialTheme.typography.bodyMedium, color = Navy, modifier = Modifier.weight(1f))
                    FsButton("تعديل", { editingId = id; editName = c.s("name") }, kind = "outline")
                    Spacer(Modifier.width(6.dp))
                    FsButton("حذف", {
                        scope.launch {
                            val result = apiResult { ctx.api.mutate("DELETE", "/inventory/categories/$id") }
                            result.onSuccess { ctx.say("التصنيف اتحذف"); onChanged() }
                                .onFailure { ctx.say(it.fsMessage("تعذر الحذف.")) }
                        }
                    }, kind = "outline")
                }
            }
        }
    }
}

@Composable
private fun LocationsSheet(ctx: AppCtx, locations: List<JsonObject>, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }
    Sheet("أماكن التخزين", onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { OutlinedField("مكان جديد", name, { name = it }) }
            FsButton("إضافة", {
                if (name.isBlank()) return@FsButton
                scope.launch {
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/locations", jsonObjectOf("name" to jStr(name.trim()))) }
                    result.onSuccess { name = ""; ctx.say("المكان اتضاف"); onChanged() }
                        .onFailure { ctx.say(it.fsMessage("تعذر الإضافة.")) }
                }
            }, kind = "soft")
        }
        locations.forEach { l ->
            val id = l.s("id")
            if (editingId == id) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { OutlinedField("الاسم", editName, { editName = it }) }
                    FsButton("حفظ", {
                        scope.launch {
                            val result = apiResult { ctx.api.mutate("PATCH", "/inventory/locations/$id", jsonObjectOf("name" to jStr(editName.trim()))) }
                            result.onSuccess { editingId = null; ctx.say("المكان اتعدل"); onChanged() }
                                .onFailure { ctx.say(it.fsMessage("تعذر التعديل.")) }
                        }
                    }, kind = "soft")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.s("name"), style = MaterialTheme.typography.bodyMedium, color = Navy)
                        Text("${formatNumber(l.n("items_count"))} صنف", style = MaterialTheme.typography.labelSmall, color = Info)
                    }
                    FsButton("تعديل", { editingId = id; editName = l.s("name") }, kind = "outline")
                    Spacer(Modifier.width(6.dp))
                    FsButton("حذف", {
                        scope.launch {
                            val result = apiResult { ctx.api.mutate("DELETE", "/inventory/locations/$id") }
                            result.onSuccess { ctx.say("المكان اتحذف"); onChanged() }
                                .onFailure { ctx.say(it.fsMessage("تعذر الحذف.")) }
                        }
                    }, kind = "outline")
                }
            }
        }
    }
}

/* -------------------------------------------------------- requests tab */

@Composable
private fun InvRequestsTab(ctx: AppCtx, refresh: Int, onIssue: (JsonObject) -> Unit) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("pending") }
    var date by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var items by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var approving by remember { mutableStateOf<JsonObject?>(null) }
    var rejecting by remember { mutableStateOf<JsonObject?>(null) }
    var reason by remember { mutableStateOf("") }
    var closing by remember { mutableStateOf<JsonObject?>(null) }

    LaunchedEffect(refresh, localRefresh, status, date) {
        val result = apiResult {
            val list = ctx.api.listOf(
                "/inventory/requests",
                mapOf("status" to if (status == "all") "" else status, "date_from" to date, "date_to" to date)
            )
            val allItems = ctx.api.listOf("/inventory/items")
            list to allItems
        }
        result.onSuccess { (list, allItems) -> rows = list; items = allItems; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل الطلبات.") }
    }

    val filtered = rows.orEmpty().filter { matchesArabicSearch(it.s("requested_by_name"), search) }
    val itemById = items.associateBy { it.s("id") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                ChipRow {
                    FsChip("في الانتظار", status == "pending") { status = "pending" }
                    FsChip("مقبولة وتسليم", status == "approved") { status = "approved" }
                    FsChip("الكل", status == "all") { status = "all" }
                }
                OutlinedField("فلتر تاريخ الاحتياج (YYYY-MM-DD)", date, { date = it })
                SearchField(search, { search = it }, "ابحث باسم الطالب...")
            }
        }
        when {
            rows == null -> item { LoadingBox() }
            filtered.isEmpty() -> item { EmptyBox("مفيش طلبات", "مفيش طلبات في الحالة دي. جرّب تبويب تاني.", "🧾") }
            else -> items(filtered, key = { it.s("id") }) { req ->
                val st = req.s("status").ifBlank { "pending" }
                InvRequestCard(req) {
                    req.list("lines").forEach { line ->
                        val item = itemById[line.s("item_id")]
                        val text = if (line.b("is_new_item")) "صنف جديد — هيتضاف للمخزن بالكمية المقبولة"
                        else "المتاح دلوقتي: ${item?.let { qtyUnit(it.n("available"), it.s("unit")) } ?: "—"}"
                        Text(text, style = MaterialTheme.typography.labelSmall, color = Info)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (st == "pending") {
                            FsButton("قبول الطلب", { approving = req }, kind = "soft", modifier = Modifier.weight(1f), glyph = "✓")
                            FsButton("رفض", { rejecting = req; reason = "" }, kind = "outline", modifier = Modifier.weight(1f), glyph = "✕")
                        }
                        if (st == "approved") {
                            val needsDelivery = req.list("lines").any { ((it.n("qty_approved") ?: 0.0) - (it.n("qty_issued") ?: 0.0)) > 0 }
                            if (needsDelivery) {
                                FsButton("سلّم", { onIssue(req) }, modifier = Modifier.weight(1f))
                            }
                            FsButton("إغلاق الطلب", { closing = req }, kind = "outline", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    approving?.let { req ->
        ApproveSheet(ctx, req, itemById, { approving = null }) { approving = null; localRefresh += 1 }
    }
    rejecting?.let { req ->
        Sheet("رفض الطلب — ${req.s("requested_by_name")}", { rejecting = null }) {
            OutlinedField("سبب الرفض (اختياري — بيظهر لصاحب الطلب)", reason, { reason = it })
            FsButton("رفض", onClick = {
                val r = reason.trim()
                val id = req.s("id")
                rejecting = null
                scope.launch {
                    val result = apiResult {
                        ctx.api.mutate("POST", "/inventory/requests/$id/reject", if (r.isBlank()) jsonObjectOf() else jsonObjectOf("reason" to jStr(r)))
                    }
                    result.onSuccess { ctx.say("الطلب اترفض"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الرفض.")) }
                }
            }, kind = "danger", modifier = Modifier.fillMaxWidth())
        }
    }
    closing?.let { req ->
        ConfirmDialog(
            "إغلاق الطلب",
            "هيتقفل طلب ${req.s("requested_by_name")}. الكميات اللي اتسلّمت بتفضل في العهدة.",
            confirmLabel = "إغلاق",
            danger = false,
            onConfirm = {
                scope.launch {
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/requests/${req.s("id")}/close", jsonObjectOf()) }
                    result.onSuccess { ctx.say("الطلب اتقفل"); localRefresh += 1 }
                        .onFailure { ctx.say(it.fsMessage("تعذر الإغلاق.")) }
                }
            },
            onDismiss = { closing = null }
        )
    }
}

@Composable
private fun ApproveSheet(
    ctx: AppCtx,
    req: JsonObject,
    itemById: Map<String, JsonObject>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val lines = req.list("lines")
    var qtys by remember {
        mutableStateOf(lines.associate { line ->
            val requested = line.n("qty_requested") ?: 0.0
            val item = itemById[line.s("item_id")]
            val max = if (line.b("is_new_item") || item == null) requested else minOf(requested, item.n("available") ?: 0.0)
            line.s("id") to max
        })
    }
    val total = qtys.values.sum()
    Sheet("قبول الطلب — ${req.s("requested_by_name")}", onDismiss) {
        Text("طلب #${req.s("id")}", style = MaterialTheme.typography.bodySmall, color = Info)
        lines.forEach { line ->
            val id = line.s("id")
            val item = itemById[line.s("item_id")]
            val requested = line.n("qty_requested") ?: 0.0
            val max = if (line.b("is_new_item") || item == null) requested else minOf(requested, item.n("available") ?: 0.0)
            val current = qtys[id] ?: max
            FsCard {
                Text(line.s("item_name"), style = MaterialTheme.typography.titleSmall, color = Navy)
                Text(
                    "مطلوب ${formatNumber(requested)} · متاح ${item?.let { formatNumber(it.n("available")) } ?: "—"} · أقصى ${formatNumber(max)}",
                    style = MaterialTheme.typography.bodySmall, color = Info
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsButton("−", { qtys = qtys + (id to ((qtys[id] ?: max) - 1).coerceAtLeast(0.0)) }, kind = "outline", enabled = current > 0)
                    Box(Modifier.weight(1f)) {
                        OutlinedField("الكمية المقبولة", formatNumber(current), { text ->
                            val value = text.toDoubleOrNull() ?: 0.0
                            qtys = qtys + (id to value.coerceIn(0.0, max))
                        })
                    }
                    FsButton("＋", { qtys = qtys + (id to ((qtys[id] ?: max) + 1).coerceAtMost(max)) }, kind = "soft", enabled = current < max)
                }
            }
        }
        Text("الحد الأقصى لكل سطر هو المطلوب أو المتاح (الأقل). صفر = رفض السطر.", style = MaterialTheme.typography.labelSmall, color = Info)
        FsButton("قبول", enabled = total > 0, onClick = {
            scope.launch {
                val payload = lines.map { line ->
                    val id = line.s("id")
                    jsonObjectOf("line_id" to jNum(id), "qty_approved" to JsonPrimitive(qtys[id] ?: 0.0))
                }
                val result = apiResult {
                    ctx.api.mutate("POST", "/inventory/requests/${req.s("id")}/approve", jsonObjectOf("lines" to jsonArrayOf(payload)))
                }
                result.onSuccess { ctx.say("الطلب اتقبل"); onSaved() }
                    .onFailure { ctx.say(it.fsMessage("تعذر القبول.")) }
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}

/* ----------------------------------------------------------- issue tab */

data class IssueLine(
    val key: Int,
    val itemId: String = "",
    val qty: String = "",
    val returnable: Boolean? = null,
    val requestLineId: String? = null
)

@Composable
private fun InvIssueTab(ctx: AppCtx, refresh: Int, initialRequest: JsonObject?, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var persons by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var items by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var issues by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var recipient by remember { mutableStateOf("") }
    var personQuery by remember { mutableStateOf("") }
    var expectedReturn by remember { mutableStateOf(todayIso()) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var nextKey by remember { mutableStateOf(1) }
    var lines by remember { mutableStateOf(listOf(IssueLine(0))) }
    var voiding by remember { mutableStateOf<JsonObject?>(null) }
    var voidReason by remember { mutableStateOf("") }

    LaunchedEffect(initialRequest?.s("id")) {
        val preset = initialRequest?.list("lines").orEmpty()
            .filter { ((it.n("qty_approved") ?: 0.0) - (it.n("qty_issued") ?: 0.0)) > 0 }
            .mapIndexed { index, line ->
                IssueLine(
                    key = index,
                    itemId = line.s("item_id"),
                    qty = formatNumber((line.n("qty_approved") ?: 0.0) - (line.n("qty_issued") ?: 0.0)),
                    requestLineId = line.s("id")
                )
            }
        if (preset.isNotEmpty()) {
            lines = preset
            nextKey = preset.size
        }
    }
    LaunchedEffect(refresh, localRefresh) {
        val result = apiResult {
            Triple(ctx.api.listOf("/persons"), ctx.api.listOf("/inventory/items"), ctx.api.listOf("/inventory/issues"))
        }
        result.onSuccess { (p, i, list) -> persons = p; items = i; issues = list; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل بيانات التسليم.") }
    }
    val itemById = items.associateBy { it.s("id") }

    fun patch(key: Int, transform: (IssueLine) -> IssueLine) {
        lines = lines.map { if (it.key == key) transform(it) else it }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                Text("تسليم جديد", style = MaterialTheme.typography.titleSmall, color = Navy)
                initialRequest?.let {
                    FsBadge("من الطلب بتاع ${it.s("requested_by_name").ifBlank { "—" }}", Orange, Orange.copy(alpha = 0.12f))
                }
                Text("المستلم", style = MaterialTheme.typography.labelLarge, color = Navy)
                SearchField(personQuery, { personQuery = it }, "اختار الخادم المستلم")
                PersonChips(persons, personQuery, recipient) { recipient = it }
                val chosen = persons.firstOrNull { it.s("id", "person_id") == recipient }
                chosen?.let { Text("المستلم: ${it.s("full_name", "name")}", style = MaterialTheme.typography.bodySmall, color = Primary) }
            }
        }
        items(lines, key = { it.key }) { line ->
            val item = itemById[line.itemId]
            val max = if (line.requestLineId != null && initialRequest != null) {
                val reqLine = initialRequest.list("lines").firstOrNull { it.s("id") == line.requestLineId }
                maxOf(0.0, minOf((reqLine?.n("qty_approved") ?: 0.0) - (reqLine?.n("qty_issued") ?: 0.0), item?.n("qty_on_hand") ?: 0.0))
            } else item?.n("available")
            val returnable = line.returnable ?: item?.b("is_returnable") ?: true
            FsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الصنف", style = MaterialTheme.typography.labelLarge, color = Navy, modifier = Modifier.weight(1f))
                    if (lines.size > 1) {
                        FsButton("حذف", { lines = lines.filter { it.key != line.key } }, kind = "outline")
                    }
                }
                if (line.itemId.isNotBlank() && item != null) {
                    Text("${item.s("name")} (${item.s("unit")})", style = MaterialTheme.typography.titleSmall, color = Navy)
                } else {
                    var itemQuery by remember(line.key) { mutableStateOf("") }
                    SearchField(itemQuery, { itemQuery = it }, "ابحث عن صنف...")
                    ChipRow {
                        items.filter { matchesArabicSearch(it.s("name"), itemQuery) }.take(30).forEach { option ->
                            FsChip("${option.s("name")} (${option.s("unit")})", line.itemId == option.s("id")) {
                                patch(line.key) { it.copy(itemId = option.s("id"), returnable = null) }
                            }
                        }
                    }
                }
                OutlinedField("الكمية", line.qty, { text -> patch(line.key) { it.copy(qty = text) } })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (max != null) {
                        Text("المتاح ${formatNumber(max)}", style = MaterialTheme.typography.labelSmall, color = Info)
                    }
                    ToggleChip("هيرجع", returnable) { patch(line.key) { it.copy(returnable = !returnable) } }
                }
            }
        }
        item {
            FsCard {
                FsButton("＋ سطر تاني", {
                    lines = lines + IssueLine(nextKey)
                    nextKey += 1
                }, kind = "soft", modifier = Modifier.fillMaxWidth())
                OutlinedField("ميعاد الرجوع المتوقع (YYYY-MM-DD)", expectedReturn, { expectedReturn = it })
                OutlinedField("ملاحظة (اختياري)", note, { note = it })
                FsButton(if (busy) "جارٍ التسليم..." else "تسليم", enabled = !busy, onClick = {
                    if (recipient.isBlank()) { ctx.say("اختار المستلم."); return@FsButton }
                    val valid = lines.filter { it.itemId.isNotBlank() && (it.qty.toDoubleOrNull() ?: 0.0) > 0 }
                    if (valid.isEmpty()) { ctx.say("ضيف صنف وكمية."); return@FsButton }
                    if (valid.map { it.itemId }.distinct().size != valid.size) { ctx.say("مفيش صنف مكرر في نفس التسليم."); return@FsButton }
                    busy = true
                    scope.launch {
                        val payload = valid.map { line ->
                            val item = itemById[line.itemId]
                            jsonObjectOf(
                                "item_id" to jNum(line.itemId),
                                "qty" to JsonPrimitive(line.qty.toDoubleOrNull() ?: 0.0),
                                "is_returnable" to jBool(line.returnable ?: item?.b("is_returnable") ?: true),
                                "request_line_id" to jOptNum(line.requestLineId)
                            )
                        }
                        val body = jsonObjectOf(
                            "issued_to_person_id" to jNum(recipient),
                            "request_id" to jOptNum(initialRequest?.s("id")),
                            "expected_return_date" to jStrOpt(expectedReturn),
                            "note" to jStrOpt(note),
                            "lines" to jsonArrayOf(payload)
                        )
                        val result = apiResult { ctx.api.mutate("POST", "/inventory/issues", body) }
                        busy = false
                        result.onSuccess {
                            ctx.say("التسليم اتسجل")
                            lines = listOf(IssueLine(nextKey))
                            nextKey += 1
                            note = ""
                            expectedReturn = todayIso()
                            localRefresh += 1
                            onChanged()
                        }.onFailure { ctx.say(it.fsMessage("تعذر التسليم.")) }
                    }
                }, modifier = Modifier.fillMaxWidth())
            }
        }
        item { SectionHeader("آخر التسليمات") }
        when {
            issues == null -> item { LoadingBox() }
            issues!!.isEmpty() -> item { EmptyBox("مفيش تسليمات", "أول تسليم هيظهر هنا.", "📦") }
            else -> items(issues!!, key = { it.s("id") }) { issue ->
                val voided = issue.sOrNull("voided_at") != null
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(issue.s("person_name").ifBlank { "—" }, style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                listOfNotNull(issue.sOrNull("issued_at"), issue.sOrNull("issued_by_name")?.let { "سجّله $it" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                        }
                        FsBadge(if (voided) "ملغي" else "اتسلّم", if (voided) Info else Primary, if (voided) Color(0xFFEDF0F7) else PrimarySoft)
                    }
                    issue.list("lines").forEach { line ->
                        Text(
                            "${line.s("item_name")} · ${qtyUnit(line.n("qty"), line.s("unit"))}" +
                                if (line.b("is_returnable")) " · رجع ${formatNumber(line.n("qty_returned"))} · ضايع ${formatNumber(line.n("qty_lost"))}" else "",
                            style = MaterialTheme.typography.bodySmall, color = Navy
                        )
                    }
                    issue.sOrNull("expected_return_date")?.let {
                        Text("الرجوع المتوقع: $it" + (issue.sOrNull("request_id")?.let { r -> " · مرتبط بطلب #$r" } ?: ""), style = MaterialTheme.typography.labelSmall, color = Info)
                    }
                    if (voided) {
                        Text("اتلغى بواسطة ${issue.s("voided_by_name").ifBlank { "—" }}: ${issue.s("void_reason")}", style = MaterialTheme.typography.labelSmall, color = Danger)
                    } else {
                        FsButton("إلغاء تسليم غلط", { voiding = issue; voidReason = "" }, kind = "outline", modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    voiding?.let { issue ->
        Sheet("إلغاء التسليم — ${issue.s("person_name")}", { voiding = null }) {
            OutlinedField("السبب", voidReason, { voidReason = it })
            Text("الإلغاء مسموح طول ما مفيش استرجاع اتسجل على التسليم ده.", style = MaterialTheme.typography.bodySmall, color = Info)
            FsButton("تأكيد الإلغاء", onClick = {
                if (voidReason.isBlank()) { ctx.say("سبب الإلغاء مطلوب."); return@FsButton }
                val r = voidReason.trim()
                val id = issue.s("id")
                voiding = null
                scope.launch {
                    val result = apiResult { ctx.api.mutate("POST", "/inventory/issues/$id/void", jsonObjectOf("reason" to jStr(r))) }
                    result.onSuccess { ctx.say("التسليم اتلغى"); localRefresh += 1; onChanged() }
                        .onFailure { ctx.say(it.fsMessage("تعذر الإلغاء.")) }
                }
            }, kind = "danger", modifier = Modifier.fillMaxWidth())
        }
    }
}

/* ------------------------------------------------------- outstanding tab */

data class ReturnTarget(
    val issueId: String,
    val itemId: String,
    val itemName: String,
    val unit: String,
    val remaining: Double
)

@Composable
private fun InvOutstandingTab(ctx: AppCtx, refresh: Int) {
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var items by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var persons by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var personId by remember { mutableStateOf("") }
    var personQuery by remember { mutableStateOf("") }
    var itemId by remember { mutableStateOf("") }
    var overdue by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var returning by remember { mutableStateOf<Pair<String, List<ReturnTarget>>?>(null) }

    LaunchedEffect(refresh, localRefresh, personId, itemId, overdue) {
        val result = apiResult {
            val list = ctx.api.listOf(
                "/inventory/outstanding",
                mapOf("person_id" to personId, "item_id" to itemId, "overdue" to if (overdue) "true" else "")
            )
            val allItems = if (items.isEmpty()) ctx.api.listOf("/inventory/items") else items
            val allPersons = if (persons.isEmpty()) ctx.api.listOf("/persons") else persons
            Triple(list, allItems, allPersons)
        }
        result.onSuccess { (list, i, p) -> rows = list; items = i; persons = p; error = null }
            .onFailure { error = it.fsMessage("تعذر تحميل العهد.") }
    }

    val filtered = rows.orEmpty().filter { matchesArabicSearch(it.s("person_name"), search) }
    val grouped = filtered.groupBy { it.s("person_id") to it.s("person_name") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                Text("فلتر بالخادم", style = MaterialTheme.typography.labelLarge, color = Navy)
                SearchField(personQuery, { personQuery = it; personId = "" }, "ابحث باسم الخادم")
                if (personQuery.isNotBlank() || personId.isNotBlank()) {
                    PersonChips(persons, personQuery, personId) { personId = it }
                }
                Text("فلتر بالصنف", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("كل الأصناف", itemId.isBlank()) { itemId = "" }
                    items.forEach { item -> FsChip(item.s("name"), itemId == item.s("id")) { itemId = item.s("id") } }
                }
                ToggleChip("المتأخر فقط", overdue) { overdue = !overdue }
                SearchField(search, { search = it }, "ابحث بالاسم...")
                if (personId.isNotBlank() || itemId.isNotBlank() || overdue || search.isNotBlank()) {
                    FsButton("مسح الفلاتر", { personId = ""; personQuery = ""; itemId = ""; overdue = false; search = "" }, kind = "soft", modifier = Modifier.fillMaxWidth())
                }
            }
        }
        when {
            rows == null -> item { LoadingBox() }
            grouped.isEmpty() -> item { EmptyBox("كل حاجة رجعت", "مفيش حاجة مسلّمة ولسه ما رجعتش.", "📋") }
            else -> grouped.forEach { (key, personRows) ->
                val targets = personRows.map {
                    ReturnTarget(it.s("issue_id"), it.s("item_id"), it.s("item_name"), it.s("unit"), it.n("remaining") ?: 0.0)
                }
                item {
                    FsCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${key.second.ifBlank { "—" }} (${personRows.size} صنف)", style = MaterialTheme.typography.titleSmall, color = Navy, modifier = Modifier.weight(1f))
                            FsButton("استلام الكل", { returning = key.second to targets }, kind = "soft")
                        }
                        personRows.forEach { row ->
                            val isOverdue = row.b("is_overdue")
                            Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(row.s("item_name"), style = MaterialTheme.typography.bodyMedium, color = Navy, modifier = Modifier.weight(1f))
                                    if (isOverdue) FsBadge("متأخر", Orange, Orange.copy(alpha = 0.12f)) else FsBadge("معاه", Success, Success.copy(alpha = 0.12f))
                                }
                                Text(
                                    "المتبقي: ${qtyUnit(row.n("remaining"), row.s("unit"))} · اتسلّم ${dateShort(row.sOrNull("issued_at"))}" +
                                        (row.sOrNull("expected_return_date")?.let { " · الرجوع المتوقع $it" } ?: "") +
                                        " · ${formatNumber(row.n("days_out"))} يوم",
                                    style = MaterialTheme.typography.labelSmall, color = Info
                                )
                                FsButton("استلام", {
                                    returning = key.second to listOf(ReturnTarget(row.s("issue_id"), row.s("item_id"), row.s("item_name"), row.s("unit"), row.n("remaining") ?: 0.0))
                                }, kind = "outline", modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }

    returning?.let { (personName, targets) ->
        ReturnSheet(ctx, personName, targets, { returning = null }) {
            returning = null
            localRefresh += 1
        }
    }
}

data class ReturnEntry(
    val issueId: String,
    val issueLineId: String,
    val itemName: String,
    val unit: String,
    val remaining: Double
)

@Composable
private fun ReturnSheet(
    ctx: AppCtx,
    personName: String,
    targets: List<ReturnTarget>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<ReturnEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var values by remember { mutableStateOf<Map<String, Triple<String, String, String>>>(emptyMap()) }
    val issueIds = targets.map { it.issueId }.distinct()

    LaunchedEffect(Unit) {
        val result = apiResult {
            issueIds.map { id -> id to (ctx.api.objOf("/inventory/issues/$id")) }
        }
        result.onSuccess { list ->
            val built = mutableListOf<ReturnEntry>()
            targets.forEach { target ->
                val issue = list.firstOrNull { it.first == target.issueId }?.second
                val line = issue?.list("lines")?.firstOrNull { it.s("item_id") == target.itemId }
                if (line != null) {
                    val lineId = line.s("id")
                    built.add(ReturnEntry(target.issueId, lineId, target.itemName, target.unit, target.remaining))
                    values = values + ("${target.issueId}-${lineId}" to Triple(formatNumber(target.remaining), "0", ""))
                }
            }
            entries = built
        }.onFailure { error = it.fsMessage("تعذر تحميل تفاصيل التسليم.") }
    }

    Sheet("استلام — $personName", onDismiss) {
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Danger) }
        when {
            entries == null -> LoadingBox(label = "جارٍ تحميل التفاصيل...")
            entries!!.isEmpty() -> Text("مفيش سطور قابلة للاستلام.", style = MaterialTheme.typography.bodySmall, color = Info)
            else -> {
                entries!!.forEach { entry ->
                    val key = "${entry.issueId}-${entry.issueLineId}"
                    val value = values[key] ?: Triple(formatNumber(entry.remaining), "0", "")
                    FsCard {
                        Text(entry.itemName, style = MaterialTheme.typography.titleSmall, color = Navy)
                        Text("المتبقي ${qtyUnit(entry.remaining, entry.unit)}", style = MaterialTheme.typography.labelSmall, color = Info)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                OutlinedField("راجع", value.first, { values = values + (key to value.copy(first = it)) })
                            }
                            Box(Modifier.weight(1f)) {
                                OutlinedField("ضايع/اتستهلك", value.second, { values = values + (key to value.copy(second = it)) })
                            }
                        }
                        OutlinedField("ملاحظة", value.third, { values = values + (key to value.copy(third = it)) })
                    }
                }
                FsButton("تسجيل الاستلام", onClick = {
                    val list = entries.orEmpty()
                    val grouped = mutableMapOf<String, MutableList<Pair<String, JsonElement>>>()
                    for (entry in list) {
                        val key = "${entry.issueId}-${entry.issueLineId}"
                        val value = values[key] ?: continue
                        val returned = value.first.toDoubleOrNull() ?: 0.0
                        val lost = value.second.toDoubleOrNull() ?: 0.0
                        if (returned + lost <= 0.0) continue
                        if (returned < 0 || lost < 0 || returned + lost > entry.remaining + 0.0001) {
                            ctx.say("كمية «${entry.itemName}» أكبر من المتبقي (${formatNumber(entry.remaining)}).")
                            return@FsButton
                        }
                        val payload = jsonObjectOf(
                            "issue_line_id" to jNum(entry.issueLineId),
                            "qty_returned" to JsonPrimitive(returned),
                            "qty_lost" to JsonPrimitive(lost),
                            "note" to jStrOpt(value.third)
                        )
                        grouped.getOrPut(entry.issueId) { mutableListOf() }.add(entry.issueId to payload)
                    }
                    if (grouped.isEmpty()) { ctx.say("حدد كمية مرجعة أو مفقودة."); return@FsButton }
                    scope.launch {
                        var firstError: String? = null
                        for ((issueId, pairs) in grouped) {
                            val result = apiResult {
                                ctx.api.mutate(
                                    "POST", "/inventory/issues/$issueId/return",
                                    jsonObjectOf("lines" to jsonArrayOf(pairs.map { it.second }))
                                )
                            }
                            if (result.isFailure) {
                                firstError = result.exceptionOrNull()?.fsMessage("تعذر تسجيل الاستلام.")
                                break
                            }
                        }
                        if (firstError == null) {
                            ctx.say("الاستلام اتسجل")
                            onSaved()
                        } else ctx.say(firstError ?: "تعذر تسجيل الاستلام.")
                    }
                }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/* -------------------------------------------------------- movements tab */

@Composable
private fun InvMovementsTab(ctx: AppCtx, refresh: Int) {
    var items by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var rows by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableStateOf(0) }
    var itemId by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("") }
    var dateFrom by remember { mutableStateOf("") }
    var dateTo by remember { mutableStateOf("") }

    LaunchedEffect(refresh) {
        items = apiResult { ctx.api.listOf("/inventory/items") }.getOrDefault(emptyList())
    }
    LaunchedEffect(refresh, localRefresh, itemId, type, dateFrom, dateTo) {
        val result = apiResult {
            ctx.api.listOf(
                "/inventory/movements",
                mapOf("item_id" to itemId, "type" to type, "date_from" to dateFrom, "date_to" to dateTo)
            )
        }
        result.onSuccess { rows = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل الحركات.") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        error?.let { msg -> item { ErrorBox(msg, onRetry = { localRefresh += 1 }) } }
        item {
            FsCard {
                Text("الصنف", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("كل الأصناف", itemId.isBlank()) { itemId = "" }
                    items.forEach { item -> FsChip(item.s("name"), itemId == item.s("id")) { itemId = if (itemId == item.s("id")) "" else item.s("id") } }
                }
                Text("نوع الحركة", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("كل الأنواع", type.isBlank()) { type = "" }
                    listOf("in" to "دخول", "out" to "خروج", "return" to "رجوع", "write_off" to "إتلاف", "adjust" to "تعديل رصيد").forEach { (value, label) ->
                        FsChip(label, type == value) { type = if (type == value) "" else value }
                    }
                }
                OutlinedField("من تاريخ (YYYY-MM-DD)", dateFrom, { dateFrom = it })
                OutlinedField("إلى تاريخ (YYYY-MM-DD)", dateTo, { dateTo = it })
                if (itemId.isNotBlank() || type.isNotBlank() || dateFrom.isNotBlank() || dateTo.isNotBlank()) {
                    FsButton("مسح الفلاتر", { itemId = ""; type = ""; dateFrom = ""; dateTo = "" }, kind = "soft", modifier = Modifier.fillMaxWidth())
                }
            }
        }
        when {
            rows == null -> item { LoadingBox() }
            rows!!.isEmpty() -> item { EmptyBox("مفيش حركات", "مفيش حركات مطابقة للفلاتر.", "🔄") }
            else -> items(rows!!, key = { it.s("id") }) { mv ->
                val qty = mv.n("qty") ?: 0.0
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(mv.s("item_name").ifBlank { "صنف" }, style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                listOfNotNull(
                                    mv.sOrNull("created_at"),
                                    mv.sOrNull("person_name")?.takeIf { it.isNotBlank() },
                                    mv.sOrNull("created_by_name")?.let { "سجّله $it" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                if (qty > 0) "+${formatNumber(qty)}" else formatNumber(qty),
                                style = MaterialTheme.typography.titleSmall, color = if (qty < 0) Danger else Success
                            )
                            FsBadge(movementLabel(mv.s("type")), Primary, PrimarySoft)
                        }
                    }
                    mv.sOrNull("note")?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Info) }
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

/** Small labelled text field used inside cards. */
@Composable
internal fun OutlinedField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )
}
