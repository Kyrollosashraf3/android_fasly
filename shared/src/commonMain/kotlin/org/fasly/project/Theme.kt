package org.fasly.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.fasly.project.auth.ClassOption

/* ----------------------------------------------------------- palette */
val Navy = Color(0xFF17233F)
val NavyDark = Color(0xFF0C1528)
val NavySoft = Color(0xFF24365F)
val NavyLine = Color(0xFFE2E7F2)
val Gold = Color(0xFFF4C430)
val GoldSoft = Color(0xFFFDF4D7)
val PageBackground = Color(0xFFF3F5FA)
val Success = Color(0xFF1E7D5C)
val SuccessSoft = Color(0xFFE2F4EC)
val Danger = Color(0xFFC0392B)
val DangerSoft = Color(0xFFFBE7E4)
val Info = Color(0xFF5A6A88)
val Primary = Color(0xFF23478F)
val PrimarySoft = Color(0xFFE7EEFB)
val Purple = Color(0xFF6B4BB8)
val Teal = Color(0xFF0E7C86)
val Orange = Color(0xFFD9772B)
val Pink = Color(0xFFB83A6A)

/** Gradient pairs used by the "poster" cards (same idea as the web app). */
val PosterGradients: List<List<Color>> = listOf(
    listOf(Color(0xFF1D3266), Color(0xFF3E6BC4)),
    listOf(Color(0xFF5B2E91), Color(0xFF9A6BD8)),
    listOf(Color(0xFF0B5E59), Color(0xFF22A196)),
    listOf(Color(0xFF8C4A14), Color(0xFFE09A34)),
    listOf(Color(0xFF7C2342), Color(0xFFCE567A)),
    listOf(Color(0xFF224B7E), Color(0xFF4E8AD4)),
    listOf(Color(0xFF3D4A12), Color(0xFF8CA532)),
    listOf(Color(0xFF7A2E1F), Color(0xFFD9613F)),
)

private val FsColors = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    primaryContainer = PrimarySoft,
    onPrimaryContainer = Navy,
    secondary = Gold,
    onSecondary = NavyDark,
    secondaryContainer = GoldSoft,
    onSecondaryContainer = Navy,
    tertiary = Teal,
    background = PageBackground,
    onBackground = Navy,
    surface = Color.White,
    onSurface = Navy,
    surfaceVariant = Color(0xFFEDF0F7),
    onSurfaceVariant = Info,
    outline = Color(0xFFC9D0DE),
    outlineVariant = NavyLine,
    error = Danger,
    onError = Color.White,
    errorContainer = DangerSoft,
    onErrorContainer = Danger,
)

private val FsTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp, lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp, lineHeight = 32.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 20.sp, lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 18.sp, lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 16.sp, lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp, lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp, lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp, lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 11.sp, lineHeight = 15.sp
    ),
)

private val FsShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

@Composable
fun FaslyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FsColors,
        typography = FsTypography,
        shapes = FsShapes,
        content = content
    )
}

/* ------------------------------------------- compatibility helpers */
/** Small coloured message strip (error / success / info). */
@Composable
internal fun MessageBanner(message: String, color: Color) {
    Surface(color = color.copy(alpha = 0.10f), modifier = Modifier.fillMaxWidth()) {
        Text(
            message,
            color = color,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

/** Simple radio list of the classes the login may open. */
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
                        option.academicYear?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = Info)
                        }
                    }
                }
            }
        }
    }
}
