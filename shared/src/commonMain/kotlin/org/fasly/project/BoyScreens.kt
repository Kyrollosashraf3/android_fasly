package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/* ============================================================ boy helpers */

private fun boyDateShort(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    return formatDateAr(iso.take(10)).substringAfter(" ", "")
}

private fun boyKindLabel(kind: String): String = when (kind) {
    "task_reward" -> "مكافأة مسابقة"
    "send" -> "تحويل من الخادم"
    "charge" -> "شحن"
    "deduct" -> "خصم"
    "trip_payment" -> "دفع رحلة"
    "refund" -> "استرجاع"
    else -> kind
}

private suspend fun boyOverview(ctx: AppCtx): JsonObject? = ctx.api.objOf("/boy/me/overview")

@Composable
private fun BoyProgressBar(percent: Double, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(NavyLine)
    ) {
        Box(
            Modifier
                .fillMaxWidth((percent / 100.0).coerceIn(0.0, 1.0).toFloat())
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(color)
        )
    }
}

@Composable
private fun BoyInfoRow(label: String, value: String, mono: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Info)
        Text(
            value.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            color = Navy,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.then(if (mono) Modifier else Modifier)
        )
    }
}

/* ============================================================ boy home */

@Composable
fun BoyHomeScreen(ctx: AppCtx) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var taskTab by remember { mutableStateOf("pending") }
    var busyTrip by remember { mutableStateOf<String?>(null) }
    var noteOpen by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        val result = apiResult { boyOverview(ctx) }
        result.onSuccess { data = it; error = null }
            .onFailure { if (data == null) error = it.fsMessage("تعذر تحميل حسابك.") }
    }

    val name = data?.s("full_name")?.ifBlank { null }
        ?: ctx.profile?.displayName?.ifBlank { null } ?: "يا بطل"
    val className = data?.s("class_name")?.ifBlank { null }
        ?: ctx.profile?.assignments?.firstOrNull { it.roleKey == "user" }?.className
    val wallet = data?.o("wallet")
    val balance = wallet?.n("balance") ?: 0.0
    val transactions = wallet?.list("transactions").orEmpty()
    val attendance = data?.o("attendance") ?: JsonObject(emptyMap())
    val trips = data?.list("trips").orEmpty()
    val pendingTasks = data?.list("pending_tasks").orEmpty()
    val doneTasks = data?.list("done_tasks").orEmpty()
    val standings = data?.list("team_standings").orEmpty()
    val shownTasks = if (taskTab == "pending") pendingTasks else doneTasks
    val totalSessions = attendance.i("total_sessions")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF0F172A), Navy, Color(0xFF2F5BD7))))
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(170.dp)
                        .clip(CircleShape)
                        .background(Gold.copy(alpha = 0.12f))
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "أهلاً بيك يا ${name.substringBefore(' ')} 👋",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                            Text(
                                name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!className.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Gold.copy(alpha = 0.22f))
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("🏫 $className", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFDE68A))
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                (name.firstOrNull()?.toString() ?: "؟") + (name.split(" ").getOrNull(1)?.firstOrNull()?.toString() ?: ""),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color(0xFFFDE68A),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        error?.let { msg -> item { Column(Modifier.padding(horizontal = 14.dp)) { ErrorBox(msg, onRetry = { refresh += 1 }) } } }
        if (data == null && error == null) item { LoadingBox(label = "جارٍ تحميل حسابك...") }

        if (data != null) {
            /* Wallet */
            item {
                FsCard(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    gradient = listOf(Color(0xFF101D3B), Color(0xFF2F5BD7)),
                    padding = 18.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("محفظتي · الطايو بتاعي", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(formatNumber(balance), style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.ExtraBold)
                                Spacer(Modifier.width(6.dp))
                                Text("طايو", style = MaterialTheme.typography.labelLarge, color = Color(0xFFFDE68A), modifier = Modifier.padding(bottom = 4.dp))
                            }
                        }
                        Text("🎁", fontSize = 34.sp)
                    }
                    if (transactions.isEmpty()) {
                        Text("لسه مفيش حركات على محفظتك.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                    } else {
                        transactions.take(8).forEach { tx ->
                            val amount = tx.n("amount") ?: 0.0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    (if (amount > 0) "+" else "") + formatNumber(amount),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (amount < 0) Color(0xFFFECACA) else Color(0xFFA7F3D0),
                                    fontWeight = FontWeight.Bold
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(boyKindLabel(tx.s("kind")), style = MaterialTheme.typography.labelMedium, color = Color.White)
                                    tx.sOrNull("note")?.let {
                                        Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                tx.sOrNull("created_at")?.let {
                                    Text(boyDateShort(it), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                                }
                            }
                        }
                    }
                }
            }

            /* Attendance + liturgy */
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val att = attendance.n("attendance_percent") ?: 0.0
                    val lit = attendance.n("liturgy_percent") ?: 0.0
                    FsCard(Modifier.weight(1f), padding = 14.dp) {
                        Text("نسبة الحضور", style = MaterialTheme.typography.labelSmall, color = Info)
                        Text("${formatNumber(att)}%", style = MaterialTheme.typography.headlineSmall, color = Navy, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "${attendance.i("present")} من $totalSessions جمعة",
                            style = MaterialTheme.typography.labelSmall, color = Info
                        )
                        BoyProgressBar(att, Primary)
                    }
                    FsCard(Modifier.weight(1f), padding = 14.dp) {
                        Text("نسبة القداس", style = MaterialTheme.typography.labelSmall, color = Info)
                        Text("${formatNumber(lit)}%", style = MaterialTheme.typography.headlineSmall, color = Navy, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "${attendance.i("liturgy")} من $totalSessions جمعة",
                            style = MaterialTheme.typography.labelSmall, color = Info
                        )
                        BoyProgressBar(lit, Gold)
                    }
                }
            }

            /* Quick actions */
            item {
                FsCard(Modifier.padding(horizontal = 14.dp), padding = 12.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FsButton("🕊️ اعتراف", { ctx.push(Dest.Visits) }, kind = "soft", modifier = Modifier.weight(1f))
                        FsButton("👤 بياناتي", { ctx.push(Dest.BoyAccount) }, kind = "soft", modifier = Modifier.weight(1f))
                        FsButton("✍️ ملاحظة", { noteOpen = true }, kind = "outline", modifier = Modifier.weight(1f))
                    }
                }
            }

            /* Trips */
            item {
                Column(Modifier.padding(horizontal = 14.dp)) {
                    SectionHeader("🚌 الرحلات المتاحة", if (trips.isEmpty()) null else "${trips.size}")
                }
            }
            if (trips.isEmpty()) {
                item {
                    EmptyBox("مفيش رحلات", "لسه مفيش رحلات معروضة لفصلك.", "🚌", Modifier.padding(horizontal = 14.dp))
                }
            } else {
                items(trips, key = { "trip-" + it.s("id") }) { trip ->
                    val id = trip.s("id")
                    val cost = trip.n("cost") ?: 0.0
                    val registered = trip.b("registered")
                    val canPay = trip.b("can_pay_tokens")
                    val remaining = trip.n("remaining") ?: 0.0
                    val paying = busyTrip == id
                    FsCard(Modifier.padding(horizontal = 14.dp), padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(PrimarySoft),
                                contentAlignment = Alignment.Center
                            ) { Text("🚌", fontSize = 20.sp) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(trip.s("name").ifBlank { "رحلة" }, style = MaterialTheme.typography.titleSmall, color = Navy)
                                Text(
                                    "التكلفة: ${formatNumber(cost)} طايو" +
                                        if (registered && remaining > 0) " · متبقي ${formatNumber(remaining)}" else "",
                                    style = MaterialTheme.typography.bodySmall, color = Info
                                )
                            }
                            if (registered) {
                                FsBadge("محجوز", Success, SuccessSoft)
                            } else {
                                FsButton(
                                    if (paying) "..." else if (canPay) "احجز بالطايو" else "الرصيد مش كفاية",
                                    onClick = {
                                        busyTrip = id
                                        scope.launch {
                                            val result = apiResult { ctx.api.mutate("POST", "/boy/me/trips/$id/pay-tokens", jsonObjectOf()) }
                                            busyTrip = null
                                            result.onSuccess {
                                                ctx.say("اتحجزت رحلة ${trip.s("name")} بالطايو.")
                                                refresh += 1
                                            }.onFailure { ctx.say(it.fsMessage("تعذر الحجز.")) }
                                        }
                                    },
                                    enabled = canPay && !paying,
                                    kind = if (canPay) "primary" else "outline"
                                )
                            }
                        }
                    }
                }
            }

            /* Competitions */
            item {
                Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("🏆 المسابقات")
                    ChipRow {
                        FsChip("لسه ما سمّعتهاش (${pendingTasks.size})", taskTab == "pending", { taskTab = "pending" })
                        FsChip("سمّعتها (${doneTasks.size})", taskTab == "done", { taskTab = "done" })
                    }
                }
            }
            if (shownTasks.isEmpty()) {
                item {
                    EmptyBox(
                        if (taskTab == "pending") "خلصت كل المسابقات" else "لسه ما سمّعتش حاجة",
                        if (taskTab == "pending") "مفيش مسابقات متبقية." else "أول ما تسجّل تسميعك هيظهر هنا.",
                        "🏆",
                        Modifier.padding(horizontal = 14.dp)
                    )
                }
            } else {
                items(shownTasks, key = { "task-" + it.s("id", "task_id") + "-" + it.s("date") }) { task ->
                    val reward = task.n("value") ?: 0.0
                    FsCard(Modifier.padding(horizontal = 14.dp), padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Gold.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) { Text("🏆", fontSize = 20.sp) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(task.s("task_name").ifBlank { "مسابقة" }, style = MaterialTheme.typography.titleSmall, color = Navy)
                                Text(
                                    "المكافأة: ${formatNumber(reward)} طايو" +
                                        (task.sOrNull("date")?.let { " · ${boyDateShort(it)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = Info
                                )
                            }
                            if (taskTab == "done") FsBadge("سمّعتها ✓", Success, SuccessSoft)
                            else FsBadge("${formatNumber(reward)} طايو", Orange, Orange.copy(alpha = 0.14f))
                        }
                    }
                }
            }

            /* Team standings */
            if (standings.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 14.dp)) {
                        SectionHeader("🚩 ترتيب الفرق")
                        FsCard(padding = 12.dp) {
                            standings.forEachIndexed { index, row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(26.dp).clip(CircleShape).background(if (index == 0) Gold else PrimarySoft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${index + 1}", style = MaterialTheme.typography.labelMedium, color = if (index == 0) NavyDark else Navy, fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(row.s("team_name").ifBlank { "فريق" }, style = MaterialTheme.typography.bodyMedium, color = Navy, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text("${formatNumber(row.n("total_received"))} طايو", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB45309))
                                }
                            }
                        }
                    }
                }
            }

            /* Data preview */
            item {
                Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("📋 بياناتي", "كل بياناتي") { ctx.push(Dest.BoyAccount) }
                    FsCard(padding = 14.dp) {
                        BoyInfoRow("الاسم", data.s("full_name").ifBlank { name })
                        BoyInfoRow("رقم التليفون", data.s("phone"))
                        BoyInfoRow("تاريخ الميلاد", data.sOrNull("birth_date")?.let { formatDateAr(it.take(10)) } ?: "—")
                        BoyInfoRow("العنوان", listOfNotNull(data.sOrNull("zone"), data.sOrNull("address")).joinToString(" · "))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                BoyInfoRow("ملاحظتي", data.s("note"))
                            }
                            FsButton("✍️ تعديل", { noteOpen = true }, kind = "soft")
                        }
                    }
                    Text(
                        "بياناتك للعرض فقط. لو محتاج تغيّر رقم تليفونك أو عنوانك أو عيد ميلادك، اكتبها في الملاحظة وهيتابعها معاك أمين الفصل.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Info
                    )
                }
            }
        }
    }

    if (noteOpen) {
        BoyNoteSheet(ctx, data?.s("note").orEmpty(), { noteOpen = false }) {
            noteOpen = false
            refresh += 1
        }
    }
}

