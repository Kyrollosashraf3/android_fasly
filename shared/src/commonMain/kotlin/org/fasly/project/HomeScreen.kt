package org.fasly.project

import kotlinx.coroutines.launch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.serialization.json.JsonObject
import org.fasly.project.auth.canBookVisit
import org.fasly.project.auth.canManageAccounts
import org.fasly.project.auth.canManageClasses
import org.fasly.project.auth.canRunPromotions
import org.fasly.project.auth.canSeeBirthdays
import org.fasly.project.auth.canSeeBoysDashboard
import org.fasly.project.auth.canSeeChecks
import org.fasly.project.auth.canSeeFollowUpPerformance
import org.fasly.project.auth.canSeeGroups
import org.fasly.project.auth.canSeeInventory
import org.fasly.project.auth.canSeeLessons
import org.fasly.project.auth.canSeeMyMissions
import org.fasly.project.auth.canSeePlan
import org.fasly.project.auth.canSeeReferences
import org.fasly.project.auth.canSeeReveal
import org.fasly.project.auth.canSeeServants
import org.fasly.project.auth.canSeeSubscription
import org.fasly.project.auth.canSeeTasks
import org.fasly.project.auth.canSeeTeachersDashboard
import org.fasly.project.auth.canSeeTeams
import org.fasly.project.auth.canSeeTokens
import org.fasly.project.auth.canSeeTrips
import org.fasly.project.auth.canSendNotifications
import org.fasly.project.auth.canWriteAttendance
import org.fasly.project.auth.canWriteFollowUp
import org.fasly.project.auth.canWriteTeams

data class MenuEntry(
    val title: String,
    val desc: String,
    val glyph: String,
    val colors: List<Color>,
    val dest: Dest,
    val keywords: String = ""
)

