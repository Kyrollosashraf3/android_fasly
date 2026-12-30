package org.fasly.project

import kotlinx.coroutines.launch

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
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

/* ====================================================== home tiles grid */

private val HomeTileGradient = listOf(Color(0xFF1D3266), Color(0xFF3E6BC4))

/** Fixed-size square button: navy gradient, white title, glyph alone. */
@Composable
fun HomeTile(entry: MenuEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        spring(stiffness = 600f, dampingRatio = 0.7f),
        label = "tilePress"
    )
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(Brush.linearGradient(HomeTileGradient))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(entry.glyph, fontSize = 34.sp, color = Color.White)
        Spacer(Modifier.height(2.dp))
        Text(
            entry.title,
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(4.dp))
    }
}

/** Three-column square grid of home buttons. */
@Composable
fun PosterGrid(entries: List<MenuEntry>, onOpen: (MenuEntry) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { entry ->
                    HomeTile(entry, onClick = { onOpen(entry) }, modifier = Modifier.weight(1f))
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/* ================================================== performance widgets */

private val AR_SHORT_MONTHS = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)

private fun shortDate(iso: String?): String {
    val text = iso?.takeIf { it.length >= 10 } ?: return "—"
    val parts = text.substring(0, 10).split("-")
    val month = parts.getOrNull(1)?.toIntOrNull()?.minus(1)?.let { AR_SHORT_MONTHS.getOrNull(it) } ?: return text
    val day = parts.getOrNull(2)?.toIntOrNull() ?: return text
    return "$day ${month.take(6)}"
}

private fun rangeText(from: String?, to: String = todayIso()): String =
    "${shortDate(from)} — ${shortDate(to)}"

private fun percentText(value: Double?): String =
    if (value == null) "—" else "${formatNumber(value)}%"

private fun boysWord(count: Int): String = if (count == 1) "ولد" else "أولاد"

private fun fridaysText(count: Int): String = when (count) {
    1 -> "جمعة واحدة"
    2 -> "جمعتين"
    else -> "$count جمع"
}

private fun scopeWordFor(kind: String, isSuperAdmin: Boolean): String = when (kind) {
    "group" -> "مجموعتك"
    "class" -> "فصلك"
    "all" -> if (isSuperAdmin) "كل الفصول" else "فصولك"
    else -> ""
}

private fun coverageWordFor(kind: String, isSuperAdmin: Boolean): String = when (kind) {
    "group" -> "تغطية مجموعة الافتقاد"
    "class" -> "تغطية افتقاد الفصل"
    "all" -> if (isSuperAdmin) "تغطية الافتقاد لكل الفصول" else "تغطية الافتقاد لفصولك"
    else -> "تغطية الافتقاد"
}

@Composable
private fun PerfProgress(value: Double, modifier: Modifier = Modifier) {
    val fraction = (value / 100.0).coerceIn(0.0, 1.0).toFloat()
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(NavyLine)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(Gold)
        )
    }
}

@Composable
private fun PerfTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    accent: Color = Primary,
    progress: Double? = null
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.08f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = Navy, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Info, maxLines = 2)
        if (progress != null) {
            Spacer(Modifier.height(4.dp))
            PerfProgress(progress)
        }
        if (!sub.isNullOrBlank()) {
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                color = Info.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PerfRateRow(label: String, value: Double?, sub: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = Navy, modifier = Modifier.weight(1f))
            Text(percentText(value), style = MaterialTheme.typography.titleSmall, color = Navy)
        }
        PerfProgress(value ?: 0.0)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = Info)
    }
}

@Composable
private fun PerfSectionHead(title: String, scopeWord: String? = null, range: String? = null) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Navy, modifier = Modifier.weight(1f))
            if (!scopeWord.isNullOrBlank()) FsBadge(scopeWord, color = Primary, bg = PrimarySoft)
        }
        if (!range.isNullOrBlank()) Text(range, style = MaterialTheme.typography.labelSmall, color = Info)
    }
}

