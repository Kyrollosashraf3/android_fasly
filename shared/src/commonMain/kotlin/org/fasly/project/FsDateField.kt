package org.fasly.project

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val FS_MONTHS = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)

internal fun fsCurrentYear(): Int = todayIso().take(4).toIntOrNull() ?: 2026

private fun fsDaysInMonth(year: Int, month: Int): Int {
    val leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
    return when (month) {
        2 -> if (leap) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}

private data class FsDateParts(val year: Int, val month: Int, val day: Int)

private fun parseFsDate(value: String): FsDateParts? {
    val parts = value.split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
    val d = parts.getOrNull(2)?.toIntOrNull() ?: return null
    if (m !in 1..12 || d !in 1..31) return null
    return FsDateParts(y, m, d)
}

private fun todayParts(): FsDateParts =
    parseFsDate(todayIso()) ?: FsDateParts(2005, 1, 1)

private fun fsIso(parts: FsDateParts): String =
    "${parts.year.toString().padStart(4, '0')}-${parts.month.toString().padStart(2, '0')}-${parts.day.toString().padStart(2, '0')}"

@Composable
private fun DatePartMenu(
    label: String,
    text: String,
    options: List<Pair<Int, String>>,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Info)
        Spacer(Modifier.size(4.dp))
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text, style = MaterialTheme.typography.labelLarge, color = Navy, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, optionLabel) ->
                    DropdownMenuItem(
                        text = { Text(optionLabel) },
                        onClick = {
                            expanded = false
                            onPick(value)
                        }
                    )
                }
            }
        }
    }
}

/**
 * Easy date field: day / month / year pickers in one dialog.
 * The value is ISO `YYYY-MM-DD` or an empty string.
 */
@Composable
fun FsDateField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "اختر التاريخ",
    minYear: Int = 1950,
    maxYear: Int = fsCurrentYear(),
    enabled: Boolean = true
) {
    var open by remember { mutableStateOf(false) }
    val current = parseFsDate(value)
    var draft by remember { mutableStateOf(current ?: todayParts()) }

    Column(modifier = modifier) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = Navy)
            Spacer(Modifier.size(6.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .border(1.dp, NavyLine, RoundedCornerShape(14.dp))
                .clickable(enabled = enabled) {
                    draft = parseFsDate(value) ?: todayParts()
                    open = true
                }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = FsIcons.Calendar,
                contentDescription = null,
                tint = Info,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (current != null) formatDateAr(value) else placeholder,
                style = MaterialTheme.typography.titleSmall,
                color = if (current != null) Navy else Info,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text("▾", color = Info)
        }
    }

    if (open) {
        val maxDay = fsDaysInMonth(draft.year, draft.month)
        val shownDay = draft.day.coerceIn(1, maxDay)
        val yearOptions = remember(minYear, maxYear) {
            (maxYear downTo minYear).map { it to it.toString() }
        }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(if (label != null) label else "اختر التاريخ", color = Navy) },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    DatePartMenu(
                        label = "يوم",
                        text = shownDay.toString(),
                        options = (1..maxDay).map { it to it.toString() },
                        onPick = { day -> draft = draft.copy(day = day) },
                        modifier = Modifier.weight(0.8f)
                    )
                    DatePartMenu(
                        label = "شهر",
                        text = FS_MONTHS.getOrElse(draft.month - 1) { "" },
                        options = (1..12).map { it to FS_MONTHS[it - 1] },
                        onPick = { month ->
                            val day = draft.day.coerceAtMost(fsDaysInMonth(draft.year, month))
                            draft = draft.copy(month = month, day = day)
                        },
                        modifier = Modifier.weight(1.3f)
                    )
                    DatePartMenu(
                        label = "سنة",
                        text = draft.year.toString(),
                        options = yearOptions,
                        onPick = { year ->
                            val day = draft.day.coerceAtMost(fsDaysInMonth(year, draft.month))
                            draft = draft.copy(year = year, day = day)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onChange(fsIso(draft.copy(day = shownDay)))
                    open = false
                }) { Text("اختيار") }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text("إلغاء") }
            }
        )
    }
}