/** The whole app as role-filtered sections (same order as the web menu). */
fun menuSections(ctx: AppCtx): List<Pair<String, List<MenuEntry>>> {
    val p = ctx.profile ?: return emptyList()
    val role = p.roleKey
    val isBoy = role == "user"
    val sections = mutableListOf<Pair<String, List<MenuEntry>>>()

    if (isBoy) {
        sections += "حسابي" to listOf(
            MenuEntry("ملفي", "الطايو والرحلات والبيانات", "⭐", PosterGradients[3], Dest.BoyAccount, "ملفي حسابي طايو"),
            MenuEntry("الاعتراف", "احجز ميعاد اعتراف", "🕊️", PosterGradients[2], Dest.Visits, "اعتراف مواعيد"),
            MenuEntry("الفقرات", "مهامي وتوزيعات الفقرات", "📘", PosterGradients[0], Dest.Lessons, "فقرات مهامي"),
            MenuEntry("مراجع", "فولدرات وملفات الفصل", "📁", PosterGradients[1], Dest.References, "مراجع ملفات"),
            MenuEntry("الرحلات", "رحلاتي واشتراكاتي", "🚌", PosterGradients[4], Dest.Trips, "رحلات"),
            MenuEntry("المسابقات", "المسابقات والتسميع", "🏆", PosterGradients[5], Dest.Tasks, "مسابقات"),
            MenuEntry("الإشعارات", "رسائل الخدمة", "🔔", PosterGradients[6], Dest.Inbox, "إشعارات")
        )
        return sections
    }

    val focused = role == "assistant" || role == "inventory_assistant"
    val abona = role == "abona"
    val modules = mutableListOf<MenuEntry>()
    if (!focused) {
        if (p.canSeeServants()) modules += MenuEntry(if (abona) "الشعب" else "ولادي", "بيانات الأشخاص والتعيينات", "👥", PosterGradients[0], Dest.People, "شعب اولاد خدام")
        if (!abona && p.canSeeGroups()) modules += MenuEntry("مجموعة افتقاد", "توزيع الأولاد على الخدام", "🧩", PosterGradients[1], Dest.Groups, "مجموعات افتقاد")
        if (!abona && p.canSeeTeams()) modules += MenuEntry("الفرق", "فرق الفصل وأعضاؤها", "🚩", PosterGradients[2], Dest.Teams, "فرق")
        if (p.canWriteAttendance()) modules += MenuEntry("الحضور", "كشف حضور الجمعة", "🗓️", PosterGradients[5], Dest.Attendance, "حضور")
        if (p.canWriteFollowUp()) modules += MenuEntry("الافتقاد", "افتقاد الأولاد والخدام", "💙", PosterGradients[4], Dest.FollowUp, "افتقاد")
        if (p.canSeeChecks()) modules += MenuEntry("متابعة الخدام", "التقييم الأسبوعي للخدام", "📋", PosterGradients[6], Dest.Checks, "متابعة خدام")
        if (p.canWriteFollowUp()) modules += MenuEntry("خريطة الافتقاد", "مسار زيارة بيوت الأولاد", "🗺️", PosterGradients[7], Dest.VisitMap, "خريطة")
        if (p.canSeeTrips()) modules += MenuEntry(if (abona) "تحليل الرحلات" else "رحلتي", "رحلات الأولاد والخدام", "🚌", PosterGradients[3], Dest.Trips, "رحلات")
        if (p.canSeeTasks()) modules += MenuEntry(if (abona) "تحليل المسابقات" else "المسابقات", "المسابقات والتسميع", "🏆", PosterGradients[1], Dest.Tasks, "مسابقات")
        if (p.canSeeTokens()) modules += MenuEntry("الطايو", "محافظ الأولاد وترتيب الفرق", "🎁", PosterGradients[2], Dest.Tokens, "طايو توكنز")
        if (!abona && p.canSeeReveal()) modules += MenuEntry("اكشفلي", "اختيار عشوائي وملف الولد", "✨", PosterGradients[3], Dest.Reveal, "اكشفلي")
        if (!abona && p.canSeeBirthdays()) modules += MenuEntry("أعياد الميلاد", "مناسبات الشهر القادم", "🎂", PosterGradients[4], Dest.Birthdays, "اعياد الميلاد")
    } else if (focused && role == "assistant") {
        modules += MenuEntry("المواعيد والاعترافات", "حجز وإدارة مواعيد الاعتراف", "🕊️", PosterGradients[2], Dest.Visits, "اعتراف مواعيد")
    }
    if (p.canBookVisit() && !abona && !focused) modules += MenuEntry("الاعتراف", "حجز مواعيد الاعتراف", "🕊️", PosterGradients[0], Dest.Visits, "اعتراف")
    if (p.canBookVisit() && abona) modules += MenuEntry("المواعيد والاعترافات", "إدارة مواعيد الاعتراف", "🕊️", PosterGradients[0], Dest.Visits, "اعتراف")
    if (p.canSeeInventory()) modules += MenuEntry("وسائل الإيضاح", "المخزن والطلبات والعهد", "📦", PosterGradients[6], Dest.Inventory, "وسائل ايضاح مخزن")
    if (p.canSeeMyMissions() || p.canSeeLessons() || p.canSeePlan()) modules += MenuEntry("الفقرات", "خطة الفصل ومكتبة الفقرات", "📘", PosterGradients[1], Dest.Lessons, "فقرات خطة")
    if (p.canSeeReferences()) modules += MenuEntry("مراجع", "فولدرات وملفات الفصول", "📁", PosterGradients[5], Dest.References, "مراجع")
    if (p.canRunPromotions()) modules += MenuEntry("الترقية السنوية", "ترقية الأولاد وإقفال الخدام", "🎓", PosterGradients[7], Dest.Promotions, "ترقية")
    if (p.canManageClasses()) modules += MenuEntry("الفصول", "إدارة الفصول الدراسية", "🏫", PosterGradients[0], Dest.Classes, "فصول")

    if (modules.isNotEmpty()) sections += "الوحدات" to modules

    val analytics = mutableListOf<MenuEntry>()
    if (p.canSeeBoysDashboard()) analytics += MenuEntry("أداء الأولاد", "مؤشرات الحضور والمواظبة", "📊", PosterGradients[0], Dest.BoysDashboard, "اداء اولاد")
    if (p.canSeeFollowUpPerformance()) analytics += MenuEntry("أداء الافتقاد", "نسب الافتقاد وأداء الخدام", "💗", PosterGradients[4], Dest.FollowUpPerformance, "اداء افتقاد")
    if (p.canSeeTeachersDashboard()) analytics += MenuEntry("أداء الخدام", "متابعة أداء الخدام", "⭐", PosterGradients[3], Dest.TeachersDashboard, "اداء خدام")
    if (p.canSeeReveal() && abona) analytics += MenuEntry("اكشفلي", "اختيار عشوائي وملف الولد", "✨", PosterGradients[3], Dest.Reveal, "اكشفلي")
    if (analytics.isNotEmpty()) sections += "تحليل" to analytics

    val other = mutableListOf<MenuEntry>()
    if (p.canSeeServants()) other += MenuEntry("الإشعارات", "الوارد وإرسال إشعار", "🔔", PosterGradients[6], Dest.Inbox, "اشعارات")
    if (p.canSendNotifications()) other += MenuEntry("إرسال إشعار", "رسالة للخدام", "📣", PosterGradients[2], Dest.Notifications, "ارسال اشعار")
    if (p.canSeeSubscription()) other += MenuEntry(
        if (role == "super_admin") "الباقات والاشتراكات" else "الاشتراك",
        "باقة الكنيسة ومزاياها", "💳", PosterGradients[2], Dest.Subscription, "اشتراك باقات"
    )
    if (role == "super_admin") other += MenuEntry("إدارة الكنائس", "الكنائس المسجلة", "⛪", PosterGradients[0], Dest.Churches, "كنائس")
    if (p.canManageAccounts()) other += MenuEntry("الحساب والإعدادات", "بياناتي والمستخدمون", "⚙️", PosterGradients[5], Dest.Profile, "حساب اعدادات")
    if (other.isNotEmpty()) sections += "أقسام أخرى" to other

    return sections
}

