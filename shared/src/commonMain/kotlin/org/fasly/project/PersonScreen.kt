package org.fasly.project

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.fasly.project.auth.ROLE_LABELS
import org.fasly.project.auth.canWriteBoys
import org.fasly.project.auth.canWriteDirectory
import org.fasly.project.data.SEED_ROLE_NAMES
import org.fasly.project.data.canonicalRole

private val FATHERS = listOf(
    "ابونا كيرلس روماني",
    "ابونا ارسانيوس عزت",
    "ابونا فام عبدالمسيح"
)

private val PERSON_SKILLS = listOf(
    "تمثيل",
    "رسم",
    "تلوين",
    "عزف",
    "ديكور",
    "برمجة",
    "تصميم جرافيك",
    "اكسيل",
    "كمبيوتر",
    "تأليف",
    "أخرى"
)

private data class AssignRole(
    val key: String,
    val label: String,
    val roleId: Long,
    val needsClass: Boolean,
    val superOnly: Boolean = false
)

private val ASSIGNABLE_ROLES = listOf(
    AssignRole("user", "ولد", 1L, true),
    AssignRole("teacher", "خادم", 2L, true),
    AssignRole("admin", "أمين فصل", 3L, true),
    AssignRole("general_admin", "أمين مرحلة", 4L, true),
    AssignRole("assistant", "سكرتيرة", 7L, false),
    AssignRole("inventory_assistant", "خادم وسائل الإيضاح", 8L, false),
    AssignRole("abona", "أبونا", 5L, false, superOnly = true)
)

