package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.fasly.project.api.ApiClient
import org.fasly.project.data.DirectoryRow

private data class FaceRow(
    val assignmentId: String,
    val personId: String,
    val fullName: String,
    val hasFace: Boolean
)

private data class FaceMatch(
    val assignmentId: String,
    val fullName: String,
    val score: Double?
)

private data class FaceNote(val ok: Boolean, val text: String)

private fun parseFaceRows(data: JsonElement?): List<FaceRow> =
    (data as? JsonArray)?.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val personId = row.s("person_id").ifBlank { return@mapNotNull null }
        FaceRow(
            assignmentId = row.s("assignment_id"),
            personId = personId,
            fullName = row.s("full_name").ifBlank { "—" },
            hasFace = row.b("has_face")
        )
    }.orEmpty()

@Composable
private fun MiniButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    kind: String = "soft"
) {
    val bg = when (kind) {
        "primary" -> Navy
        "danger" -> DangerSoft
        else -> PrimarySoft
    }
    val fg = when (kind) {
        "primary" -> Color.White
        "danger" -> Danger
        else -> Navy
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) fg else fg.copy(alpha = 0.45f),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/**
 * بصمة الوجه — attendance by face match plus class face registration, the same
 * two tabs as the web screen. Photos come from the device image picker.
 */
@Composable
fun FaceSheet(
    api: ApiClient,
    classId: String,
    date: String,
    boys: List<DirectoryRow>,
    marks: Map<String, AttendMark>,
    onSetMark: (String, AttendMark) -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<List<FaceRow>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<FaceMatch?>(null) }
    var lastResult by remember { mutableStateOf<FaceNote?>(null) }
    var pickerTarget by remember { mutableStateOf<String?>(null) }
    var totalDays by remember { mutableStateOf(0) }
    var presentCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    suspend fun loadStatus() {
        val result = apiResult { api.request("GET", "/face/class/$classId").data }
        result.onSuccess { status = parseFaceRows(it); loadError = null }
            .onFailure { loadError = it.fsMessage("تعذر تحميل حالات الوجوه.") }
    }

    suspend fun loadStats() {
        val result = apiResult { api.listOf("/attendance", mapOf("class_id" to classId)) }
        result.onSuccess { rows ->
            val days = rows.mapNotNull { it.sOrNull("date")?.take(10) }.toSet()
            val counts = mutableMapOf<String, Int>()
            rows.forEach { row ->
                if (row.b("present")) {
                    val id = row.s("assignment_id")
                    if (id.isNotBlank()) counts[id] = (counts[id] ?: 0) + 1
                }
            }
            totalDays = days.size
            presentCounts = counts
        }
    }

    fun percentFor(assignmentId: String): Int? {
        if (totalDays <= 0) return null
        val count = presentCounts[assignmentId] ?: 0
        return ((count * 100.0) / totalDays + 0.5).toInt()
    }

    LaunchedEffect(Unit) {
        loadStatus()
        loadStats()
    }

    val pickFace = rememberImagePicker { picked ->
        val file = picked.firstOrNull() ?: return@rememberImagePicker
        val target = pickerTarget ?: return@rememberImagePicker
        scope.launch {
            busy = true
            lastResult = null
            try {
                if (target == "match") {
                    val data = api.uploadField("/face/class/$classId/match", "file", file).asObj()
                    if (data != null && data.b("matched") && data.s("assignment_id").isNotBlank()) {
                        pending = FaceMatch(
                            assignmentId = data.s("assignment_id"),
                            fullName = data.s("full_name").ifBlank { "ولد" },
                            score = data.n("score")
                        )
                    } else {
                        val score = data?.n("score")
                        val text = "الوجه مش متطابق مع أي ولد مسجل في الفصل" +
                            (score?.let { " (أعلى تشابه ${formatNumber(it)})" } ?: "")
                        lastResult = FaceNote(false, text)
                        onMessage("الوجه مش متطابق مع أي ولد مسجل.")
                    }
                } else {
                    api.uploadField("/face/persons/$target", "file", file)
                    onMessage("تم تسجيل الوجه.")
                    loadStatus()
                }
            } catch (failure: Exception) {
                lastResult = FaceNote(false, failure.fsMessage("تعذر إكمال العملية."))
                onMessage(failure.fsMessage("تعذر إكمال العملية."))
            } finally {
                busy = false
                pickerTarget = null
            }
        }
    }

    fun confirmPending(match: FaceMatch, withLiturgy: Boolean) {
        val mark = marks[match.assignmentId] ?: AttendMark()
        onSetMark(match.assignmentId, mark.copy(present = true, liturgy = withLiturgy))
        lastResult = FaceNote(
            true,
            if (withLiturgy) "تم تعليم ${match.fullName} حاضر وحضر القداس. متنساش تحفظ الحضور."
            else "تم تعليم ${match.fullName} حاضر بدون قداس. متنساش تحفظ الحضور."
        )
        onMessage(
            if (withLiturgy) "حضور ${match.fullName} + القداس"
            else "حضور ${match.fullName} بدون قداس"
        )
        pending = null
    }

    Sheet("بصمة الوجه", onDismiss = onDismiss) {
        val registered = status.orEmpty().count { it.hasFace }
        Text(
            "حضور $date · $registered وجه مسجل",
            style = MaterialTheme.typography.bodySmall,
            color = Info
        )
        ChipRow {
            FsChip("تسجيل الحضور", tab == 0, { tab = 0 })
            FsChip("تسجيل وجوه الأولاد", tab == 1, { tab = 1 })
        }

        if (tab == 0) {
            Text(
                "اختر صورة وجه الولد. لو الوجه متطابق هتظهر علامة الصح وبوكس «حضر القداس»: اضغط «حضر القداس» لو حضر القداس، أو «كمل» لو حضر بدون قداس.",
                style = MaterialTheme.typography.bodySmall,
                color = Info
            )
            MiniButton(
                if (busy) "جاري التحقق..." else "اختيار صورة الوجه",
                onClick = { pickerTarget = "match"; pickFace() },
                enabled = !busy,
                kind = "primary"
            )
            pending?.let { match ->
                FsCard(gradient = listOf(Color(0xFF15803D), Color(0xFF22A196)), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✓", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(match.fullName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    }
                    Text(
                        "نسبة الحضور من أول السنة: ${percentFor(match.assignmentId)?.let { "$it%" } ?: "—"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Text("حضر القداس؟", style = MaterialTheme.typography.labelLarge, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniButton("حضر القداس", { confirmPending(match, true) }, kind = "primary")
                        MiniButton("كمل", { confirmPending(match, false) })
                    }
                }
            }
            lastResult?.let { note ->
                MessageBanner(note.text, if (note.ok) Success else Danger)
            }
            if (registered == 0 && status != null && loadError == null) {
                MessageBanner("مفيش أي وجه مسجل في الفصل. سجّل الوجوه أول من تبويب «تسجيل وجوه الأولاد».", Danger)
            }
            if (boys.isNotEmpty()) {
                Text("كشف الفصل", style = MaterialTheme.typography.titleSmall, color = Navy)
                boys.forEach { boy ->
                    val present = marks[boy.assignmentId]?.present == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (present) SuccessSoft else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (present) Color(0xFF16A34A) else Color(0xFFE5E7EB)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (present) Text("✓", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            boy.fullName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Navy,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            percentFor(boy.assignmentId)?.let { "$it%" } ?: "—",
                            style = MaterialTheme.typography.labelSmall,
                            color = Info
                        )
                    }
                }
            }
        } else {
            loadError?.let { MessageBanner(it, Danger) }
            MiniButton(
                if (busy) "جاري التسجيل..." else "تسجيل الوجوه من صور الأولاد",
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val data = api.mutate(
                                "POST",
                                "/face/class/$classId/register-from-photos",
                                jsonObjectOf()
                            ).asObj()
                            data?.let { obj ->
                                val rows = obj["rows"] as? JsonArray
                                val parsed = parseFaceRows(rows)
                                if (parsed.isNotEmpty()) status = parsed
                                val parts = mutableListOf("تم تسجيل ${obj.i("registered")} وجه")
                                if (obj.i("no_photo") > 0) parts += "${obj.i("no_photo")} بدون صور"
                                if (obj.i("failed") > 0) parts += "${obj.i("failed")} فشل استخراج الوجه"
                                onMessage(parts.joinToString(" · "))
                            }
                            loadStatus()
                        } catch (failure: Exception) {
                            onMessage(failure.fsMessage("تعذر تسجيل الوجوه."))
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy,
                kind = "primary"
            )
            Text(
                "بياخد آخر صورة مرفوعة لكل ولد ويستخرج بصمة الوجه ويحفظها.",
                style = MaterialTheme.typography.bodySmall,
                color = Info
            )
            status?.forEach { row ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PageBackground)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            row.fullName,
                            style = MaterialTheme.typography.titleSmall,
                            color = Navy,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        FsBadge(
                            if (row.hasFace) "الوجه مسجل ✓" else "لسه محتاج تسجيل",
                            color = if (row.hasFace) Success else Info,
                            bg = if (row.hasFace) SuccessSoft else NavyLine
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniButton(
                            if (row.hasFace) "تحديث من آخر صورة" else "تسجيل من آخر صورة",
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        api.mutate(
                                            "POST",
                                            "/face/persons/${row.personId}/register-from-latest-photo",
                                            jsonObjectOf()
                                        )
                                        onMessage(
                                            if (row.hasFace) "تم تحديث بصمة وجه ${row.fullName}."
                                            else "تم تسجيل بصمة وجه ${row.fullName}."
                                        )
                                        loadStatus()
                                    } catch (failure: Exception) {
                                        onMessage(failure.fsMessage("تعذر التسجيل."))
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy
                        )
                        MiniButton(
                            "تصوير الوجه",
                            onClick = { pickerTarget = row.personId; pickFace() },
                            enabled = !busy
                        )
                        if (row.hasFace) {
                            MiniButton(
                                "مسح",
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            api.mutate("DELETE", "/face/persons/${row.personId}")
                                            onMessage("تم مسح وجه ${row.fullName}.")
                                            loadStatus()
                                        } catch (failure: Exception) {
                                            onMessage(failure.fsMessage("تعذر المسح."))
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                enabled = !busy,
                                kind = "danger"
                            )
                        }
                    }
                }
            }
            if (status == null && loadError == null) LoadingBox(label = "جاري تحميل الحالات...")
            if (status != null && status!!.isEmpty()) {
                Text("لا يوجد أولاد في هذا الفصل.", color = Info)
            }
            if (pickerTarget != null) {
                Text("اختر صورة من الجهاز...", style = MaterialTheme.typography.bodySmall, color = Info)
            }
        }
    }
}
