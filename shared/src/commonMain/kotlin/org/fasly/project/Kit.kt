package org.fasly.project

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/* ============================================================== header */

/** Navy gradient header used by every inner screen. */
@Composable
fun FsTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(NavyDark, Navy, NavySoft)))
    ) {
        // soft golden glow in the corner
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 0.dp)
                .size(140.dp)
                .clip(CircleShape)
                .background(Gold.copy(alpha = 0.10f))
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    RoundGlyph("‹", onClick = onBack, tint = Color.White, bg = Color.White.copy(alpha = 0.14f))
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = actions
                )
            }
        }
    }
}

/** Small circular icon button (symbol text inside a tinted circle). */
@Composable
fun RoundGlyph(
    glyph: String,
    onClick: () -> Unit,
    tint: Color = Navy,
    bg: Color = PrimarySoft,
    size: Dp = 38.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, spring(stiffness = 600f), label = "glyph")
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (glyph == "👁") {
            Icon(
                imageVector = FsIcons.Eye,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(size * 0.5f)
            )
        } else {
            Text(glyph, color = tint, fontSize = (size.value * 0.48f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

/* =============================================================== cards */

/** Rounded white surface with a soft shadow and an optional press animation. */
@Composable
fun FsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    gradient: List<Color>? = null,
    padding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && onClick != null) 0.972f else 1f,
        spring(stiffness = 600f, dampingRatio = 0.7f),
        label = "cardPress"
    )
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(if (gradient == null) 6.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .then(
                if (gradient != null) Modifier.background(Brush.linearGradient(gradient))
                else Modifier.background(Color.White).border(1.dp, NavyLine.copy(alpha = 0.75f), shape)
            )
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    onClick = onClick
                ) else Modifier
            )
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/** Colourful poster card (module / team / competition / trip). */
@Composable
fun PosterCard(
    title: String,
    subtitle: String?,
    glyph: String,
    colors: List<Color>,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    FsCard(modifier = modifier, onClick = onClick, gradient = colors, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Text(glyph, fontSize = 22.sp, color = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            trailing?.invoke()
        }
    }
}

/** Section header with an optional text action. */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(width = 4.dp, height = 18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Gold)
        )
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = Navy, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

/** Coloured pill badge. */
@Composable
fun FsBadge(text: String, color: Color = Primary, bg: Color = PrimarySoft) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}

/** Selectable filter chip. */
@Composable
fun FsChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    glyph: String? = null
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) Navy else Color.White)
            .border(1.dp, if (selected) Navy else NavyLine, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (glyph != null) {
            Text(glyph, fontSize = 12.sp, color = if (selected) Gold else Info)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else Navy,
            maxLines = 1
        )
    }
}

/** Horizontally scrolling chip row. */
@Composable
fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

/** Round initials avatar with a colour derived from the name. */
@Composable
fun Avatar(name: String, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    val palette = listOf(
        listOf(Color(0xFF23478F), Color(0xFF4E7AD6)),
        listOf(Color(0xFF6B4BB8), Color(0xFF9C7BE0)),
        listOf(Color(0xFF0E7C86), Color(0xFF33AAA3)),
        listOf(Color(0xFFD9772B), Color(0xFFF0A34E)),
        listOf(Color(0xFFB83A6A), Color(0xFFE06C99)),
        listOf(Color(0xFF1E7D5C), Color(0xFF43AE86)),
    )
    val colors = palette[abs(name.hashCode()) % palette.size]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            initialsOf(name),
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (size.value * 0.36f).sp
        )
    }
}

/** Small metric tile used on home / profile / dashboards. */
@Composable
fun StatTile(
    label: String,
    value: String,
    glyph: String,
    color: Color,
    modifier: Modifier = Modifier,
    hint: String? = null
) {
    FsCard(modifier = modifier, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Text(glyph, fontSize = 16.sp, color = color) }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    value,
                    style = MaterialTheme.typography.titleLarge,
                    color = Navy,
                    maxLines = 1
                )
                Text(label, style = MaterialTheme.typography.labelSmall, color = Info, maxLines = 1)
            }
        }
        if (!hint.isNullOrBlank()) {
            Text(hint, style = MaterialTheme.typography.labelSmall, color = Info, maxLines = 1)
        }
    }
}

/** Generic list row card: leading icon/avatar, two lines of text, trailing slot. */
@Composable
fun ListCard(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    meta: String? = null
) {
    FsCard(modifier = modifier, onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Navy,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Info,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!meta.isNullOrBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = Primary, maxLines = 2)
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
    }
}

/* ============================================================= buttons */