/* ============================================================ person form */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonScreen(ctx: AppCtx, personId: String?, assignmentId: String? = null) {
    val scope = rememberCoroutineScope()
    val isNew = personId == null
    val canSave = ctx.profile?.canWriteBoys() == true
    val canManage = ctx.profile?.canWriteDirectory() == true
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var phone2 by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("m") }
    var birthDate by remember { mutableStateOf("") }
    var zone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var fatherName by remember { mutableStateOf("") }
    var nationalId by remember { mutableStateOf("") }
    var skills by remember { mutableStateOf<Set<String>>(emptySet()) }
    var customSkill by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf("") }
    var lng by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var issueFlag by remember { mutableStateOf(false) }
    var role by remember { mutableStateOf("user") }
    var classId by remember { mutableStateOf(ctx.selectedClassId) }
    var loading by remember { mutableStateOf(!isNew) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var assignments by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var tick by remember { mutableStateOf(0) }
    var imagesRefresh by remember { mutableStateOf(0) }
    var showBirthPicker by remember { mutableStateOf(false) }
    var showFaceDialog by remember { mutableStateOf(false) }
    var showLocDialog by remember { mutableStateOf(false) }
    var showAssignDialog by remember { mutableStateOf(false) }
    var newRole by remember { mutableStateOf("user") }
    var newClassId by remember { mutableStateOf(ctx.selectedClassId ?: ctx.classes.firstOrNull()?.id.orEmpty()) }
    var assignBusy by remember { mutableStateOf(false) }

    val fetchLocation = rememberLocationFetcher { la, ln ->
        if (la == null || ln == null) {
            ctx.say("تعذر تحديد الموقع. تأكد من إذن الموقع.")
        } else {
            lat = la.toString()
            lng = ln.toString()
            ctx.say("تم تسجيل اللوكيشن. اضغط حفظ البيانات.")
        }
    }

    val pickImage = rememberImagePicker { picked ->
        val id = personId ?: return@rememberImagePicker
        if (picked.isEmpty()) return@rememberImagePicker
        scope.launch {
            busy = true
            try {
                ctx.api.uploadFiles(path = "/persons/$id/images", files = picked)
                ctx.say(if (picked.size > 1) "تم رفع ${picked.size} صور." else "تم رفع الصورة.")
                imagesRefresh += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ctx.say(failure.fsMessage("تعذر رفع الصورة."))
            } finally {
                busy = false
            }
        }
    }

    val pickFacePhoto = rememberImagePicker { picked ->
        val id = personId ?: return@rememberImagePicker
        val file = picked.firstOrNull() ?: return@rememberImagePicker
        scope.launch {
            busy = true
            try {
                ctx.api.uploadField("/face/persons/$id", "file", file)
                ctx.say("تم تسجيل بصمة الوجه.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ctx.say(failure.fsMessage("تعذر تسجيل بصمة الوجه."))
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(personId, tick) {
        val id = personId
        if (id == null) {
            loading = false
            return@LaunchedEffect
        }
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
            gender = when (val raw = person?.s("gender").orEmpty()) {
                "ذكر" -> "m"
                "أنثى" -> "f"
                else -> raw.ifBlank { "m" }
            }
            birthDate = person?.s("birth_date").orEmpty().take(10)
            zone = person?.s("zone").orEmpty()
            address = person?.s("address").orEmpty()
            fatherName = person?.s("father_name").orEmpty()
            nationalId = person?.s("national_id").orEmpty()
            val rawSkills = person?.ids("skills").orEmpty()
            skills = rawSkills.filter { it in PERSON_SKILLS }.toSet()
            customSkill = rawSkills.filter { it !in PERSON_SKILLS }.joinToString("، ")
            lat = person?.sOrNull("latitude").orEmpty()
            lng = person?.sOrNull("longitude").orEmpty()
            note = person?.s("note").orEmpty()
            issueFlag = person?.b("issue_flag") ?: false
            assignments = rows
            error = null
        }.onFailure { error = it.fsMessage("تعذر تحميل بيانات الشخص.") }
        loading = false
    }

    val hasLocation = lat.isNotBlank() && lng.isNotBlank()
    val roleOptions = ASSIGNABLE_ROLES.filter { !it.superOnly || ctx.profile?.roleKey == "super_admin" }

    fun savePerson() {
        if (name.isBlank()) {
            error = "اكتب اسم الشخص أولاً."
            return
        }
        scope.launch {
            busy = true
            error = null
            val skillsOut = skills.toMutableSet()
            customSkill.split("،").forEach { part ->
                part.trim().takeIf { it.isNotEmpty() }?.let(skillsOut::add)
            }
            val result = apiResult {
                val body = jsonObjectOf(
                    "full_name" to jStr(name.trim()),
                    "phone" to jStrOpt(phone),
                    "phone_2" to jStrOpt(phone2),
                    "gender" to jStr(gender.ifBlank { null }),
                    "birth_date" to jStrOpt(birthDate),
                    "zone" to jStrOpt(zone),
                    "address" to jStrOpt(address),
                    "father_name" to jStrOpt(fatherName),
                    "national_id" to jStrOpt(nationalId),
                    "skills" to jsonArrayOf(skillsOut.map { JsonPrimitive(it) }),
                    "note" to jStrOpt(note),
                    "issue_flag" to JsonPrimitive(issueFlag),
                    "latitude" to (lat.toDoubleOrNull()?.let { JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull),
                    "longitude" to (lng.toDoubleOrNull()?.let { JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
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
                            "POST",
                            "/user-assignments",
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
                ctx.say(if (isNew) "تم إضافة الشخص." else "تم حفظ البيانات الشخصية.")
                if (isNew) ctx.pop() else tick += 1
            }.onFailure { error = it.fsMessage("تعذر الحفظ.") }
        }
    }

    fun toggleAssignment(assignment: JsonObject) {
        val id = assignment.s("id").ifBlank { return }
        val active = assignment.b("is_active")
        scope.launch {
            busy = true
            val result = apiResult {
                ctx.api.mutate(
                    "PATCH",
                    "/user-assignments/$id",
                    jsonObjectOf("is_active" to jBool(!active))
                )
            }
            busy = false
            result.onSuccess {
                ctx.say(if (active) "تم إيقاف التعيين." else "تم تنشيط التعيين.")
                tick += 1
            }.onFailure { ctx.say(it.fsMessage("تعذر تعديل التعيين.")) }
        }
    }

    fun addAssignment() {
        val id = personId ?: return
        val option = ASSIGNABLE_ROLES.firstOrNull { it.key == newRole } ?: return
        if (option.needsClass && newClassId.isBlank()) {
            ctx.say("اختار الفصل.")
            return
        }
        scope.launch {
            assignBusy = true
            val result = apiResult {
                ctx.api.mutate(
                    "POST",
                    "/user-assignments",
                    jsonObjectOf(
                        "person_id" to jNum(id),
                        "role_id" to jNum(option.roleId.toString()),
                        "class_id" to jOptNum(if (option.needsClass) newClassId else null),
                        "church_id" to jOptNum(ctx.churchId),
                        "is_active" to jBool(true)
                    )
                )
            }
            assignBusy = false
            result.onSuccess {
                ctx.say("تم إضافة التعيين.")
                showAssignDialog = false
                tick += 1
            }.onFailure { ctx.say(it.fsMessage("تعذر إضافة التعيين.")) }
        }
    }

    fun registerFaceFromLatest() {
        val id = personId ?: return
        scope.launch {
            busy = true
            val result = apiResult {
                ctx.api.mutate("POST", "/face/persons/$id/register-from-latest-photo", jsonObjectOf())
            }
            busy = false
            result.onSuccess { ctx.say("تم تسجيل بصمة الوجه من الصورة الموجودة.") }
                .onFailure { ctx.say(it.fsMessage("تعذر التسجيل من الصورة الموجودة.")) }
        }
    }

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
            ChurchChips(ctx, onChanged = { if (!isNew) tick += 1 })

            if (!isNew) {
                FsCard {
                    Text("صور وبصمة وجه ولوكيشن", style = MaterialTheme.typography.titleMedium, color = Navy)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FsButton("📷 إضافة صورة", onClick = { pickImage() }, enabled = !busy, kind = "soft")
                        FsButton("تسجيل بصمة وجه", onClick = { showFaceDialog = true }, enabled = !busy, kind = "soft")
                        if (hasLocation) {
                            FsButton(
                                "📍 عرض اللوكيشن",
                                onClick = {
                                    showLocDialog = true
                                },
                                enabled = !busy,
                                kind = "soft"
                            )
                        } else {
                            FsButton(
                                "📍 تسجيل اللوكيشن",
                                onClick = { fetchLocation() },
                                enabled = !busy,
                                kind = "soft"
                            )
                        }
                    }
                    if (hasLocation) {
                        Text(
                            "تم تسجيل الموقع ✓",
                            style = MaterialTheme.typography.bodySmall,
                            color = Success
                        )
                    }
                }
            }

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
                    FsChip("ذكر", gender == "m", { gender = "m" }, glyph = "👦")
                    FsChip("أنثى", gender == "f", { gender = "f" }, glyph = "👧")
                }
                // Birth date: tap to pick day / month / year
                val birthLabel = if (birthDate.isNotBlank()) formatDateAr(birthDate) else "اختر تاريخ الميلاد"
                Text("تاريخ الميلاد", style = MaterialTheme.typography.labelLarge, color = Navy)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(1.dp, NavyLine, RoundedCornerShape(14.dp))
                        .clickable { showBirthPicker = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("📅", fontSize = 16.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        birthLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (birthDate.isNotBlank()) Navy else Info,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text("▾", color = Info)
                }
                OutlinedTextField(zone, { zone = it }, label = { Text("المنطقة") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(address, { address = it }, label = { Text("العنوان") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                Text("أب الاعتراف", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    FsChip("بدون", fatherName.isBlank(), { fatherName = "" })
                    FATHERS.forEach { father ->
                        FsChip(father, fatherName == father, { fatherName = father })
                    }
                }
                OutlinedTextField(nationalId, { nationalId = it }, label = { Text("الرقم القومى") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                Text("المهارات", style = MaterialTheme.typography.labelLarge, color = Navy)
                ChipRow {
                    PERSON_SKILLS.forEach { skill ->
                        val on = skill in skills
                        FsChip(skill, on, {
                            skills = if (on) skills - skill else skills + skill
                        })
                    }
                }
                if ("أخرى" in skills || customSkill.isNotBlank()) {
                    OutlinedTextField(
                        customSkill,
                        { customSkill = it },
                        label = { Text("اكتب المهارة (مثال: خياطة)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(note, { note = it }, label = { Text("ملاحظات") }, minLines = 2,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                FsChip(
                    "محتاج متابعة (علامة حمرا في القوائم)",
                    issueFlag,
                    { issueFlag = !issueFlag }
                )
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

            if (canSave) {
                FsButton(
                    if (busy) "جاري الحفظ..." else if (isNew) "إضافة الشخص" else "حفظ البيانات",
                    enabled = !busy,
                    onClick = { savePerson() },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!isNew) {
                val current = assignments.firstOrNull { it.s("id") == assignmentId }
                    ?: assignments.firstOrNull { it.b("is_active") }
                    ?: assignments.firstOrNull()
                FsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("التعيين الحالي", style = MaterialTheme.typography.titleMedium, color = Navy, modifier = Modifier.weight(1f))
                        if (canManage) {
                            FsButton("＋ تعيين جديد", onClick = { showAssignDialog = true }, kind = "soft")
                        }
                    }
                    if (current == null) {
                        Text("لسه مفيش تعيين.", style = MaterialTheme.typography.bodySmall, color = Info)
                    } else {
                        val roleKey = canonicalRole(
                            current.s("role_name").ifBlank { SEED_ROLE_NAMES[current.s("role_id")].orEmpty() }
                        )
                        val roleLabel = ROLE_LABELS[roleKey] ?: roleKey.ifBlank { "تعيين #${current.s("id")}" }
                        val className = current.s("class_name").ifBlank {
                            ctx.classes.firstOrNull { it.id == current.s("class_id") }?.name.orEmpty()
                        }
                        val active = current.b("is_active")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                roleLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = Navy
                            )
                            Text(
                                if (className.isBlank()) "· كل الكنيسة" else "· في فصل $className",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Info
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FsBadge(
                                if (active) "نشط" else "متوقف",
                                color = if (active) Success else Info,
                                bg = if (active) SuccessSoft else NavyLine
                            )
                            if (canManage) {
                                FsButton(
                                    if (active) "إيقاف التعيين" else "تنشيط التعيين",
                                    onClick = { toggleAssignment(current) },
                                    enabled = !busy,
                                    kind = if (active) "danger" else "soft"
                                )
                            }
                        }
                    }
                }
                FsCard {
                    Text("الصور", style = MaterialTheme.typography.titleMedium, color = Navy)
                    PersonImagesSection(ctx.api, personId.orEmpty(), ctx.profile, refreshKey = imagesRefresh)
                }
            }
        }
    }

    if (showBirthPicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = isoToMillis(birthDate))
        DatePickerDialog(
            onDismissRequest = { showBirthPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { birthDate = millisToIso(it) }
                    showBirthPicker = false
                }) { Text("اختيار") }
            },
            dismissButton = {
                TextButton(onClick = { showBirthPicker = false }) { Text("إلغاء") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showLocDialog) {
        AlertDialog(
            onDismissRequest = { showLocDialog = false },
            title = { Text("لوكيشن ${name.ifBlank { "الشخص" }}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الموقع مسجل ✓", color = Success, style = MaterialTheme.typography.bodyMedium)
                    FsButton(
                        "عرض على خرائط جوجل",
                        onClick = {
                            openExternalUrl("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
                            showLocDialog = false
                        },
                        kind = "soft",
                        modifier = Modifier.fillMaxWidth()
                    )
                    FsButton(
                        "تحديث الموقع الحالي",
                        onClick = {
                            showLocDialog = false
                            fetchLocation()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLocDialog = false }) { Text("إغلاق") }
            }
        )
    }

    if (showFaceDialog) {
        AlertDialog(
            onDismissRequest = { showFaceDialog = false },
            title = { Text("تسجيل بصمة وجه") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "تسجيل الوجه من الصورة الموجودة ولا من صورة جديدة؟",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Navy
                    )
                    FsButton(
                        "من الصورة الموجودة",
                        onClick = {
                            showFaceDialog = false
                            registerFaceFromLatest()
                        },
                        kind = "soft",
                        modifier = Modifier.fillMaxWidth()
                    )
                    FsButton(
                        "صورة جديدة الآن",
                        onClick = {
                            showFaceDialog = false
                            pickFacePhoto()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showFaceDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showAssignDialog) {
        val option = roleOptions.firstOrNull { it.key == newRole } ?: ASSIGNABLE_ROLES.first()
        AlertDialog(
            onDismissRequest = { if (!assignBusy) showAssignDialog = false },
            title = { Text("تعيين جديد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الدور", style = MaterialTheme.typography.labelLarge, color = Navy)
                    ChipRow {
                        roleOptions.forEach { item ->
                            FsChip(item.label, newRole == item.key, { newRole = item.key })
                        }
                    }
                    if (option.needsClass) {
                        Text("الفصل", style = MaterialTheme.typography.labelLarge, color = Navy)
                        ChipRow {
                            ctx.classes.forEach { klass ->
                                FsChip(klass.name, newClassId == klass.id, { newClassId = klass.id })
                            }
                        }
                    } else {
                        Text(
                            "الدور ده على مستوى الكنيسة كلها — من غير فصل.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Info
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !assignBusy && (!option.needsClass || newClassId.isNotBlank()),
                    onClick = { addAssignment() }
                ) { Text(if (assignBusy) "جاري الإضافة..." else "تعيين") }
            },
            dismissButton = {
                TextButton(enabled = !assignBusy, onClick = { showAssignDialog = false }) { Text("إلغاء") }
            }
        )
    }
}
