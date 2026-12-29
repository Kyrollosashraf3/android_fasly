package org.fasly.project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.JsonObject

/**
 * Church picker shown to the super admin (mirrors the church select in the
 * React top bar). Picking a church sets `ctx.churchId`, which the API client
 * attaches to every request; callers reload their data on `ctx.churchId`.
 */
@Composable
fun ChurchChips(ctx: AppCtx, onChanged: () -> Unit = {}) {
    val isSuper = ctx.profile?.roleKey == "super_admin"
    var churches by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    LaunchedEffect(isSuper) {
        if (isSuper) {
            churches = apiResult { ctx.api.listOf("/churches") }.getOrDefault(emptyList())
        }
    }
    if (!isSuper || churches.isEmpty()) return
    ChipRow {
        FsChip("كل الكنائس", ctx.churchId.isNullOrBlank(), {
            if (ctx.churchId != null) {
                ctx.churchId = null
                onChanged()
            }
        })
        churches.forEach { church ->
            val id = church.s("id")
            FsChip(
                church.s("name", "church_name").ifBlank { "كنيسة #$id" },
                ctx.churchId == id,
                {
                    if (ctx.churchId != id) {
                        ctx.churchId = id
                        onChanged()
                    }
                }
            )
        }
    }
}
