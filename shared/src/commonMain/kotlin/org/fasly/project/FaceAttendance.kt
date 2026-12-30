package org.fasly.project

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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.fasly.project.api.ApiClient
import org.fasly.project.data.DirectoryRow

private val WarningText = Color(0xFFB45309)
private val WarningSoft = Color(0xFFFFF4DB)

private data class FaceClassRow(
    val personId: String,
    val assignmentId: String,
    val fullName: String,
    val hasFace: Boolean
)

private data class FaceCaptureMatch(
    val assignmentId: String,
    val fullName: String
)

private fun parseClassFaceRows(data: JsonElement?): List<FaceClassRow> =
    (data as? JsonArray)?.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val personId = row.s("person_id").ifBlank { return@mapNotNull null }
        FaceClassRow(
            personId = personId,
            assignmentId = row.s("assignment_id"),
            fullName = row.s("full_name").ifBlank { "—" },
            hasFace = row.b("has_face")
        )
    }.orEmpty()

/** The Friday before [iso] (strictly earlier, so a Friday returns last week's). */
internal fun previousFridayIso(iso: String): String? {
    val millis = isoToMillis(iso) ?: return null
    val days = millis / 86_400_000L
    val weekday = (((days + 4) % 7 + 7) % 7).toInt() // 0 = Sunday, 5 = Friday
    val back = ((weekday - 5 + 7) % 7).let { if (it == 0) 7 else it }
    return millisToIso(millis - back * 86_400_000L)
}

/* ================================================== face attendance camera */

/**
 * Full-screen rear-camera attendance. Frames are matched automatically;
 * a matched boy opens a calm bottom card with presence / mass marks.
 * Any mark saves the boy and resumes the camera for the next one.
 */
