package dev.gpsmock.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** A round button floating over the map. */
@Composable
fun MapButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    primary: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
    rotation: Float = 0f,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = when {
            !enabled -> colors.surfaceVariant
            primary -> Color(0xFF17727A)
            else -> Color.White
        },
        contentColor = when {
            !enabled -> colors.outline
            primary -> Color.White
            danger -> Color(0xFFD93025)
            else -> Color(0xFF1565C0)
        },
        shadowElevation = 4.dp,
        modifier = Modifier.size(52.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), description, Modifier.rotate(rotation)) }
    }
}

/** The grip and summary of the control sheet: tap it, or swipe it up or down. */
@Composable
fun SheetHeader(expanded: Boolean, onExpand: (Boolean) -> Unit, content: @Composable () -> Unit) {
    var dragged = 0f
    Column(
        Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged < -20) onExpand(true) else if (dragged > 20) onExpand(false) },
                ) { _, amount -> dragged += amount }
            }
            .clickable(onClickLabel = if (expanded) "Thu gọn" else "Mở rộng") { onExpand(!expanded) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier.align(Alignment.CenterHorizontally)
                .size(width = 36.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
        Box(Modifier.padding(top = 8.dp)) { content() }
    }
}

@Composable
fun TabLabel(text: String) = Text(text, style = MaterialTheme.typography.labelMedium)