/* ============================================================ boy account */

@Composable
fun BoyAccountScreen(ctx: AppCtx) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var noteOpen by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        val result = apiResult { boyOverview(ctx) }
        result.onSuccess { data = it; error = null }.onFailure { error = it.fsMessage("تعذر تحميل بياناتك.") }
    }

    val name = data?.s("full_name")?.ifBlank { null }
        ?: ctx.profile?.displayName?.ifBlank { null } ?: "ملفي"
    val className = data?.s("class_name")?.ifBlank { null }
        ?: ctx.profile?.assignments?.firstOrNull { it.roleKey == "user" }?.className
    val wallet = data?.o("wallet")
    val attendance = data?.o("attendance")

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "ملفي",
            subtitle = "بياناتي وحسابي",
            actions = {
                RoundGlyph("↻", onClick = { refresh += 1 }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f), size = 34.dp)
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            error?.let { msg -> item { ErrorBox(msg, onRetry = { refresh += 1 }) } }
            if (data == null && error == null) item { LoadingBox() }
            data?.let { info ->
                item {
                    FsCard(
                        gradient = listOf(Color(0xFF0F172A), Color(0xFF1D3266), Color(0xFF2F5BD7)),
                        padding = 18.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(name, 56.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleLarge, color = Color.White)
                                Text(
                                    listOfNotNull(className, info.sOrNull("phone")).joinToString(" · ").ifBlank { "—" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.82f)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "🎁 ${formatNumber(wallet?.n("balance"))} طايو",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFFFDE68A),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "حضور ${formatNumber(attendance?.n("attendance_percent"))}% · قداس ${formatNumber(attendance?.n("liturgy_percent"))}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
                item {
                    FsCard(padding = 16.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("📋 بياناتي", style = MaterialTheme.typography.titleMedium, color = Navy, modifier = Modifier.weight(1f))
                            FsButton("✍️ اكتب ملاحظتي", { noteOpen = true }, kind = "soft")
                        }
                        BoyInfoRow("الاسم", info.s("full_name").ifBlank { name })
                        BoyInfoRow("الفصل", info.s("class_name").ifBlank { className.orEmpty() })
                        BoyInfoRow("رقم التليفون", info.s("phone"))
                        BoyInfoRow("رقم تليفون تاني", info.s("phone_2"))
                        BoyInfoRow(
                            "تاريخ الميلاد",
                            info.sOrNull("birth_date")?.let { formatDateAr(it.take(10)) } ?: "—"
                        )
                        BoyInfoRow("المنطقة / الشارع", info.s("zone"))
                        BoyInfoRow("العنوان", info.s("address"))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(PrimarySoft)
                                .padding(12.dp)
                        ) {
                            BoyInfoRow("ملاحظتي", info.s("note"))
                        }
                    }
                }
                item {
                    Text(
                        "بياناتك للعرض فقط. لو محتاج تغيّر رقم تليفونك أو عنوانك أو عيد ميلادك، اكتبها في الملاحظة وهيتابعها معاك أمين الفصل.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Info
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }

    if (noteOpen) {
        BoyNoteSheet(ctx, data?.s("note").orEmpty(), { noteOpen = false }) {
            noteOpen = false
            refresh += 1
        }
    }
}

@Composable
private fun BoyNoteSheet(ctx: AppCtx, currentNote: String, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf(currentNote) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Sheet("ملاحظتي", onDismiss) {
        Text(
            "اكتب هنا أي تعديل عايز توصله لأمين الفصل.",
            style = MaterialTheme.typography.bodySmall,
            color = Info
        )
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Danger) }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it; error = null },
            label = { Text("ملاحظتك") },
            placeholder = { Text("رقم تليفوني الجديد: 01xxxxxxxxx\nعنواني الجديد: …\nعيد ميلادي الصح: …") },
            minLines = 5,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "الملاحظة بس هي اللي بتتعدل من حسابك. باقي البيانات (الاسم، التليفون، العنوان، تاريخ الميلاد) بتبان للقراءة فقط.",
            style = MaterialTheme.typography.labelSmall,
            color = Info
        )
        FsButton(if (busy) "جارٍ الحفظ..." else "حفظ الملاحظة", enabled = !busy, onClick = {
            busy = true
            error = null
            scope.launch {
                val result = apiResult {
                    ctx.api.mutate("PATCH", "/boy/me/profile", jsonObjectOf("note" to jStrOpt(note)))
                }
                busy = false
                result.onSuccess {
                    ctx.say("اتحفظت ملاحظتك. أمين الفصل هيراجعها.")
                    onSaved()
                }.onFailure { error = it.fsMessage("تعذر حفظ الملاحظة.") }
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}
