package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.fasly.project.api.ApiClient
import org.fasly.project.api.ApiResource
import org.fasly.project.api.ApiRoute
import org.fasly.project.api.FormValueType
import org.fasly.project.api.apiResources
import org.fasly.project.api.buildResourcePayload
import org.fasly.project.api.dashboardRoutes
import org.fasly.project.api.fieldsForResource
import org.fasly.project.api.initialFormValues
import org.fasly.project.api.secondaryRoutes
import org.fasly.project.auth.AccountProfile
import org.fasly.project.auth.AppRole
import org.fasly.project.auth.ClassOption
import org.fasly.project.auth.ROLE_LABELS
import org.fasly.project.auth.canCreateResource
import org.fasly.project.auth.canDeleteResource
import org.fasly.project.auth.canRunMutation
import org.fasly.project.auth.canRunRoute
import org.fasly.project.auth.canUpdateResource
import org.fasly.project.auth.canViewResource
import org.fasly.project.auth.canWriteAttendance
import org.fasly.project.auth.canWriteBoys
import org.fasly.project.auth.canWriteChecks
import org.fasly.project.auth.canWriteDirectory
import org.fasly.project.auth.canWriteFollowUp
import org.fasly.project.auth.canSeeChecks
import org.fasly.project.auth.primitiveContent
import org.fasly.project.auth.scopedClasses
import org.fasly.project.auth.toAccountProfile
import org.fasly.project.auth.toClassOptions
import org.fasly.project.auth.toSignupCheck

internal val Navy = Color(0xFF1E2A4A)
internal val Gold = Color(0xFFF4C430)
internal val PageBackground = Color(0xFFF6F7FB)
internal val Success = Color(0xFF2E7D5B)
internal val Danger = Color(0xFFB3261E)
internal val Info = Color(0xFF315D9B)

private sealed interface AppPage {
    data object Home : AppPage
    data object Login : AppPage
    data object Signup : AppPage
    data object Settings : AppPage
    data object Attendance : AppPage
    data object FollowUp : AppPage
    data object Checks : AppPage
    data class ResourceList(val resource: ApiResource) : AppPage
    data class ResourceEditor(val resource: ApiResource, val id: String? = null) : AppPage
    data class Action(val route: ApiRoute) : AppPage
}

