package org.fasly.project

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Flat 2D line icons used by the native app. Every icon is 24x24, stroke only
 * and takes its colour from the caller (no coloured emoji).
 */
object FsIcons {
    private fun lineIcon(name: String, path: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            addPath(
                pathData = addPathNodes(path),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }.build()

    val Eye: ImageVector by lazy {
        lineIcon(
            "eye",
            "M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12ZM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z"
        )
    }

    val Pin: ImageVector by lazy {
        lineIcon(
            "pin",
            "M12 21s6.5-6.2 6.5-11a6.5 6.5 0 1 0-13 0C5.5 14.8 12 21 12 21ZM12 12.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5Z"
        )
    }

    val Phone: ImageVector by lazy {
        lineIcon(
            "phone",
            "M7.5 3.5h-3A1.5 1.5 0 0 0 3 5c0 8.8 7.2 16 16 16a1.5 1.5 0 0 0 1.5-1.5v-3l-4.5-1.5-2 2a13.4 13.4 0 0 1-6.5-6.5l2-2L7.5 3.5Z"
        )
    }

    val WhatsApp: ImageVector by lazy {
        lineIcon(
            "whatsapp",
            "M12 3.2A8.8 8.8 0 0 0 3.2 12c0 1.6.4 3 1.2 4.3L3.2 20.8l4.5-1.2a8.8 8.8 0 0 0 4.3 1.2 8.8 8.8 0 0 0 8.8-8.8A8.8 8.8 0 0 0 12 3.2ZM9 8.1c.2-.4.4-.4.6-.4h.4c.2 0 .4 0 .5.3l.7 1.7c0 .2 0 .4-.2.5l-.5.6c.4.9 1.1 1.6 2 2l.6-.6c.2-.2.3-.2.5-.1l1.7.7c.2.1.3.2.3.4v.5c0 .3-.2.5-.5.6-1.7.6-3.6-.1-5-1.5-1.4-1.4-2.1-3.3-1.4-5 .1-.3.2-.5.3-.7Z"
        )
    }

    val Calendar: ImageVector by lazy {
        lineIcon(
            "calendar",
            "M7 3v3M17 3v3M3.5 9.5h17M5 6h14a1.5 1.5 0 0 1 1.5 1.5v11A1.5 1.5 0 0 1 19 20H5a1.5 1.5 0 0 1-1.5-1.5v-11A1.5 1.5 0 0 1 5 6ZM8.5 14l2.2 2.2 4.3-4.4"
        )
    }
}

/** Round icon-only button drawn from a flat vector icon. */
@Composable
fun IconGlyph(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = Navy,
    bg: Color = PrimarySoft,
    size: Dp = 38.dp
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, spring(stiffness = 600f), label = "iconGlyph")
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(bg)
            .semantics { contentDescription = label }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}