/** Two-column poster grid. */
@Composable
fun PosterGrid(entries: List<MenuEntry>, onOpen: (MenuEntry) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { entry ->
                    PosterCard(
                        title = entry.title,
                        subtitle = entry.desc,
                        glyph = entry.glyph,
                        colors = entry.colors,
                        onClick = { onOpen(entry) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/* ============================================================== HOME */

@Composable
fun HomeScreen(ctx: AppCtx) {
    val profile = ctx.profile
    var perf by remember { mutableStateOf<JsonObject?>(null) }
    var perfError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(tick, ctx.selectedClassId, profile?.roleKey) {
        if (profile == null) return@LaunchedEffect
        loading = true
        val result = apiResult { ctx.api.objOf("/dashboard/my-performance") }
        perf = result.getOrNull()
        perfError = result.exceptionOrNull()?.fsMessage()
        loading = false
    }

    val sections = menuSections(ctx)
    val scope = perf?.o("scope")
    val season = perf?.o("season")
    val week = perf?.o("week")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            // Hero header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(NavyDark, Navy, NavySoft)))
            ) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(170.dp).clip(CircleShape)
                        .background(Gold.copy(alpha = 0.10f))
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "أهلاً ${profile?.displayName?.takeIf { it.isNotBlank() } ?: "بيك"} 👋",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                FsBadge(ctx.roleLabel(), color = NavyDark, bg = Gold)
                                ctx.selectedClass?.let { klass ->
                                    FsBadge(
                                        klass.name + (klass.academicYear?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                        color = Color.White,
                                        bg = Color.White.copy(alpha = 0.16f)
                                    )
                                }
                            }
                        }
                        RoundGlyph(
                            "🔔", onClick = { ctx.push(Dest.Inbox) },
                            tint = Color.White, bg = Color.White.copy(alpha = 0.14f)
                        )
                        Spacer(Modifier.width(8.dp))
                        RoundGlyph(
                            "⚙", onClick = { ctx.resetTo(Dest.More) },
                            tint = Color.White, bg = Color.White.copy(alpha = 0.14f)
                        )
                    }
                    if (ctx.classes.size > 1) {
                        // white-on-navy class chips
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ctx.classes.forEach { option ->
                                val active = option.id == ctx.selectedClassId
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (active) Gold else Color.White.copy(alpha = 0.12f))
                                        .clickable { ctx.selectedClassId = option.id }
                                        .padding(horizontal = 13.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        option.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (active) NavyDark else Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Weekly performance card
                FsCard(padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("أداء الخدمة", style = MaterialTheme.typography.titleMedium, color = Navy)
                            Text(
                                scope?.sOrNull("kind")?.let {
                                    when (it) {
                                        "class" -> "نطاقك: الفصل"
                                        "stage" -> "نطاقك: المرحلة"
                                        "church" -> "نطاقك: الكنيسة"
                                        else -> "أسبوعك وحصيلة السنة"
                                    }
                                } ?: "أسبوعك وحصيلة السنة",
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                        }
                        RoundGlyph("↻", onClick = { tick += 1 }, size = 34.dp)
                    }
                    when {
                        loading && perf == null -> LoadingBox(Modifier.padding(8.dp), "جاري تحميل الأداء...")
                        perfError != null && perf == null -> ErrorBox(perfError ?: "", onRetry = { tick += 1 })
                        season != null -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile(
                                    "حضور الأولاد", "${formatNumber(season.n("attendance"))}%", "📅", Primary,
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    "حضور القداس", "${formatNumber(season.n("liturgy"))}%", "⛪", Teal,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile(
                                    "تغطية الافتقاد", "${formatNumber(season.n("follow"))}%", "💙", Purple,
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    "جمع مسجلة", formatNumber(season.i("sessions")), "🗂️", Orange,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            week?.let { w ->
                                Text(
                                    "آخر أسبوع: حضور ${formatNumber(w.n("attendance") ?: w.n("present"))}% · افتقاد ${formatNumber(w.n("follow"))}%",
                                    style = MaterialTheme.typography.labelMedium, color = Info
                                )
                            }
                        }
                    }
                }

                // Today's shortcuts
                val quick = mutableListOf<MenuEntry>()
                val p = ctx.profile
                if (p != null) {
                    if (p.canWriteAttendance()) quick += MenuEntry("تسجيل الحضور", "كشف الجمعة", "✓", PosterGradients[0], Dest.Attendance)
                    if (p.canWriteFollowUp()) quick += MenuEntry("تسجيل افتقاد", "الأولاد والخدام", "♥", PosterGradients[4], Dest.FollowUp)
                    if (p.canSeeChecks()) quick += MenuEntry("متابعة الخدام", "شيت الأسبوع", "☑", PosterGradients[6], Dest.Checks)
                    if (p.canSeeReveal() && p.roleKey != "user") quick += MenuEntry("اكشفلي", "اختيار عشوائي", "✨", PosterGradients[3], Dest.Reveal)
                }
                if (quick.isNotEmpty()) {
                    SectionHeader("اختصارات سريعة")
                    PosterGrid(quick) { entry -> ctx.push(entry.dest) }
                }

                // All sections
                sections.forEach { (label, entries) ->
                    SectionHeader(label, action = "الكل", onAction = { ctx.resetTo(Dest.More) })
                    PosterGrid(entries) { entry -> ctx.push(entry.dest) }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    "فصلي — بيانات الخادم المباشرة، بدون حفظ محلي.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Info,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                )
            }
        }
    }
}

/* ============================================================== MORE */

@Composable
fun MoreScreen(ctx: AppCtx) {
    var query by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    val profile = ctx.profile
    val q = query.trim().lowercase()

    val sections = menuSections(ctx).map { (label, entries) ->
        label to entries.filter {
            q.isBlank() || it.title.lowercase().contains(q) || it.desc.lowercase().contains(q) || it.keywords.contains(q)
        }
    }.filter { it.second.isNotEmpty() }

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "القائمة",
            subtitle = profile?.displayName?.takeIf { it.isNotBlank() } ?: "كل أقسام فصلي",
            actions = {
                RoundGlyph("⚙", onClick = { showSettings = true }, tint = Color.White, bg = Color.White.copy(alpha = 0.14f))
            }
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SearchField(query, { query = it }, "ابحث عن قسم...")
            }
            item {
                ClassChips(ctx, allowAll = false)
            }
            if (sections.isEmpty()) {
                item { EmptyBox("لا توجد نتائج", "جرّب كلمة بحث تانية.") }
            }
            sections.forEach { (label, entries) ->
                item { SectionHeader(label) }
                item { PosterGrid(entries) { entry -> ctx.push(entry.dest) } }
            }
            item {
                FsCard(onClick = { showSettings = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(profile?.displayName ?: "؟", 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(profile?.displayName?.takeIf { it.isNotBlank() } ?: "حسابي", style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text("${ctx.roleLabel()} · الإعدادات والحساب", style = MaterialTheme.typography.bodySmall, color = Info)
                        }
                        Text("‹", style = MaterialTheme.typography.headlineSmall, color = Gold)
                    }
                }
            }
            item {
                FsButton(
                    "تسجيل الخروج",
                    onClick = {
                        ctx.api.logout()
                        ctx.profile = null
                        ctx.classes = emptyList()
                        ctx.selectedClassId = null
                        ctx.resetTo(Dest.Home)
                        ctx.onLogout()
                    },
                    kind = "danger",
                    glyph = "⏻",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showSettings) {
        SettingsSheet(ctx, onDismiss = { showSettings = false })
    }
}

@Composable
private fun SettingsSheet(ctx: AppCtx, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf(ctx.api.baseUrl) }
    var church by remember { mutableStateOf(ctx.churchId.orEmpty()) }
    val profile = ctx.profile
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Sheet("الحساب والإعدادات", onDismiss = onDismiss) {
        FsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(profile?.displayName ?: "؟", 48.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(profile?.displayName?.takeIf { it.isNotBlank() } ?: "—", style = MaterialTheme.typography.titleMedium, color = Navy)
                    Text("${ctx.roleLabel()} · ${profile?.phone.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = Info)
                }
            }
            profile?.assignments?.takeIf { it.isNotEmpty() }?.let { list ->
                Text(
                    "التعيينات: " + list.take(3).joinToString(" · ") { a ->
                        (a.className ?: ROLE_LABEL_FALLBACK(a.roleKey))
                    },
                    style = MaterialTheme.typography.labelSmall, color = Info, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text("الفصل الحالي", style = MaterialTheme.typography.labelLarge, color = Navy)
        ClassSelector(ctx.classes, ctx.selectedClassId, ctx.classError) { id -> ctx.selectedClassId = id }
        OutlinedTextField(
            value = url, onValueChange = { url = it },
            label = { Text("عنوان الخادم") }, singleLine = true,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = church, onValueChange = { church = it },
            label = { Text("معرّف الكنيسة (لسوبر أدمن)") }, singleLine = true,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
        )
        FsButton(
            "حفظ وتحديث",
            onClick = {
                ctx.api.baseUrl = url.trim().trimEnd('/')
                ctx.churchId = church.trim().ifEmpty { null }
                scope.launch {
                    val result = apiResult { ctx.reloadSession() }
                    result.onSuccess { ctx.say("تم تحديث الإعدادات."); onDismiss() }
                        .onFailure { ctx.say(it.fsMessage("تعذر التحديث.")) }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun ROLE_LABEL_FALLBACK(key: String): String = org.fasly.project.auth.ROLE_LABELS[key] ?: key