@Composable
fun App(initialBaseUrl: String = "") {
    var selectedChurchId by remember { mutableStateOf<String?>(null) }
    var selectedClassId by remember { mutableStateOf<String?>(null) }
    var account by remember { mutableStateOf<AccountProfile?>(null) }
    var availableClasses by remember { mutableStateOf<List<ClassOption>?>(null) }
    var classLoadError by remember { mutableStateOf<String?>(null) }
    val api = remember(initialBaseUrl) {
        ApiClient(initialBaseUrl, churchIdProvider = { selectedChurchId })
    }
    var authenticated by remember { mutableStateOf(api.token != null) }
    var page by remember { mutableStateOf<AppPage>(if (authenticated) AppPage.Home else AppPage.Login) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var responseData by remember { mutableStateOf<JsonElement?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun reloadAccountAndClasses(): AccountProfile {
        val profile = api.request("GET", "/auth/me").data.toAccountProfile()
            ?: throw IllegalStateException("استجابة /auth/me لا تحتوي على بيانات حساب صالحة.")
        account = profile
        classLoadError = null
        availableClasses = null
        try {
            val allClasses = api.request("GET", "/classes").data.toClassOptions()
            val roleClasses = scopedClasses(profile, allClasses)
            availableClasses = roleClasses
            selectedClassId = selectedClassId
                ?.takeIf { id -> roleClasses.any { it.id == id } }
                ?: roleClasses.singleOrNull()?.id
                ?: roleClasses.firstOrNull()?.id
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            classLoadError = failure.message ?: "تعذر تحميل الفصول المصرح بها."
        }
        return profile
    }

    suspend fun loadHomeSummary() {
        val profile = account ?: return
        val endpoint = when (profile.roleKey) {
            "user", "teacher" -> "/dashboard/my-performance"
            "admin", "general_admin", "abona", "super_admin" -> "/dashboard/summary"
            else -> return
        }
        if (endpoint == "/dashboard/summary" && selectedClassId.isNullOrBlank()) {
            responseData = null
            return
        }
        val query = if (endpoint == "/dashboard/summary") {
            selectedClassId?.let { mapOf("class_id" to it) }.orEmpty()
        } else {
            emptyMap()
        }
        responseData = api.request("GET", endpoint, query).data
    }

    suspend fun fetch(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null
    ) {
        busy = true
        error = null
        notice = null
        try {
            responseData = api.request(method, path, query, body).data
            error = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "حدث خطأ أثناء الاتصال بالخادم."
            if (api.token == null) {
                authenticated = false
                account = null
                availableClasses = null
                selectedClassId = null
                page = AppPage.Login
            }
        } finally {
            busy = false
        }
    }

    fun openHome() {
        page = AppPage.Home
        responseData = null
        scope.launch {
            busy = true
            error = null
            try {
                loadHomeSummary()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "تعذر تحميل ملخص الحساب."
            } finally {
                busy = false
            }
        }
    }

    fun loadResource(resource: ApiResource) {
        val profile = account
        if (profile == null || !canViewResource(profile, resource)) {
            error = "هذا القسم غير متاح لهذا الدور."
            return
        }
        page = AppPage.ResourceList(resource)
        responseData = null
        if (resource.classFilter && selectedClassId.isNullOrBlank()) {
            error = classLoadError ?: "اختر فصلاً من الفصول المتاحة قبل تحميل هذه القائمة."
            return
        }
        val query = buildMap {
            if (resource.classFilter) {
                selectedClassId?.takeIf(String::isNotBlank)?.let { put("class_id", it) }
            }
        }
        scope.launch { fetch("GET", resource.collectionPath, query) }
    }

    LaunchedEffect(api) {
        if (api.token != null) {
            authenticated = true
            page = AppPage.Home
            try {
                reloadAccountAndClasses()
                loadHomeSummary()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "تعذر التحقق من الجلسة الحالية."
                if (api.token == null) {
                    authenticated = false
                    page = AppPage.Login
                }
            }
        }
    }

    val profile = account
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Navy,
            secondary = Gold,
            background = PageBackground,
            surface = Color.White,
            error = Danger
        )
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (authenticated) {
                        NavigationBar(containerColor = Color.White) {
                            val currentPage = page
                            val nav = buildList<Triple<String, String, AppPage>> {
                                add(Triple("الرئيسية", "⌂", AppPage.Home))
                                if (profile != null && profile.canWriteAttendance()) {
                                    add(Triple("الحضور", "✓", AppPage.Attendance))
                                }
                                if (profile != null && profile.canWriteFollowUp()) {
                                    add(Triple("الافتقاد", "♥", AppPage.FollowUp))
                                }
                                if (profile != null && profile.canSeeChecks()) {
                                    add(Triple("المتابعة", "☑", AppPage.Checks))
                                }
                                add(Triple("القائمة", "☰", AppPage.Settings))
                            }
                            nav.forEach { (label, icon, target) ->
                                NavigationBarItem(
                                    selected = currentPage == target ||
                                        (currentPage is AppPage.ResourceList && target is AppPage.ResourceList &&
                                            currentPage.resource.key == target.resource.key),
                                    onClick = {
                                        when (target) {
                                            AppPage.Home -> openHome()
                                            is AppPage.ResourceList -> loadResource(target.resource)
                                            else -> page = target
                                        }
                                    },
                                    icon = { Text(icon, color = Navy) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            ) { inset ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PageBackground)
                        .padding(inset)
                ) {
                    if (authenticated) {
                        AppHeader(
                            title = account?.displayName?.let { "فصلي · $it" } ?: "فصلي",
                            onSettings = { page = AppPage.Settings },
                            onLogout = {
                                try {
                                    api.logout()
                                    authenticated = false
                                    account = null
                                    availableClasses = null
                                    classLoadError = null
                                    selectedClassId = null
                                    responseData = null
                                    error = null
                                    notice = null
                                    page = AppPage.Login
                                } catch (failure: Exception) {
                                    error = failure.message ?: "تعذر إنهاء الجلسة الآمنة."
                                }
                            }
                        )
                    }

                    if (busy) {
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = Gold
                        )
                    }

                    error?.let { MessageBanner(it, Danger) }
                    notice?.let { MessageBanner(it, Success) }

                    when (val current = page) {
                        AppPage.Login -> LoginScreen(
                            initialBaseUrl = api.baseUrl,
                            onBaseUrlChange = { api.baseUrl = it.trim().trimEnd('/') },
                            onLogin = { phone, password ->
                                scope.launch {
                                    busy = true
                                    error = null
                                    notice = null
                                    try {
                                        api.login(phone, password)
                                        authenticated = true
                                        page = AppPage.Home
                                        reloadAccountAndClasses()
                                        loadHomeSummary()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = failure.message ?: "تعذر تسجيل الدخول."
                                        if (api.token == null) {
                                            authenticated = false
                                            account = null
                                            page = AppPage.Login
                                        }
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            onSignup = { page = AppPage.Signup }
                        )
                        AppPage.Signup -> SignupScreen(
                            api = api,
                            busy = busy,
                            onBusy = { busy = it },
                            onError = { error = it },
                            onNotice = { notice = it },
                            onBack = { page = AppPage.Login },
                            onSignupSuccess = {
                                reloadAccountAndClasses()
                                authenticated = true
                                page = AppPage.Home
                                loadHomeSummary()
                            }
                        )
                        AppPage.Settings -> SettingsScreen(
                            baseUrl = api.baseUrl,
                            churchId = selectedChurchId.orEmpty(),
                            selectedClassId = selectedClassId,
                            classes = availableClasses.orEmpty(),
                            classLoadError = classLoadError,
                            profile = profile,
                            onSave = { url, church ->
                                api.baseUrl = url.trim().trimEnd('/')
                                selectedChurchId = church.trim().ifEmpty { null }
                                notice = "تم تحديث إعدادات الاتصال لهذه الجلسة."
                                scope.launch {
                                    try {
                                        reloadAccountAndClasses()
                                    } catch (failure: Exception) {
                                        classLoadError = failure.message ?: "تعذر تحديث قائمة الفصول."
                                    }
                                }
                            },
                            onClassSelected = { id ->
                                selectedClassId = id
                                if (page == AppPage.Home) openHome()
                            },
                            onRoute = { route ->
                                if (profile != null && canRunRoute(profile, route)) {
                                    page = AppPage.Action(route)
                                    responseData = null
                                } else {
                                    error = "هذا الإجراء غير متاح لهذا الدور."
                                }
                            },
                            onResource = ::loadResource,
                            onHome = ::openHome,
                            onAttendance = { page = AppPage.Attendance },
                            onFollowUp = { page = AppPage.FollowUp },
                            onChecks = { page = AppPage.Checks },
                            response = responseData
                        )
                        AppPage.Home -> HomeScreen(
                            response = responseData,
                            selectedClassId = selectedClassId,
                            classes = availableClasses.orEmpty(),
                            classLoadError = classLoadError,
                            profile = profile,
                            onClassSelected = { id ->
                                selectedClassId = id
                                openHome()
                            },
                            onResource = ::loadResource,
                            onRoute = { route ->
                                if (profile != null && canRunRoute(profile, route)) {
                                    page = AppPage.Action(route)
                                    responseData = null
                                } else {
                                    error = "هذا الإجراء غير متاح لهذا الدور."
                                }
                            },
                            onAttendance = { page = AppPage.Attendance },
                            onFollowUp = { page = AppPage.FollowUp },
                            onChecks = { page = AppPage.Checks },
                            onReload = ::openHome,
                            onClasses = { page = AppPage.Settings }
                        )
                        AppPage.Attendance -> AttendanceScreen(
                            api = api,
                            classes = availableClasses.orEmpty(),
                            selectedClassId = selectedClassId,
                            onClassSelected = { selectedClassId = it },
                            canWrite = profile != null && profile.canWriteAttendance()
                        )
                        AppPage.FollowUp -> FollowUpScreen(
                            api = api,
                            account = profile,
                            classes = availableClasses.orEmpty(),
                            selectedClassId = selectedClassId,
                            onClassSelected = { selectedClassId = it },
                            canWrite = profile != null && profile.canWriteFollowUp()
                        )
                        AppPage.Checks -> ChecksScreen(
                            api = api,
                            classes = availableClasses.orEmpty(),
                            selectedClassId = selectedClassId,
                            onClassSelected = { selectedClassId = it },
                            canWrite = profile != null && profile.canWriteChecks()
                        )
                        is AppPage.ResourceList -> ResourceScreen(
                            resource = current.resource,
                            profile = profile,
                            selectedClassId = selectedClassId,
                            classes = availableClasses.orEmpty(),
                            classLoadError = classLoadError,
                            onClassSelected = { id ->
                                selectedClassId = id
                                loadResource(current.resource)
                            },
                            response = responseData,
                            onLoad = { date ->
                                val query = buildMap {
                                    if (current.resource.classFilter) {
                                        selectedClassId?.let { put("class_id", it) }
                                    }
                                    if (current.resource.dateFilter && date.isNotBlank()) {
                                        put("action_date", date)
                                    }
                                }
                                scope.launch { fetch("GET", current.resource.collectionPath, query) }
                            },
                            onCreate = {
                                if (profile != null && canCreateResource(profile, current.resource)) {
                                    page = AppPage.ResourceEditor(current.resource)
                                    responseData = null
                                }
                            },
                            onDetail = { id ->
                                val itemPath = current.resource.itemPath?.invoke(id)
                                if (profile != null && itemPath != null &&
                                    canViewResource(profile, current.resource)
                                ) {
                                    page = AppPage.ResourceEditor(current.resource, id)
                                    if (current.resource.supportsReadItem) {
                                        scope.launch { fetch("GET", itemPath) }
                                    } else {
                                        responseData = null
                                    }
                                }
                            },
                            onAction = { route ->
                                if (profile != null && canRunRoute(profile, route)) {
                                    page = AppPage.Action(route)
                                    responseData = null
                                } else {
                                    error = "هذا الإجراء غير متاح لهذا الدور."
                                }
                            }
                        )
                        is AppPage.ResourceEditor -> ResourceEditorScreen(
                            api = api,
                            resource = current.resource,
                            id = current.id,
                            response = responseData,
                            profile = profile,
                            classes = availableClasses.orEmpty(),
                            selectedClassId = selectedClassId,
                            churchId = selectedChurchId,
                            classLoadError = classLoadError,
                            canCreate = profile != null && canCreateResource(profile, current.resource),
                            canUpdate = profile != null && canUpdateResource(profile, current.resource),
                            canDelete = profile != null && canDeleteResource(profile, current.resource),
                            onBack = { loadResource(current.resource) },
                            onSubmit = { payload ->
                                val method = if (current.id == null) "POST" else "PATCH"
                                val path = current.id?.let { current.resource.itemPath?.invoke(it) }
                                    ?: current.resource.collectionPath
                                val permissionPath = current.id?.let {
                                    current.resource.itemPath?.invoke("{id}")
                                } ?: current.resource.collectionPath
                                scope.launch {
                                    if (profile != null &&
                                        canRunMutation(profile, ApiRoute(current.resource.title, permissionPath, method))
                                    ) {
                                        fetch(method, path, body = payload)
                                    } else {
                                        error = "لا تملك صلاحية تنفيذ هذا التعديل."
                                    }
                                    if (error == null) {
                                        notice = "تم إرسال الطلب بنجاح."
                                    }
                                }
                            },
                            onDelete = {
                                val path = current.id?.let { current.resource.itemPath?.invoke(it) }
                                if (path != null && profile != null && canDeleteResource(profile, current.resource)) {
                                    val permissionPath = current.resource.itemPath?.invoke("{id}") ?: path
                                    scope.launch {
                                        if (canRunMutation(profile, ApiRoute(current.resource.title, permissionPath, "DELETE"))) {
                                            fetch("DELETE", path)
                                        } else {
                                            error = "لا تملك صلاحية حذف هذا السجل."
                                        }
                                        if (error == null) notice = "تم إرسال طلب الحذف."
                                    }
                                }
                            }
                        )
                        is AppPage.Action -> ActionScreen(
                            route = current.route,
                            response = responseData,
                            classes = availableClasses.orEmpty(),
                            selectedClassId = selectedClassId,
                            classLoadError = classLoadError,
                            onClassSelected = { selectedClassId = it },
                            onBack = { page = AppPage.Settings },
                            onExecute = { method, path, query, payload ->
                                if (profile != null && ((method == "GET" && canRunRoute(profile, current.route)) ||
                                        (method != "GET" && canRunMutation(profile, current.route)))
                                ) {
                                    scope.launch { fetch(method, path, query, payload) }
                                } else {
                                    error = "لا تملك صلاحية تنفيذ هذا الطلب."
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppHeader(title: String, onSettings: () -> Unit, onLogout: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Navy)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onSettings) { Text("الإعدادات", color = Gold) }
        TextButton(onClick = onLogout) { Text("خروج", color = Color.White) }
    }
}

@Composable
private fun LoginScreen(
    initialBaseUrl: String,
    onBaseUrlChange: (String) -> Unit,
    onLogin: (String, String) -> Unit,
    onSignup: () -> Unit
) {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var baseUrl by remember(initialBaseUrl) { mutableStateOf(initialBaseUrl) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("أهلاً بيك في فصلي", style = MaterialTheme.typography.headlineMedium, color = Navy)
        Text(
            "إدارة الخدمة والفصول من مكان واحد",
            color = Info,
            modifier = Modifier.padding(top = 8.dp, bottom = 22.dp)
        )
        OutlinedTextField(phone, { phone = it }, label = { Text("رقم الهاتف") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            password,
            { password = it },
            label = { Text("كلمة المرور") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onLogin(phone, password) }, modifier = Modifier.fillMaxWidth()) {
            Text("تسجيل الدخول")
        }
        TextButton(onClick = onSignup, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("إنشاء حساب جديد")
        }
        Spacer(Modifier.height(28.dp))
        Text("عنوان الخادم مطلوب للاتصال بـ API", style = MaterialTheme.typography.titleSmall, color = Navy)
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; onBaseUrlChange(it) },
            label = { Text("Server URL") },
            placeholder = { Text("https://server.example") },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "يمكن تغيير عنوان الخادم عبر FASLY_API_BASE_URL أثناء البناء أو من الإعدادات.",
            style = MaterialTheme.typography.bodySmall,
            color = Info,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun SignupScreen(
    api: ApiClient,
    busy: Boolean,
    onBusy: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    onNotice: (String?) -> Unit,
    onBack: () -> Unit,
    onSignupSuccess: suspend () -> Unit
) {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var checkedPhone by remember { mutableStateOf<String?>(null) }
    var signupCheck by remember { mutableStateOf<org.fasly.project.auth.SignupCheck?>(null) }
    var accountCreated by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("إنشاء حساب", style = MaterialTheme.typography.headlineMedium, color = Navy)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it; checkedPhone = null; signupCheck = null },
            enabled = checkedPhone == null && !accountCreated,
            label = { Text("رقم الهاتف") },
            modifier = Modifier.fillMaxWidth()
        )
        signupCheck?.let { MessageBanner(it.message(), if (it.canSignup) Success else Info) }
        if (signupCheck?.canSignup == true && !accountCreated) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                password,
                { password = it },
                label = { Text("كلمة المرور") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                confirm,
                { confirm = it },
                label = { Text("تأكيد كلمة المرور") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = !busy && (accountCreated || signupCheck?.canSignup == true || checkedPhone == null),
            onClick = {
                scope.launch {
                    onBusy(true)
                    onError(null)
                    onNotice(null)
                    try {
                        when {
                            accountCreated -> onSignupSuccess()
                            checkedPhone == null -> {
                                if (phone.isBlank()) {
                                    onError("أدخل رقم الهاتف أولاً.")
                                    return@launch
                                }
                                val result = api.request(
                                    "POST",
                                    "/auth/signup/check",
                                    body = JsonObject(mapOf("phone" to JsonPrimitive(phone)))
                                ).data.toSignupCheck()
                                signupCheck = result
                                if (result.canSignup) {
                                    checkedPhone = phone
                                    onNotice(result.message())
                                } else {
                                    onError(result.message())
                                }
                            }
                            password.isBlank() -> onError("أدخل كلمة المرور.")
                            password != confirm -> onError("كلمتا المرور غير متطابقتين.")
                            else -> {
                                api.signup(checkedPhone!!, password, confirm)
                                accountCreated = true
                                onSignupSuccess()
                                onNotice("تم إنشاء الحساب وتسجيل الدخول.")
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        onError(failure.message ?: "تعذر إكمال التسجيل.")
                    } finally {
                        onBusy(false)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                when {
                    accountCreated -> "متابعة إلى التطبيق"
                    checkedPhone == null -> "التحقق من الرقم"
                    else -> "إنشاء الحساب"
                }
            )
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("رجوع") }
    }
}

@Composable
internal fun ClassSelector(
    classes: List<ClassOption>,
    selectedClassId: String?,
    classLoadError: String?,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        classLoadError?.let { MessageBanner(it, Danger) }
        if (classes.isEmpty() && classLoadError == null) {
            Text("لا توجد فصول متاحة لهذا الحساب.", color = Info)
        }
        classes.forEach { option ->
            Card(
                onClick = { onSelect(option.id) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selectedClassId == option.id,
                        onClick = { onSelect(option.id) }
                    )
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(option.name, style = MaterialTheme.typography.titleSmall, color = Navy)
                        option.academicYear?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Info) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(
    response: JsonElement?,
    selectedClassId: String?,
    classes: List<ClassOption>,
    classLoadError: String?,
    profile: AccountProfile?,
    onClassSelected: (String) -> Unit,
    onResource: (ApiResource) -> Unit,
    onRoute: (ApiRoute) -> Unit,
    onAttendance: () -> Unit,
    onFollowUp: () -> Unit,
    onChecks: () -> Unit,
    onReload: () -> Unit,
    onClasses: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("الرئيسية", style = MaterialTheme.typography.headlineSmall, color = Navy)
                profile?.displayName?.let { Text("أهلاً $it", color = Info, modifier = Modifier.padding(top = 4.dp)) }
                profile?.let {
                    val roleLabel = ROLE_LABELS[it.roleKey] ?: it.roleKey
                    Text("الدور: $roleLabel", color = Info, modifier = Modifier.padding(top = 4.dp))
                }
                Text("ملخص مباشر من الخادم", color = Info, modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    OutlinedButton(onClick = onReload) { Text("تحديث") }
                    OutlinedButton(onClick = onClasses) { Text("إعدادات الفصول") }
                }
            }
        }
        if (profile != null && (profile.canWriteAttendance() || profile.canWriteFollowUp() || profile.canSeeChecks())) {
            SectionTitle("العمل اليومي")
            if (profile.canWriteAttendance()) {
                MenuCard("الحضور", "كشف حضور يوم الجمعة — حفظ تلقائي") { onAttendance() }
            }
            if (profile.canWriteFollowUp()) {
                MenuCard("الافتقاد", "افتقاد الأولاد والخدام") { onFollowUp() }
            }
            if (profile.canSeeChecks()) {
                MenuCard("متابعة الخدام", "التقييم الأسبوعي للخدام") { onChecks() }
            }
        }
        if (classes.isNotEmpty() || classLoadError != null) {
            SectionTitle("الفصل")
            ClassSelector(classes, selectedClassId, classLoadError, onClassSelected)
        }
        response?.let { JsonCard("ملخص الخدمة", it) }
        if (profile != null) {
            SectionTitle("الوحدات")
            apiResources.filter { canViewResource(profile, it) }.forEach { resource ->
                val canManage = canCreateResource(profile, resource) || canUpdateResource(profile, resource)
                MenuCard(resource.title, if (canManage) "عرض وإدارة السجلات" else "عرض السجلات") { onResource(resource) }
            }
            SectionTitle("لوحات المتابعة")
            dashboardRoutes.filter { canRunRoute(profile, it) }.forEach { route ->
                MenuCard(route.title, route.path) { onRoute(route) }
            }
            SectionTitle("المزيد")
            secondaryRoutes.filter { canRunRoute(profile, it) }.forEach { route ->
                MenuCard(route.title, route.path) { onRoute(route) }
            }
        }
        Text(
            "يتم جلب البيانات من الخادم؛ لا تُحفظ سجلات محلية دون اتصال.",
            color = Info,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 8.dp)
        )
    }
}

@Composable
private fun ResourceScreen(
    resource: ApiResource,
    profile: AccountProfile?,
    selectedClassId: String?,
    classes: List<ClassOption>,
    classLoadError: String?,
    onClassSelected: (String) -> Unit,
    response: JsonElement?,
    onLoad: (String) -> Unit,
    onCreate: () -> Unit,
    onDetail: (String) -> Unit,
    onAction: (ApiRoute) -> Unit
) {
    var date by remember(resource.key) { mutableStateOf("") }
    var recordId by remember(resource.key) { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(resource.title, style = MaterialTheme.typography.headlineSmall, color = Navy)
        if (resource.classFilter) {
            ClassSelector(classes, selectedClassId, classLoadError, onClassSelected)
        }
        if (resource.dateFilter) {
            OutlinedTextField(
                date,
                { date = it },
                label = { Text("التاريخ (YYYY-MM-DD)") },
                placeholder = { Text(lastFridayIso()) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !resource.classFilter || !selectedClassId.isNullOrBlank(),
                onClick = { onLoad(date.trim()) }
            ) { Text("تحميل القائمة") }
            if (profile != null && canCreateResource(profile, resource)) {
                OutlinedButton(onClick = onCreate) { Text("إضافة سجل") }
            }
        }
        if (resource.itemPath != null && profile != null &&
            (resource.supportsReadItem || canUpdateResource(profile, resource))
        ) {
            OutlinedTextField(
                recordId,
                { recordId = it },
                label = { Text("معرّف السجل") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { if (recordId.isNotBlank()) onDetail(recordId.trim()) }) {
                Text(
                    when {
                        resource.supportsReadItem && canUpdateResource(profile, resource) -> "عرض التفاصيل / تعديل"
                        resource.supportsReadItem -> "عرض التفاصيل"
                        else -> "تعديل بالمعرّف"
                    }
                )
            }
        }
        if (profile != null) {
            when (resource.key) {
                "attendance" -> if (canRunMutation(profile, ApiRoute("حفظ الحضور", "/attendance/bulk", "POST"))) {
                    MenuCard("حفظ الحضور بالجملة", "POST /attendance/bulk") {
                        onAction(ApiRoute("حفظ الحضور بالجملة", "/attendance/bulk", "POST", payloadHint = "date و items[{user_assignment_id, present, liturgy, note}]"))
                    }
                }
                "teacher-checks" -> if (canRunMutation(profile, ApiRoute("حفظ متابعة الخدام", "/teacher-checks/bulk", "POST"))) {
                    MenuCard("حفظ المتابعة بالجملة", "POST /teacher-checks/bulk") {
                        onAction(ApiRoute("حفظ متابعة الخدام بالجملة", "/teacher-checks/bulk", "POST", payloadHint = "date و items[{teacher_id, attend, prepare, liturgy, follow, teachers_meeting, note}]"))
                    }
                }
                "groups" -> {
                    if (canRunMutation(profile, ApiRoute("تعيين مجموعة", "/groups/assign", "POST"))) {
                        MenuCard("تعيين مجموعة", "POST /groups/assign") {
                            onAction(ApiRoute("تعيين مجموعة", "/groups/assign", "POST", payloadHint = "teacher_id (assignment) و boy_ids (assignments)"))
                        }
                        MenuCard("إلغاء تعيين مجموعة", "POST /groups/unassign") {
                            onAction(ApiRoute("إلغاء تعيين مجموعة", "/groups/unassign", "POST", payloadHint = "boy_ids و teacher_id اختياري"))
                        }
                    }
                }
                "task-values" -> if (canRunMutation(profile, ApiRoute("تحديث القيم", "/task-values/bulk", "PATCH"))) {
                    MenuCard("تحديث القيم بالجملة", "PATCH /task-values/bulk") {
                        onAction(ApiRoute("تحديث القيم بالجملة", "/task-values/bulk", "PATCH", payloadHint = "items"))
                    }
                }
                "team-members" -> {
                    MenuCard("إضافة أعضاء بالجملة", "POST /team-members/bulk") {
                        onAction(ApiRoute("إضافة أعضاء فريق بالجملة", "/team-members/bulk", "POST", payloadHint = "team_id و assignment_ids"))
                    }
                    MenuCard("إلغاء تعيين أعضاء", "POST /team-members/unassign") {
                        onAction(ApiRoute("إلغاء تعيين أعضاء فريق", "/team-members/unassign", "POST", payloadHint = "team_id و assignment_ids"))
                    }
                }
            }
        }
        response?.let { JsonCard("استجابة الخادم", it) }
    }
}

@Composable
private fun ResourceEditorScreen(
    api: ApiClient,
    resource: ApiResource,
    id: String?,
    response: JsonElement?,
    profile: AccountProfile?,
    classes: List<ClassOption>,
    selectedClassId: String?,
    churchId: String?,
    classLoadError: String?,
    canCreate: Boolean,
    canUpdate: Boolean,
    canDelete: Boolean,
    onBack: () -> Unit,
    onSubmit: (JsonElement) -> Unit,
    onDelete: () -> Unit
) {
    val fields = remember(resource.key) { fieldsForResource(resource.key) }
    val formValues = remember(resource.key, id, response?.toString(), selectedClassId) {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            putAll(initialFormValues(fields, response))
            if (this["class_id"].isNullOrBlank() && selectedClassId != null) {
                this["class_id"] = selectedClassId
            }
            fields.filter { it.type == FormValueType.JSON }.forEach { field ->
                if (this[field.name].isNullOrBlank()) this[field.name] = "[]"
            }
        }
    }
    var payload by remember(resource.key, id, response?.toString()) {
        mutableStateOf(response?.toString() ?: "{}")
    }
    var extraJson by remember(resource.key, id) { mutableStateOf("{}") }
    var showExtraJson by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val viewOnly = id != null && !canUpdate
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (id == null) "إضافة ${resource.title}" else "سجل ${resource.title} · $id", style = MaterialTheme.typography.headlineSmall, color = Navy)
        if (fields.isEmpty()) {
            Text("استخدم JSON للحقول التي لا يتوفر لها نموذج موثق.", color = Info)
            OutlinedTextField(
                payload,
                { payload = it; localError = null },
                label = { Text("JSON") },
                minLines = 6,
                enabled = !viewOnly,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            fields.forEach { field ->
                if (field.classSelection) {
                    Text(field.label, style = MaterialTheme.typography.labelLarge, color = Navy)
                    ClassSelector(
                        classes = classes,
                        selectedClassId = formValues[field.name],
                        classLoadError = classLoadError,
                        onSelect = { formValues[field.name] = it }
                    )
                } else {
                    OutlinedTextField(
                        value = formValues[field.name].orEmpty(),
                        onValueChange = { formValues[field.name] = it; localError = null },
                        enabled = !viewOnly,
                        label = { Text(field.label + if (field.required) " *" else "") },
                        minLines = if (field.type == FormValueType.JSON) 2 else 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            TextButton(onClick = { showExtraJson = !showExtraJson }) {
                Text(if (showExtraJson) "إخفاء الحقول الإضافية" else "حقول JSON إضافية")
            }
            if (showExtraJson) {
                OutlinedTextField(
                    extraJson,
                    { extraJson = it; localError = null },
                    label = { Text("JSON إضافي (اختياري)") },
                    minLines = 4,
                    enabled = !viewOnly,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        localError?.let { MessageBanner(it, Danger) }
        if (!viewOnly && (if (id == null) canCreate else canUpdate)) {
            Button(
                onClick = {
                    try {
                        val body = if (fields.isEmpty()) {
                            Json.parseToJsonElement(payload)
                        } else {
                            buildResourcePayload(
                                fields = fields,
                                values = formValues,
                                extraJson = extraJson,
                                classes = classes,
                                churchId = churchId,
                                includeChurchId = id == null &&
                                    profile?.roleKey == "super_admin" &&
                                    resource.key in setOf("persons", "user-assignments")
                            )
                        }
                        onSubmit(body)
                    } catch (failure: Exception) {
                        localError = failure.message ?: "تعذر إعداد البيانات."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (id == null) "حفظ السجل" else "حفظ التعديلات") }
        } else if (viewOnly) {
            Text("هذا السجل للعرض فقط حسب صلاحيات الحساب.", color = Info)
        }
        if (resource.key == "persons" && id != null) {
            SectionTitle("صور الشخص")
            PersonImagesSection(api = api, personId = id, profile = profile)
        }
        if (id != null && canDelete) {
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text("حذف السجل")
            }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("رجوع للقائمة") }
        response?.let { JsonCard("استجابة الخادم", it) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("تأكيد الحذف") },
            text = { Text("سيُرسل طلب DELETE للسجل $id.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun ActionScreen(
    route: ApiRoute,
    response: JsonElement?,
    classes: List<ClassOption>,
    selectedClassId: String?,
    classLoadError: String?,
    onClassSelected: (String) -> Unit,
    onBack: () -> Unit,
    onExecute: (String, String, Map<String, String>, JsonElement?) -> Unit
) {
    val pathParameters = remember(route.path) {
        Regex("\\{([^}]+)\\}").findAll(route.path).map { it.groupValues[1] }.distinct().toList()
    }
    val pathValues = remember(route.path) {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            if ("classId" in pathParameters && !selectedClassId.isNullOrBlank()) {
                this["classId"] = selectedClassId
            }
        }
    }
    val queryValues = remember(route.path) {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            if ("limit" in route.queryFields) this["limit"] = "30"
        }
    }
    var payloadText by remember(route.path) { mutableStateOf("{}") }
    var localError by remember { mutableStateOf<String?>(null) }
    val path = remember(route.path, pathValues.toMap()) {
        pathParameters.fold(route.path) { resolved, key ->
            resolved.replace("{$key}", pathValues[key].orEmpty().trim())
        }
    }
    val hasPathPlaceholder = pathParameters.isNotEmpty()
    val needsClass = "class_id" in route.queryFields || "class_ids" in route.queryFields

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(route.title, style = MaterialTheme.typography.headlineSmall, color = Navy)
        Text("${route.method} ${route.path}", color = Info)
        pathParameters.forEach { key ->
            OutlinedTextField(
                value = pathValues[key].orEmpty(),
                onValueChange = { pathValues[key] = it },
                label = { Text("معرّف $key") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (needsClass) {
            Text("الفصل", style = MaterialTheme.typography.labelLarge, color = Navy)
            ClassSelector(classes, selectedClassId, classLoadError, onClassSelected)
        }
        route.queryFields.filterNot { it == "class_id" || it == "class_ids" }.forEach { key ->
            OutlinedTextField(
                value = queryValues[key].orEmpty(),
                onValueChange = { queryValues[key] = it },
                label = { Text(key) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (route.method != "GET") {
            route.payloadHint?.let { Text("الحقول الموثقة: $it", color = Info) }
            OutlinedTextField(
                payloadText,
                { payloadText = it; localError = null },
                label = { Text("JSON body") },
                minLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
        }
        localError?.let { MessageBanner(it, Danger) }
        Button(
            enabled = (!hasPathPlaceholder || pathParameters.all { !pathValues[it].isNullOrBlank() }) &&
                (!needsClass || !selectedClassId.isNullOrBlank()),
            onClick = {
                val query = buildMap {
                    route.query.forEach { (key, value) -> put(key, value) }
                    if (needsClass && selectedClassId != null) put("class_id", selectedClassId)
                    route.queryFields.filterNot { it == "class_id" || it == "class_ids" }
                        .forEach { key -> queryValues[key]?.takeIf(String::isNotBlank)?.let { put(key, it.trim()) } }
                }
                val body = if (route.method == "GET") null else try {
                    Json.parseToJsonElement(payloadText)
                } catch (_: SerializationException) {
                    localError = "صيغة JSON غير صحيحة."
                    null
                }
                if (route.method == "GET" || body != null) {
                    localError = null
                    onExecute(route.method, path, query, body)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("تنفيذ الطلب") }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("رجوع") }
        response?.let { JsonCard("استجابة الخادم", it) }
    }
}

@Composable
private fun SettingsScreen(
    baseUrl: String,
    churchId: String,
    selectedClassId: String?,
    classes: List<ClassOption>,
    classLoadError: String?,
    profile: AccountProfile?,
    onSave: (String, String) -> Unit,
    onClassSelected: (String) -> Unit,
    onRoute: (ApiRoute) -> Unit,
    onResource: (ApiResource) -> Unit,
    onHome: () -> Unit,
    onAttendance: () -> Unit,
    onFollowUp: () -> Unit,
    onChecks: () -> Unit,
    response: JsonElement?
) {
    var url by remember(baseUrl) { mutableStateOf(baseUrl) }
    var church by remember(churchId) { mutableStateOf(churchId) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("القائمة والإعدادات", style = MaterialTheme.typography.headlineSmall, color = Navy)
        profile?.let {
            val roleLabel = ROLE_LABELS[it.roleKey] ?: it.roleKey
            Text("الدور: $roleLabel · التعيينات: ${it.assignments.size}", color = Info)
            it.activeAssignment?.let { active ->
                val className = active.className ?: classes.firstOrNull { c -> c.id == active.classId }?.name
                Text(
                    "التعيين النشط: ${active.assignmentId}" + if (!className.isNullOrBlank()) " · $className" else "",
                    color = Info
                )
            }
        }
        OutlinedTextField(url, { url = it }, label = { Text("Server URL") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(church, { church = it }, label = { Text("معرّف الكنيسة (اختياري)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { onSave(url, church) }, modifier = Modifier.fillMaxWidth()) { Text("حفظ الإعدادات") }
        Text("يُرسل X-Church-Id ويُضاف church_id إلى طلبات GET عند تحديد الكنيسة.", color = Info)
        SectionTitle("الفصل المتاح")
        ClassSelector(classes, selectedClassId, classLoadError, onClassSelected)
        MenuCard("الرئيسية", "العودة للملخص") { onHome() }
        if (profile != null) {
            if (profile.canWriteAttendance()) MenuCard("الحضور", "كشف حضور يوم الجمعة") { onAttendance() }
            if (profile.canWriteFollowUp()) MenuCard("الافتقاد", "افتقاد الأولاد والخدام") { onFollowUp() }
            if (profile.canSeeChecks()) MenuCard("متابعة الخدام", "التقييم الأسبوعي") { onChecks() }
            SectionTitle("الوحدات")
            apiResources.filter { canViewResource(profile, it) }.forEach { resource ->
                MenuCard(resource.title, resource.collectionPath) { onResource(resource) }
            }
            SectionTitle("التقارير والخدمات")
            (dashboardRoutes + secondaryRoutes).filter { canRunRoute(profile, it) }.forEach { route ->
                MenuCard(route.title, "${route.method} ${route.path}") { onRoute(route) }
            }
        }
        response?.let { JsonCard("استجابة الخادم", it) }
    }
}

@Composable
internal fun MenuCard(title: String, subtitle: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Navy)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Info)
            }
            Text("‹", style = MaterialTheme.typography.headlineMedium, color = Gold)
        }
    }
}

@Composable
internal fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, color = Navy, modifier = Modifier.padding(top = 6.dp))
}

@Composable
internal fun MessageBanner(message: String, color: Color) {
    Surface(color = color.copy(alpha = 0.1f), modifier = Modifier.fillMaxWidth()) {
        Text(message, color = color, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    }
}

@Composable
private fun JsonCard(title: String, value: JsonElement) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Navy)
            Spacer(Modifier.height(6.dp))
            JsonContent(value)
        }
    }
}

@Composable
private fun JsonContent(value: JsonElement, depth: Int = 0) {
    if (depth >= 3) {
        Text(value.toString(), style = MaterialTheme.typography.bodySmall, color = Navy)
        return
    }
    when (value) {
        is JsonObject -> {
            value.entries.take(40).forEach { (key, child) ->
                if (child is JsonObject || child is JsonArray) {
                    Text(key, style = MaterialTheme.typography.labelLarge, color = Info, modifier = Modifier.padding(top = 5.dp))
                    JsonContent(child, depth + 1)
                } else {
                    Text("$key: ${child.toString().trim('"')}", style = MaterialTheme.typography.bodyMedium, color = Navy)
                }
            }
            if (value.size > 40) Text("…", color = Info)
        }
        is JsonArray -> {
            value.take(30).forEachIndexed { index, child ->
                Text("• ${index + 1}", style = MaterialTheme.typography.labelMedium, color = Info)
                JsonContent(child, depth + 1)
            }
            if (value.size > 30) Text("…", color = Info)
        }
        else -> Text(value.toString().trim('"'), style = MaterialTheme.typography.bodyMedium, color = Navy)
    }
}