@Composable
fun FaceAttendanceScreen(
    api: ApiClient,
    classId: String,
    date: String,
    boys: List<DirectoryRow>,
    marks: Map<String, AttendMark>,
    onSetMark: (String, AttendMark) -> Unit,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<FaceCaptureMatch?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var skipId by remember { mutableStateOf<String?>(null) }

    val prevFriday = remember(date) { previousFridayIso(date) }
    var prevChecked by remember { mutableStateOf(false) }
    var prevHadRecord by remember { mutableStateOf(false) }
    var prevPresent by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(classId, prevFriday) {
        val target = prevFriday ?: return@LaunchedEffect
        val result = apiResult {
            api.listOf("/attendance", mapOf("class_id" to classId, "action_date" to target))
        }
        result.onSuccess { rows ->
            prevHadRecord = rows.isNotEmpty()
            prevPresent = rows
                .filter { it.b("present") }
                .mapNotNull { it.sOrNull("user_assignment_id") }
                .toSet()
            prevChecked = true
        }
    }

    fun applyMark(match: FaceCaptureMatch, present: Boolean, liturgy: Boolean) {
        val current = marks[match.assignmentId] ?: AttendMark()
        onSetMark(
            match.assignmentId,
            current.copy(
                present = present,
                liturgy = if (present) liturgy else false
            )
        )
        val markedId = match.assignmentId
        skipId = markedId
        pending = null
        error = null
        onMessage(
            when {
                !present -> "تم تسجيل ${match.fullName} غايب."
                liturgy -> "تم تسجيل ${match.fullName} حاضر + قداس."
                else -> "تم تسجيل ${match.fullName} حاضر بدون قداس."
            }
        )
        // The same face can stay in front of the camera: ignore it for a few
        // seconds so the servant can point the camera at the next boy.
        scope.launch {
            delay(6_000)
            if (skipId == markedId) skipId = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        FaceScanCamera(
            modifier = Modifier.fillMaxSize(),
            paused = busy || pending != null,
            onFrame = { file ->
                if (busy || pending != null) return@FaceScanCamera
                val coolingId = skipId
                scope.launch {
                    busy = true
                    error = null
                    try {
                        val data = api.uploadField("/face/class/$classId/match", "file", file).asObj()
                        if (data != null && data.b("matched") && data.s("assignment_id").isNotBlank()) {
                            val assignmentId = data.s("assignment_id")
                            if (assignmentId != coolingId) {
                                skipId = null
                                val known = boys.firstOrNull { it.assignmentId == assignmentId }
                                pending = FaceCaptureMatch(
                                    assignmentId = assignmentId,
                                    fullName = data.s("full_name").ifBlank {
                                        known?.fullName ?: "ولد"
                                    }
                                )
                            }
                        }
                    } catch (failure: Exception) {
                        error = failure.fsMessage("تعذر التحقق من الوجه.")
                    } finally {
                        busy = false
                    }
                }
            },
            onError = { error = it }
        )

        // ------------------------------------------------------------- header
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Navy.copy(alpha = 0.92f))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Text("✕", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "حضور بالبصمة",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    formatDateAr(date),
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            val marked = boys.count { marks[it.assignmentId]?.present == true }
            Text(
                "$marked / ${boys.size}",
                color = Gold,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }

        // ------------------------------------------------------ bottom / hint
        val match = pending
        if (match == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                error?.let { message ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Danger.copy(alpha = 0.92f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(message, color = Color.White, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Navy.copy(alpha = 0.72f))
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        if (busy) "جاري التعرف على الوجه..." else "وجّه الكاميرا الخلفية لوجه الولد",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            val mark = marks[match.assignmentId] ?: AttendMark()
            val wasAbsent = prevChecked && prevHadRecord && match.assignmentId !in prevPresent
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White,
                    shadowElevation = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            match.fullName,
                            style = MaterialTheme.typography.titleLarge,
                            color = Navy,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (wasAbsent) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(WarningSoft)
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    "كان غايب الجمعة اللي فاتت" +
                                        (prevFriday?.let { " (${formatDateAr(it)})" } ?: ""),
                                    color = WarningText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        MarkRow(
                            label = "الحضور",
                            onYes = { applyMark(match, present = true, liturgy = mark.liturgy) },
                            onNo = { applyMark(match, present = false, liturgy = false) }
                        )
                        MarkRow(
                            label = "القداس",
                            onYes = { applyMark(match, present = true, liturgy = true) },
                            onNo = { applyMark(match, present = true, liturgy = false) }
                        )
                        Text(
                            "أي اختيار يسجّل الحضور ويرجّع الكاميرا للولد اللي بعده.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Info
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkRow(
    label: String,
    onYes: () -> Unit,
    onNo: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            color = Navy,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        MarkCell("✓", Success, SuccessSoft, onYes)
        MarkCell("✗", Danger, DangerSoft, onNo)
    }
}

@Composable
private fun MarkCell(
    symbol: String,
    color: Color,
    background: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(56.dp, 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

/* ======================================================= face registration */

/**
 * Register or refresh one boy's face: pick the boy, take a camera photo,
 * then press «تسجيل البصمة».
 */
@Composable
fun FaceRegisterScreen(
    api: ApiClient,
    classId: String,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<List<FaceClassRow>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var selectedPersonId by remember { mutableStateOf<String?>(null) }
    var photo by remember { mutableStateOf<PickedImage?>(null) }

    suspend fun loadStatus() {
        val result = apiResult { api.request("GET", "/face/class/$classId").data }
        result.onSuccess { status = parseClassFaceRows(it); loadError = null }
            .onFailure { loadError = it.fsMessage("تعذر تحميل حالات البصمة.") }
    }

    LaunchedEffect(classId) { loadStatus() }

    val capture = rememberCameraPhoto(
        onCaptured = { picked ->
            photo = picked
            error = null
            notice = "تم التقاط الصورة ✓ — دوس «تسجيل البصمة»."
        },
        onError = { error = it }
    )

    val selected = status?.firstOrNull { it.personId == selectedPersonId }

    Column(Modifier.fillMaxSize().background(PageBackground)) {
        FsTopBar(
            title = "تسجيل بصمة جديدة",
            subtitle = "اختار الولد، صوّره، وبعدها سجّل البصمة",
            onBack = onClose
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            loadError?.let { MessageBanner(it, Danger) }
            error?.let { MessageBanner(it, Danger) }
            notice?.let { MessageBanner(it, Success) }

            val rows = status.orEmpty()
            val registered = rows.count { it.hasFace }
            Text(
                "البصمة مسجلة لـ $registered من ${rows.size} ولد في الفصل.",
                style = MaterialTheme.typography.bodySmall,
                color = Info
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (status == null && loadError == null) {
                    LoadingBox(label = "جاري تحميل أولاد الفصل...")
                } else if (rows.isEmpty()) {
                    Text("لا يوجد أولاد في هذا الفصل.", color = Info)
                }
                rows.forEach { row ->
                    val isSelected = row.personId == selectedPersonId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) PrimarySoft else Color.White)
                            .border(
                                1.dp,
                                if (isSelected) Gold else NavyLine,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                selectedPersonId = row.personId
                                photo = null
                                error = null
                                notice = null
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            row.fullName,
                            style = MaterialTheme.typography.titleSmall,
                            color = Navy,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        FsBadge(
                            if (row.hasFace) "البصمة مسجلة ✓" else "محتاج بصمة",
                            color = if (row.hasFace) Success else Info,
                            bg = if (row.hasFace) SuccessSoft else NavyLine
                        )
                    }
                }
            }

            if (selected != null) {
                FsCard {
                    Text(
                        selected.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Navy,
                        fontWeight = FontWeight.Bold
                    )
                    val currentPhoto = photo
                    if (currentPhoto == null) {
                        Text(
                            "صوّر وجه الولد بكاميرا الموبايل، وبعدها دوس «تسجيل البصمة».",
                            style = MaterialTheme.typography.bodySmall,
                            color = Info
                        )
                        FsButton(
                            "📷 تصوير الولد",
                            onClick = { capture() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            "تم التقاط الصورة ✓",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Success,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FsButton(
                                if (busy) "جاري التسجيل..." else if (selected.hasFace) "تحديث البصمة" else "تسجيل البصمة",
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        error = null
                                        notice = null
                                        try {
                                            api.uploadField("/face/persons/${selected.personId}", "file", currentPhoto)
                                            onMessage("تم تسجيل بصمة وجه ${selected.fullName}.")
                                            notice = "تم تسجيل بصمة وجه ${selected.fullName}."
                                            photo = null
                                            selectedPersonId = null
                                            loadStatus()
                                        } catch (failure: Exception) {
                                            error = failure.fsMessage("تعذر تسجيل البصمة.")
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.weight(1f)
                            )
                            FsButton(
                                "إعادة التصوير",
                                onClick = {
                                    photo = null
                                    notice = null
                                    capture()
                                },
                                enabled = !busy,
                                kind = "soft"
                            )
                        }
                    }
                }
            }
        }
    }
}