@Composable
fun FsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    kind: String = "primary",
    glyph: String? = null
) {
    val shape = RoundedCornerShape(14.dp)
    when (kind) {
        "outline" -> OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            modifier = modifier.height(48.dp)
        ) { ButtonLabel(text, glyph, if (enabled) Navy else Info) }
        "danger" -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
            modifier = modifier.height(48.dp)
        ) { ButtonLabel(text, glyph, Color.White) }
        "soft" -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = PrimarySoft, contentColor = Navy),
            modifier = modifier.height(48.dp)
        ) { ButtonLabel(text, glyph, Navy) }
        else -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Color.White),
            modifier = modifier.height(48.dp)
        ) { ButtonLabel(text, glyph, Color.White) }
    }
}

@Composable
private fun ButtonLabel(text: String, glyph: String?, color: Color) {
    if (glyph != null) {
        Text(glyph, fontSize = 15.sp, color = color)
        Spacer(Modifier.width(6.dp))
    }
    Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
}

/* ================================================================ tabs */

/** Segmented-like tab strip (scrolls horizontally when long). */
@Composable
fun TabsBar(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val state = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .horizontalScroll(state),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tabs.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) Navy else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) Color.White else Info,
                    maxLines = 1
                )
            }
        }
    }
}

/** Animated content switcher (fade + slide) used between pages and tabs. */
@Composable
fun <T> AnimatedSwitch(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = target,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 }) togetherWith
                (fadeOut(tween(140)) + slideOutHorizontally(tween(200)) { -it / 12 })
        },
        label = "switch",
        modifier = modifier
    ) { value -> content(value) }
}

/* =============================================================== input */

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "بحث...",
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = Info.copy(alpha = 0.7f)) },
        leadingIcon = { Text("🔍", fontSize = 14.sp) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    )
}

/* ============================================================== states */

@Composable
fun LoadingBox(modifier: Modifier = Modifier, label: String = "جاري التحميل...") {
    Column(
        modifier = modifier.fillMaxWidth().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CircularProgressIndicator(color = Gold, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = Info)
    }
}

@Composable
fun EmptyBox(
    title: String,
    message: String? = null,
    glyph: String = "📭",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(glyph, fontSize = 34.sp)
        Text(title, style = MaterialTheme.typography.titleMedium, color = Navy, textAlign = TextAlign.Center)
        if (!message.isNullOrBlank()) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = Info, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun ErrorBox(message: String, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    FsCard(modifier = modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⚠️", fontSize = 20.sp)
            Spacer(Modifier.width(10.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = Danger, modifier = Modifier.weight(1f))
        }
        if (onRetry != null) {
            Spacer(Modifier.height(4.dp))
            FsButton("إعادة المحاولة", onRetry, kind = "soft", modifier = Modifier.fillMaxWidth())
        }
    }
}

/* =============================================================== sheet */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = Navy, modifier = Modifier.weight(1f))
                RoundGlyph("✕", onClick = onDismiss, size = 32.dp)
            }
            content()
        }
    }
}

/** One field of the generic form sheet. */
data class FormField(
    val key: String,
    val label: String,
    val initial: String = "",
    val multiline: Boolean = false,
    val number: Boolean = false,
    val options: List<Pair<String, String>>? = null,
    val hint: String? = null
)

/** Bottom-sheet form: text fields + optional chip pickers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    title: String,
    fields: List<FormField>,
    submitLabel: String = "حفظ",
    onDismiss: () -> Unit,
    onSubmit: (Map<String, String>) -> Unit
) {
    val values = remember(fields) {
        androidx.compose.runtime.mutableStateMapOf<String, String>().apply {
            fields.forEach { put(it.key, it.initial) }
        }
    }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = Navy, modifier = Modifier.weight(1f))
                RoundGlyph("✕", onClick = onDismiss, size = 32.dp)
            }
            fields.forEach { field ->
                val current = values[field.key].orEmpty()
                if (field.options != null) {
                    Text(field.label, style = MaterialTheme.typography.labelLarge, color = Navy)
                    ChipRow {
                        field.options.forEach { (value, label) ->
                            FsChip(label, current == value, { values[field.key] = value })
                        }
                    }
                    if (!field.hint.isNullOrBlank()) {
                        Text(field.hint, style = MaterialTheme.typography.labelSmall, color = Info)
                    }
                } else {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { values[field.key] = it },
                        label = { Text(field.label) },
                        placeholder = field.hint?.let { { Text(it) } },
                        singleLine = !field.multiline,
                        minLines = if (field.multiline) 3 else 1,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (field.number) KeyboardType.Number else KeyboardType.Text
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            FsButton(
                submitLabel,
                onClick = { onSubmit(values.toMap()) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "تأكيد",
    danger: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = Navy) },
        text = { Text(message, color = Info) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (danger) Danger else Navy, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", color = Info) } }
    )
}

