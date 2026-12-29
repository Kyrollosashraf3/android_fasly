package org.fasly.project

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.fasly.project.api.ApiClient
import org.fasly.project.auth.AccountProfile
import org.fasly.project.auth.canDeletePersonImage
import org.fasly.project.auth.primitiveContent

data class PersonImage(
    val id: String,
    val url: String,
    val fileName: String,
    val contentType: String,
    val uploaderId: String?,
    val uploaderName: String,
    val note: String
) {
    val isImage: Boolean get() = contentType.startsWith("image/")
}

internal fun parsePersonImages(data: JsonElement?): List<PersonImage> =
    (data as? JsonArray)?.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val id = row["id"].primitiveContent() ?: return@mapNotNull null
        PersonImage(
            id = id,
            url = row["image_url"].primitiveContent().orEmpty(),
            fileName = row["file_name"].primitiveContent().orEmpty(),
            contentType = row["content_type"].primitiveContent().orEmpty(),
            uploaderId = row["user_id"].primitiveContent(),
            uploaderName = row["uploader_name"].primitiveContent().orEmpty(),
            note = row["note"].primitiveContent().orEmpty()
        )
    }.orEmpty()

/**
 * Person photos: lists every uploaded photo, uploads several images in one
 * request, and deletes a photo when the login uploaded it or is an amin
 * (class amin / stage amin / abona / super admin).
 */
@Composable
fun PersonImagesSection(
    api: ApiClient,
    personId: String,
    profile: AccountProfile?,
    refreshKey: Int = 0
) {
    val scope = rememberCoroutineScope()
    var images by remember(personId) { mutableStateOf<List<PersonImage>>(emptyList()) }
    var bitmaps by remember(personId) { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    var loading by remember(personId) { mutableStateOf(false) }
    var busy by remember(personId) { mutableStateOf(false) }
    var error by remember(personId) { mutableStateOf<String?>(null) }
    var notice by remember(personId) { mutableStateOf<String?>(null) }
    var note by remember(personId) { mutableStateOf("") }
    var pendingDelete by remember(personId) { mutableStateOf<PersonImage?>(null) }
    var editingImage by remember(personId) { mutableStateOf<PersonImage?>(null) }
    var editNote by remember(personId) { mutableStateOf("") }
    var revision by remember(personId) { mutableStateOf(0) }

    suspend fun reload() {
        loading = true
        try {
            val data = api.request("GET", "/persons/$personId/images").data
            images = parsePersonImages(data)
            error = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "تعذر تحميل الصور."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(personId, revision, refreshKey) {
        reload()
    }

    // Load thumbnails through the authenticated download route.
    LaunchedEffect(images) {
        val missing = images.filter { it.id !in bitmaps && it.isImage }
        if (missing.isEmpty()) return@LaunchedEffect
        val loaded = mutableMapOf<String, ImageBitmap>()
        for (image in missing) {
            try {
                val bytes = api.downloadBytes("/images/${image.id}/download")
                loaded[image.id] = bytes.decodeToImageBitmap()
            } catch (_: Exception) {
                // Keep the card without a thumbnail; the delete action still works.
            }
        }
        if (loaded.isNotEmpty()) bitmaps = bitmaps + loaded
    }

    val pickImages = rememberImagePicker { picked ->
        if (picked.isEmpty()) return@rememberImagePicker
        scope.launch {
            busy = true
            error = null
            notice = null
            try {
                api.uploadFiles(
                    path = "/persons/$personId/images",
                    files = picked,
                    note = note.trim().ifBlank { null }
                )
                notice = if (picked.size > 1) "تم رفع ${picked.size} صور." else "تم رفع الصورة."
                note = ""
                revision += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "تعذر رفع الصور."
            } finally {
                busy = false
            }
        }
    }

    fun saveImageNote(image: PersonImage) {
        scope.launch {
            busy = true
            error = null
            notice = null
            try {
                api.mutate(
                    "PATCH",
                    "/images/${image.id}",
                    jsonObjectOf("note" to jStrOpt(editNote.trim().ifBlank { null }))
                )
                notice = "تم تعديل ملاحظة الصورة."
                editingImage = null
                revision += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "تعذر تعديل الملاحظة."
            } finally {
                busy = false
            }
        }
    }

    fun deleteImage(image: PersonImage) {
        scope.launch {
            busy = true
            error = null
            notice = null
            try {
                api.request("DELETE", "/images/${image.id}")
                notice = "تم حذف الصورة."
                bitmaps = bitmaps - image.id
                revision += 1
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "تعذر حذف الصورة."
            } finally {
                busy = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text(
            "ارفع صورة أو أكثر لنفس الشخص. الخادم أو الأمين أو صاحب الصورة يقدر يعدّل الملاحظة أو يحذف الصورة.",
            style = MaterialTheme.typography.bodySmall,
            color = Info
        )
        if (profile != null) {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("ملاحظة للصور (اختياري)") },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { pickImages() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (busy) "جاري الرفع..." else "رفع صور (يمكن اختيار أكثر من صورة)")
            }
        }
        error?.let { MessageBanner(it, Danger) }
        notice?.let { MessageBanner(it, Success) }
        when {
            loading && images.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Spacer(Modifier.width(10.dp))
                Text("جاري تحميل الصور...", color = Info)
            }
            images.isEmpty() -> Text("لسه مفيش صور.", color = Info)
            else -> images.forEach { image ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        val bitmap = bitmaps[image.id]
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = image.note.ifBlank { image.fileName },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(180.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Text(
                            image.note.ifBlank { image.fileName.ifBlank { "صورة" } },
                            style = MaterialTheme.typography.titleSmall,
                            color = Navy
                        )
                        val meta = buildString {
                            if (image.uploaderName.isNotBlank()) append("رفعها: ${image.uploaderName}")
                            if (!image.isImage && image.fileName.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(image.fileName)
                            }
                        }
                        if (meta.isNotBlank()) {
                            Text(meta, style = MaterialTheme.typography.bodySmall, color = Info)
                        }
                        if (profile != null) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { editingImage = image; editNote = image.note },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("تعديل الملاحظة", color = Navy) }
                                if (profile.canDeletePersonImage(image.uploaderId)) {
                                    OutlinedButton(
                                        onClick = { pendingDelete = image },
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("حذف الصورة", color = Danger) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingImage?.let { image ->
        AlertDialog(
            onDismissRequest = { if (!busy) editingImage = null },
            title = { Text("تعديل ملاحظة الصورة") },
            text = {
                OutlinedTextField(
                    value = editNote,
                    onValueChange = { editNote = it },
                    label = { Text("ملاحظة الصورة") },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { saveImageNote(image) },
                    enabled = !busy
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(
                    onClick = { if (!busy) editingImage = null },
                    enabled = !busy
                ) { Text("إلغاء") }
            }
        )
    }

    pendingDelete?.let { image ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("تأكيد حذف الصورة") },
            text = { Text("سيتم حذف الصورة نهائياً. هل تريد المتابعة؟") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    deleteImage(image)
                }) { Text("حذف", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("إلغاء") }
            }
        )
    }
}