/** The same two views as the web HomeDashboard: servant sheet vs amin card. */
@Composable
private fun HomePerformanceContent(
    scope: JsonObject,
    week: JsonObject?,
    season: JsonObject?,
    isSuperAdmin: Boolean
) {
    val kind = scope.s("kind")
    val scopeWord = scopeWordFor(kind, isSuperAdmin)
    val coverageWord = coverageWordFor(kind, isSuperAdmin)
    val ownSheet = !scope.sOrNull("teacher_id").isNullOrBlank()
    val boys = scope.i("boys")
    val w = week ?: JsonObject(emptyMap())
    val s = season ?: JsonObject(emptyMap())

    if (ownSheet) {
        /* Servant view: his own Friday sheet. */
        PerfSectionHead("آخر أسبوع", scopeWord, rangeText(scope.sOrNull("week_from")))
        PerfTile(
            label = coverageWord,
            value = percentText(w.n("follow")),
            sub = if (boys > 0) "${w.i("followed_boys")} من $boys ${boysWord(boys)} اتافتقدوا الأسبوع ده" else "لا يوجد أولاد",
            accent = Primary,
            progress = w.n("follow") ?: 0.0,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PerfTile("عدد افتقادات مسجلة", formatNumber(w.n("follow_ups")), Modifier.weight(1f), accent = Teal)
            PerfTile("أولاد تم افتقادهم", formatNumber(w.n("followed_boys")), Modifier.weight(1f), accent = Success)
            PerfTile("أولاد لم يتم افتقادهم", formatNumber(w.n("pending_boys")), Modifier.weight(1f), accent = Orange)
        }

        PerfSectionHead("من بداية السنة", scopeWord, rangeText(scope.sOrNull("season_from")))
        val checks = s.i("checks")
        val tickSub: (Int) -> String = { n ->
            if (checks > 0) "$n من ${fridaysText(checks)}" else "مفيش متابعات مسجلة"
        }
        PerfRateRow("نسبة الحضور", s.n("attendance"), tickSub(s.i("present")))
        PerfRateRow("نسبة حضور القداس", s.n("liturgy"), tickSub(s.i("liturgy_present")))
        PerfRateRow("نسبة التحضير", s.n("prepare"), tickSub(s.i("prepare_present")))
        PerfRateRow("نسبة اجتماع الخدام", s.n("teachers_meeting"), tickSub(s.i("meeting_present")))
        PerfRateRow("نسبة الافتقاد", s.n("follow"), tickSub(s.i("follow_present")))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PrimarySoft)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("عدد تسجيلات الافتقاد", style = MaterialTheme.typography.labelLarge, color = Navy, modifier = Modifier.weight(1f))
            Text(formatNumber(s.n("follow_ups")), style = MaterialTheme.typography.titleMedium, color = Navy)
        }
    } else {
        /* Amin / general amin view: the boys performance card. */
        PerfSectionHead("أداء الأولاد (من بداية السنة)", scopeWord, rangeText(scope.sOrNull("season_from")))
        val seasonBoys = s.n("boys") ?: boys.toDouble()
        val absent = (seasonBoys - (s.n("avg_present") ?: 0.0)).coerceAtLeast(0.0)
        PerfTile(
            label = "نسبة حضور الأولاد",
            value = percentText(s.n("attendance")),
            sub = "متوسط ${formatNumber(s.n("avg_present"))} من ${formatNumber(seasonBoys)} ولد • غائب ${formatNumber(absent)}",
            accent = Primary,
            progress = s.n("attendance") ?: 0.0,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PerfTile(
                label = "حضور القداس",
                value = percentText(s.n("liturgy")),
                sub = "متوسط ${formatNumber(s.n("avg_liturgy"))} من ${formatNumber(seasonBoys)} ولد",
                accent = Teal,
                modifier = Modifier.weight(1f)
            )
            PerfTile("أولاد $scopeWord", formatNumber(seasonBoys), Modifier.weight(1f), accent = Purple)
            PerfTile("جمع مسجلة", formatNumber(s.n("sessions")), Modifier.weight(1f), accent = Orange)
        }

        PerfSectionHead("أداء الافتقاد", scopeWord)
        PerfTile(
            label = "نسبة تغطية الافتقاد",
            value = percentText(s.n("follow")),
            sub = "${formatNumber(s.n("followed_boys"))} من ${formatNumber(seasonBoys)} ولد تم افتقادهم",
            accent = Pink,
            progress = s.n("follow") ?: 0.0,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PerfTile(
                label = "عدد افتقادات مسجلة",
                value = formatNumber(s.n("follow_ups")),
                sub = "من بداية السنة الكنسية",
                accent = Teal,
                modifier = Modifier.weight(1f)
            )
            PerfTile(
                label = "أولاد تم افتقادهم",
                value = formatNumber(s.n("followed_boys")),
                sub = "على الأقل مرة واحدة",
                accent = Success,
                modifier = Modifier.weight(1f)
            )
            PerfTile(
                label = "أولاد لم يتم افتقادهم",
                value = formatNumber(s.n("pending_boys")),
                sub = if (s.i("pending_boys") > 0) "بحاجة إلى افتقاد" else "تم افتقاد الكل",
                accent = Orange,
                modifier = Modifier.weight(1f)
            )
        }

        PerfSectionHead("الافتقاد آخر أسبوع", scopeWord, rangeText(scope.sOrNull("week_from")))
        PerfTile(
            label = coverageWord,
            value = percentText(w.n("follow")),
            sub = if (boys > 0) "${w.i("followed_boys")} من $boys ${boysWord(boys)} اتافتقدوا الأسبوع ده" else "لا يوجد أولاد",
            accent = Primary,
            progress = w.n("follow") ?: 0.0,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PerfTile("عدد افتقادات مسجلة", formatNumber(w.n("follow_ups")), Modifier.weight(1f), accent = Teal)
            PerfTile("أولاد تم افتقادهم", formatNumber(w.n("followed_boys")), Modifier.weight(1f), accent = Success)
            PerfTile("أولاد لم يتم افتقادهم", formatNumber(w.n("pending_boys")), Modifier.weight(1f), accent = Orange)
        }
    }
}

