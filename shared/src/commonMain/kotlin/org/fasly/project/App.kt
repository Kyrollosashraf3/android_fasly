package org.fasly.project

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fasly.project.api.ApiClient
import org.fasly.project.auth.ROLE_LABELS
import org.fasly.project.auth.toAccountProfile
import org.fasly.project.auth.toClassOptions
import org.fasly.project.auth.toSignupCheck
import org.fasly.project.generated.resources.Res
import org.fasly.project.generated.resources.logo
import org.jetbrains.compose.resources.painterResource

private const val ACTIVE_ASSIGNMENT_KEY = "fasly_active_assignment_id"

@Composable
fun App(initialBaseUrl: String = "") {
    val scope = rememberCoroutineScope()
    val ctxRef = remember { arrayOfNulls<AppCtx>(1) }
    val api = remember(initialBaseUrl) {
        ApiClient(
            initialBaseUrl,
            churchIdProvider = { ctxRef[0]?.churchId },
            assignmentIdProvider = { ctxRef[0]?.activeAssignmentId }
        )
    }
    val ctx = remember(api) { AppCtx(api) }
    ctxRef[0] = ctx

    var checkingSession by remember { mutableStateOf(api.token != null) }
    var authenticated by remember { mutableStateOf(api.token != null) }
    var authError by remember { mutableStateOf<String?>(null) }

    suspend fun afterAuth() {
        ctx.reloadSession()
        authenticated = true
        ctx.resetTo(Dest.Home)
        authError = null
    }

    ctx.onLogout = {
        authenticated = false
        authError = null
        ctx.activeAssignmentId = null
        writeDraftValue(ACTIVE_ASSIGNMENT_KEY, null)
    }

    ctx.reloadSession = {
        val me = api.request("GET", "/auth/me").data.toAccountProfile()
            ?: throw IllegalStateException("استجابة الحساب غير صالحة.")
        val wantedId = ctx.activeAssignmentId ?: readDraftValue(ACTIVE_ASSIGNMENT_KEY)
        val chosen = me.assignments.firstOrNull { it.assignmentId == wantedId }
            ?: me.assignments.firstOrNull { it.isActive }
            ?: me.assignments.firstOrNull()
        ctx.activeAssignmentId = chosen?.assignmentId
        writeDraftValue(ACTIVE_ASSIGNMENT_KEY, chosen?.assignmentId)
        val activeProfile = me.withActiveAssignment(chosen?.assignmentId).copy(activeAssignmentId = chosen?.assignmentId)
        ctx.profile = activeProfile
        ctx.classError = null
        try {
            val all = api.request("GET", "/classes").data.toClassOptions()
            val scoped = org.fasly.project.auth.scopedClasses(activeProfile, all)
            ctx.classes = scoped
            if (ctx.selectedClassId == null || scoped.none { it.id == ctx.selectedClassId }) {
                ctx.selectedClassId = scoped.singleOrNull()?.id ?: scoped.firstOrNull()?.id
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ctx.classError = failure.fsMessage("تعذر تحميل الفصول.")
        }
    }

    LaunchedEffect(api) {
        if (api.token != null) {
            checkingSession = true
            val result = apiResult { afterAuth() }
            if (result.isFailure) {
                val message = result.exceptionOrNull()?.fsMessage("تعذر التحقق من الجلسة.") ?: ""
                if (api.token == null) {
                    authenticated = false
                    authError = message
                } else {
                    authenticated = true
                    ctx.say(message)
                }
            }
            checkingSession = false
        }
    }

    // Toast auto-dismiss
    LaunchedEffect(ctx.toast) {
        val shown = ctx.toast ?: return@LaunchedEffect
        delay(2600)
        if (ctx.toast == shown) ctx.toast = null
    }

    FaslyTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(Modifier.fillMaxSize().background(PageBackground)) {
                if (checkingSession) {
                    SplashScreen()
                } else if (!authenticated) {
                    AuthScreen(
                        api = api,
                        busyMessage = authError,
                        onError = { authError = it },
                        onAuthed = {
                            scope.launch {
                                val result = apiResult { afterAuth() }
                                if (result.isFailure) {
                                    authError = result.exceptionOrNull()?.fsMessage("تعذر تحميل الحساب.")
                                    if (api.token == null) authenticated = false
                                }
                            }
                        }
                    )
                } else {
                    HandleBack(enabled = ctx.stack.size > 1 || ctx.current != Dest.Home) {
                        if (ctx.stack.size > 1) ctx.pop() else ctx.resetTo(Dest.Home)
                    }
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            AnimatedSwitch(
                                target = ctx.current,
                                modifier = Modifier.fillMaxSize()
                            ) { dest -> ScreenFor(ctx, dest) }
                        }
                        if (ctx.isRoot) {
                            FsBottomBar(ctx)
                        }
                    }
                }

                // Toast pill
                AnimatedVisibility(
                    visible = ctx.toast != null,
                    enter = fadeIn(tween(150)) + slideInHorizontally(tween(200)) { it / 4 },
                    exit = fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { it / 4 },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .shadow(10.dp, RoundedCornerShape(50))
                            .clip(RoundedCornerShape(50))
                            .background(NavyDark)
                            .padding(horizontal = 18.dp, vertical = 11.dp)
                    ) {
                        Text(ctx.toast.orEmpty(), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/* ============================================================== splash */

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(NavyDark, Navy, NavySoft))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(
                painter = painterResource(Res.drawable.logo),
                contentDescription = "فصلي",
                modifier = Modifier.size(84.dp).clip(RoundedCornerShape(26.dp))
            )
            Text("فصلي", color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Text("جاري تجهيز الخدمة...", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/* ================================================================ auth */

@Composable
private fun AuthScreen(
    api: ApiClient,
    busyMessage: String?,
    onError: (String?) -> Unit,
    onAuthed: () -> Unit
) {
    var mode by remember { mutableStateOf("login") } // login | signup
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var signupCheck by remember { mutableStateOf<org.fasly.project.auth.SignupCheck?>(null) }
    var checkedPhone by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showServer by remember { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf(api.baseUrl) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(NavyDark, Navy, Color(0xFF2A3F73))))
    ) {
        Box(
            Modifier.align(Alignment.TopStart).padding(top = 40.dp, start = 0.dp)
                .size(180.dp).clip(CircleShape).background(Gold.copy(alpha = 0.08f))
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 30.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(26.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Image(
                    painter = painterResource(Res.drawable.logo),
                    contentDescription = "فصلي",
                    modifier = Modifier.size(78.dp).clip(RoundedCornerShape(24.dp))
                )
                Spacer(Modifier.height(12.dp))
                Text("فصلي", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                Text(
                    "إدارة مدارس الأحد في مكان واحد",
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Spacer(Modifier.height(8.dp))

            FsCard(padding = 18.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FsChip("تسجيل الدخول", mode == "login", {
                        mode = "login"; localError = null; onError(null)
                    }, glyph = "→")
                    FsChip("تفعيل حساب", mode == "signup", {
                        mode = "signup"; localError = null; onError(null)
                    }, glyph = "✨")
                }

                if (mode == "login") {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it; localError = null },
                        label = { Text("رقم الهاتف") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; localError = null },
                        label = { Text("كلمة المرور") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it; localError = null; signupCheck = null; checkedPhone = null },
                        enabled = checkedPhone == null,
                        label = { Text("رقم الهاتف المسجل في الخدمة") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    signupCheck?.let { check ->
                        MessageBanner(check.message(), if (check.canSignup) Success else Info)
                    }
                    if (signupCheck?.canSignup == true) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; localError = null },
                            label = { Text("كلمة المرور الجديدة") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = confirm,
                            onValueChange = { confirm = it; localError = null },
                            label = { Text("تأكيد كلمة المرور") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                val message = localError ?: busyMessage
                if (!message.isNullOrBlank()) MessageBanner(message, Danger)

                FsButton(
                    text = when {
                        busy -> "لحظة..."
                        mode == "login" -> "دخول"
                        signupCheck?.canSignup != true -> "التحقق من الرقم"
                        else -> "إنشاء الحساب"
                    },
                    glyph = if (mode == "login") "→" else "✨",
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            localError = null
                            onError(null)
                            val result = apiResult {
                                if (mode == "login") {
                                    if (phone.isBlank() || password.isBlank()) throw IllegalStateException("أدخل رقم الهاتف وكلمة المرور.")
                                    api.login(phone.trim(), password)
                                } else if (signupCheck?.canSignup != true) {
                                    if (phone.isBlank()) throw IllegalStateException("أدخل رقم الهاتف أولاً.")
                                    val check = api.request(
                                        "POST", "/auth/signup/check",
                                        body = jsonObjectOf("phone" to jStr(phone.trim()))
                                    ).data.toSignupCheck()
                                    signupCheck = check
                                    if (check.canSignup) checkedPhone = phone.trim()
                                    else throw IllegalStateException(check.message())
                                } else {
                                    if (password.isBlank()) throw IllegalStateException("أدخل كلمة المرور.")
                                    if (password != confirm) throw IllegalStateException("كلمتا المرور غير متطابقتين.")
                                    api.signup(checkedPhone ?: phone.trim(), password, confirm)
                                }
                            }
                            busy = false
                            if (result.isSuccess) {
                                onAuthed()
                            } else {
                                localError = result.exceptionOrNull()?.fsMessage("تعذر إكمال الطلب.")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable { showServer = !showServer },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⚙️", fontSize = 13.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (showServer) "إخفاء إعدادات الخادم" else "عنوان الخادم",
                        style = MaterialTheme.typography.labelMedium, color = Info
                    )
                }
                if (showServer) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it; api.baseUrl = it.trim().trimEnd('/') },
                        label = { Text("Server URL") },
                        placeholder = { Text("https://server.example") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "العنوان الافتراضي مضبوط أثناء البناء، وتقدر تغيّره من هنا أو من الإعدادات.",
                        style = MaterialTheme.typography.labelSmall, color = Info
                    )
                }
            }
            Text(
                "فصلي — متابعة الحضور والافتقاد والخدام والطايو في مكان واحد.",
                color = Color.White.copy(alpha = 0.55f),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/* =========================================================== bottom bar */

@Composable
private fun FsBottomBar(ctx: AppCtx) {
    val tabs = ctx.tabs()
    val currentRoot = ctx.stack.firstOrNull()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(Color.White)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (label, dest) ->
            val selected = currentRoot == dest
            val glyph = when (dest) {
                Dest.Home -> "⌂"
                Dest.Attendance -> "✓"
                Dest.FollowUp -> "♥"
                Dest.Checks -> "☑"
                Dest.Boys -> "👥"
                Dest.More -> "☰"
                Dest.BoyAccount -> "⭐"
                else -> "•"
            }
            val alpha by animateFloatAsState(if (selected) 1f else 0.62f, tween(200), label = "tab")
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) PrimarySoft else Color.Transparent)
                    .clickable {
                        if (dest == Dest.Boys && ctx.profile?.roleKey != "user") {
                            // Boys tab opens the class boys list when a class exists.
                            ctx.resetTo(Dest.Home)
                            ctx.push(Dest.Boys)
                        } else {
                            ctx.resetTo(dest)
                        }
                    }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(glyph, fontSize = 18.sp, color = if (selected) Navy else Info)
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Navy else Info,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer { this.alpha = alpha }
                )
            }
        }
    }
}

/* =========================================================== dispatch */

@Composable
private fun ScreenFor(ctx: AppCtx, dest: Dest) {
    when (dest) {
        Dest.Home -> HomeScreen(ctx)
        Dest.More -> MoreScreen(ctx)
        Dest.Attendance -> AttendancePage(ctx)
        Dest.FollowUp -> FollowUpPage(ctx)
        Dest.Checks -> ChecksPage(ctx)
        Dest.People -> PeopleScreen(ctx)
        is Dest.Person -> PersonScreen(ctx, dest.personId, dest.assignmentId)
        Dest.Classes -> ClassesScreen(ctx)
        Dest.Churches -> ChurchesScreen(ctx)
        Dest.Profile -> ProfileScreen(ctx)
        Dest.Boys -> BoysListScreen(ctx)
        is Dest.BoyProfile -> BoyProfileScreen(ctx, dest.assignmentId, dest.fullName)
        Dest.Reveal -> RevealScreen(ctx)
        Dest.Groups -> GroupsScreen(ctx)
        Dest.Teams -> TeamsScreen(ctx)
        is Dest.TeamDetail -> TeamDetailScreen(ctx, dest.teamId, dest.teamName)
        Dest.Tasks -> TasksScreen(ctx)
        is Dest.TaskDetail -> TaskDetailScreen(ctx, dest.taskId, dest.taskTitle)
        Dest.Trips -> TripsScreen(ctx)
        is Dest.TripDetail -> TripDetailScreen(ctx, dest.tripId, dest.tripTitle, dest.kind)
        Dest.Birthdays -> BirthdaysScreen(ctx)
        Dest.Tokens -> TokensScreen(ctx)
        Dest.Promotions -> PromotionsScreen(ctx)
        Dest.Visits -> VisitsScreen(ctx)
        Dest.Inventory -> InventoryScreen(ctx)
        Dest.Lessons -> LessonsScreen(ctx)
        Dest.References -> ReferencesScreen(ctx)
        Dest.Subscription -> SubscriptionScreen(ctx)
        Dest.Notifications -> NotificationsScreen(ctx)
        Dest.Inbox -> InboxScreen(ctx)
        Dest.BoysDashboard -> BoysDashboardScreen(ctx)
        Dest.TeachersDashboard -> TeachersDashboardScreen(ctx)
        Dest.FollowUpPerformance -> FollowUpPerformanceScreen(ctx)
        Dest.TodayCheck -> TodayCheckScreen(ctx)
        Dest.BoyAccount -> BoyAccountScreen(ctx)
        Dest.VisitMap -> VisitMapScreen(ctx)
    }
}

/* ================================================== shared class picker */

/** Horizontal class chips used at the top of class-scoped screens. */
@Composable
fun ClassChips(ctx: AppCtx, modifier: Modifier = Modifier, allowAll: Boolean = false) {
    if (ctx.classes.size <= 1 && !allowAll) return
    ChipRow {
        if (allowAll) {
            FsChip("كل الفصول", ctx.selectedClassId == null, { ctx.selectedClassId = null })
        }
        ctx.classes.forEach { option ->
            FsChip(option.name, ctx.selectedClassId == option.id, { ctx.selectedClassId = option.id })
        }
    }
    ctx.classError?.let { MessageBanner(it, Danger) }
}

/** Role label of the signed-in account. */
fun AppCtx.roleLabel(): String = profile?.let { ROLE_LABELS[it.roleKey] ?: it.roleKey } ?: ""