/* ========================================================= home skeleton */

@Composable
private fun SkeletonBar(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(NavyLine))
}

@Composable
private fun HomePerformanceSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SkeletonBar(Modifier.fillMaxWidth(0.45f).height(16.dp))
        SkeletonBar(Modifier.fillMaxWidth().height(78.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { SkeletonBar(Modifier.weight(1f).height(62.dp)) }
        }
        SkeletonBar(Modifier.fillMaxWidth(0.4f).height(16.dp))
        repeat(4) { SkeletonBar(Modifier.fillMaxWidth().height(38.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { SkeletonBar(Modifier.weight(1f).height(62.dp)) }
        }
        SkeletonBar(Modifier.fillMaxWidth(0.35f).height(16.dp))
        SkeletonBar(Modifier.fillMaxWidth().height(70.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { SkeletonBar(Modifier.weight(1f).height(62.dp)) }
        }
    }
}

/* ============================================================== HOME */

@Composable
fun HomeScreen(ctx: AppCtx) {
    if (ctx.profile?.roleKey == "user") {
        BoyHomeScreen(ctx)
        return
    }
    val profile = ctx.profile
    var perf by remember { mutableStateOf<JsonObject?>(null) }
    var perfError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var tick by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }

    val roleKey = profile?.roleKey.orEmpty()
    val isSuperAdmin = roleKey == "super_admin"
    // Same as the web home: only staff outside the focused roles read the dashboard.
    val showPerf = profile != null && roleKey != "user" &&
        roleKey != "assistant" && roleKey != "inventory_assistant"

    LaunchedEffect(tick, ctx.selectedClassId, roleKey) {
        if (!showPerf) {
            loading = false
            perf = null
            return@LaunchedEffect
        }
        loading = true
        val result = apiResult { ctx.api.objOf("/dashboard/my-performance") }
        perf = result.getOrNull()
        perfError = result.exceptionOrNull()?.fsMessage()
        loading = false
    }

    val sections = menuSections(ctx)
    val perfScope = perf?.o("scope")
    val perfScopeWord = perfScope?.let { scopeWordFor(it.s("kind"), isSuperAdmin) }?.takeIf { it.isNotBlank() }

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
                                        klass.name,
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
                        // white-on-navy class chips (name only)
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
                if (showPerf) {
                    FsCard(padding = 16.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("أداء الخدمة", style = MaterialTheme.typography.titleMedium, color = Navy)
                                Text(
                                    perfScopeWord ?: "أسبوعك وحصيلة السنة",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Info
                                )
                            }
                            RoundGlyph("↻", onClick = { tick += 1 }, size = 34.dp)
                        }
                        when {
                            loading && perf == null -> HomePerformanceSkeleton()
                            perfError != null && perf == null -> ErrorBox(perfError ?: "", onRetry = { tick += 1 })
                            perf != null && perfScope != null -> HomePerformanceContent(
                                scope = perfScope,
                                week = perf?.o("week"),
                                season = perf?.o("season"),
                                isSuperAdmin = isSuperAdmin
                            )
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

                // Search inside the home buttons
                SearchField(query, { query = it }, "ابحث عن زرار...")

                // All sections (shortcut buttons are not repeated here)
                val quickDests = quick.map { it.dest }.toSet()
                val q = query.trim().lowercase()
                val visible = sections.mapNotNull { (label, entries) ->
                    val filtered = entries.filter { entry ->
                        entry.dest !in quickDests && (
                            q.isBlank() ||
                                entry.title.lowercase().contains(q) ||
                                entry.keywords.contains(q)
                            )
                    }
                    if (filtered.isEmpty()) null else label to filtered
                }
                if (visible.isEmpty() && q.isNotBlank()) {
                    EmptyBox("لا توجد نتائج", "جرّب كلمة بحث تانية.")
                }
                visible.forEach { (label, entries) ->
                    SectionHeader(label)
                    PosterGrid(entries) { entry -> ctx.push(entry.dest) }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    "نور — بيانات الخادم المباشرة، بدون حفظ محلي.",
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
    var showSettings by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    val profile = ctx.profile

    Column(Modifier.fillMaxSize()) {
        FsTopBar(
            title = "المزيد",
            subtitle = profile?.displayName?.takeIf { it.isNotBlank() } ?: "الحساب والإعدادات",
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
                FsCard(onClick = { showSettings = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(profile?.displayName ?: "؟", 42.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                profile?.displayName?.takeIf { it.isNotBlank() } ?: "حسابي",
                                style = MaterialTheme.typography.titleSmall,
                                color = Navy
                            )
                            Text(
                                "${ctx.roleLabel()} · الحساب والإعدادات",
                                style = MaterialTheme.typography.bodySmall,
                                color = Info
                            )
                        }
                        Text("‹", style = MaterialTheme.typography.headlineSmall, color = Gold)
                    }
                }
            }
            item {
                FsCard(onClick = { showPassword = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🔒", fontSize = 22.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("تغيير كلمة المرور", style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                "كلمة مرور جديدة (8 حروف على الأقل)",
                                style = MaterialTheme.typography.bodySmall,
                                color = Info
                            )
                        }
                        Text("‹", style = MaterialTheme.typography.headlineSmall, color = Gold)
                    }
                }
            }
            item {
                FsCard(onClick = {
                    val shared = shareAppFile()
                    if (!shared) ctx.say("تعذر مشاركة التطبيق.")
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("📤", fontSize = 22.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("مشاركة التطبيق", style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                "ابعت التطبيق لحد على واتساب",
                                style = MaterialTheme.typography.bodySmall,
                                color = Info
                            )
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
                        ctx.activeAssignmentId = null
                        writeDraftValue("fasly_active_assignment_id", null)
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
    if (showPassword) {
        PasswordSheet(ctx, onDismiss = { showPassword = false })
    }
}

@Composable
private fun PasswordSheet(ctx: AppCtx, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val profile = ctx.profile

    Sheet("تغيير كلمة المرور", onDismiss = onDismiss) {
        if (error != null) {
            Text(error ?: "", style = MaterialTheme.typography.bodySmall, color = Danger)
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text("كلمة المرور الجديدة") },
            supportingText = { Text("8 حروف على الأقل") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = confirm,
            onValueChange = { confirm = it; error = null },
            label = { Text("تأكيد كلمة المرور") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        FsButton(
            if (busy) "جارٍ الحفظ..." else "تحديث كلمة المرور",
            enabled = !busy,
            onClick = {
                val id = profile?.id
                when {
                    password.length < 8 -> error = "كلمة المرور 8 حروف على الأقل."
                    password != confirm -> error = "كلمتا المرور غير متطابقتين."
                    id.isNullOrBlank() -> error = "معرّف الحساب غير متاح."
                    else -> {
                        busy = true
                        error = null
                        scope.launch {
                            val result = apiResult {
                                ctx.api.mutate(
                                    "PATCH",
                                    "/auth/users/$id",
                                    jsonObjectOf("password" to jStr(password))
                                )
                            }
                            busy = false
                            result.onSuccess {
                                ctx.say("تم تحديث كلمة المرور.")
                                onDismiss()
                            }.onFailure {
                                error = it.fsMessage("تعذر تحديث كلمة المرور.")
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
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
        val assignmentOptions = profile?.assignments.orEmpty().filter { it.isActive }
        if (assignmentOptions.size > 1) {
            var switching by remember { mutableStateOf<String?>(null) }
            Text("الدور / الفصل", style = MaterialTheme.typography.labelLarge, color = Navy)
            FsCard {
                assignmentOptions.forEach { item ->
                    val selected = item.assignmentId == (ctx.activeAssignmentId ?: profile?.activeAssignment?.assignmentId)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = switching == null && !selected) {
                                switching = item.assignmentId
                                scope.launch {
                                    ctx.activeAssignmentId = item.assignmentId
                                    writeDraftValue("fasly_active_assignment_id", item.assignmentId)
                                    val result = apiResult {
                                        ctx.reloadSession()
                                        ctx.selectedClassId = item.classId?.takeIf { id -> ctx.classes.any { it.id == id } }
                                            ?: ctx.classes.firstOrNull()?.id
                                    }
                                    switching = null
                                    result.onSuccess {
                                        ctx.say("تم التبديل إلى ${item.className ?: ROLE_LABEL_FALLBACK(item.roleKey)}")
                                    }.onFailure {
                                        ctx.say(it.fsMessage("تعذر التبديل."))
                                    }
                                }
                            }
                            .padding(vertical = 10.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(ROLE_LABEL_FALLBACK(item.roleKey), style = MaterialTheme.typography.titleSmall, color = Navy)
                            Text(
                                item.className ?: "كل الفصول",
                                style = MaterialTheme.typography.bodySmall, color = Info
                            )
                        }
                        if (switching == item.assignmentId) {
                            Text("جارٍ...", style = MaterialTheme.typography.labelSmall, color = Info)
                        } else if (selected) {
                            Text("✓", style = MaterialTheme.typography.titleMedium, color = Gold)
                        }
                    }
                    if (item != assignmentOptions.last()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Info.copy(alpha = 0.12f)))
                    }
                }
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
