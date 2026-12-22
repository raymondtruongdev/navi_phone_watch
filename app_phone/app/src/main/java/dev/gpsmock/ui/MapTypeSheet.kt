package dev.gpsmock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapTypeSheet(selected: MapType, onSelect: (MapType) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Text("Loại bản đồ", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceAround) {
                MapType.entries.forEach { type ->
                    val active = type == selected
                    val shape = RoundedCornerShape(14.dp)
                    val accent = Color(0xFF17727A)
                    Column(
                        Modifier.clickable { onSelect(type) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(
                            Modifier
                                .size(64.dp)
                                .border(if (active) 3.dp else 0.dp, if (active) accent else Color.Transparent, shape)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(11.dp)),
                        ) { thumbnail(type) }
                        Text(
                            type.label,
                            Modifier.padding(top = 6.dp),
                            color = if (active) accent else MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

/** A tiny drawing that hints at what each map looks like. */
private fun DrawScope.thumbnail(type: MapType) {
    val w = size.width
    val h = size.height
    fun curve(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) = Path().apply {
        moveTo(x0 * w, y0 * h)
        quadraticTo(x1 * w, y1 * h, x2 * w, y2 * h)
    }
    val road = curve(0f, 0.85f, 0.45f, 0.5f, 1f, 0.2f)
    when (type) {
        MapType.DEFAULT -> {
            drawRect(Color(0xFFF2F0EA))
            drawCircle(Color(0xFFA9D3F5), w * 0.55f, Offset(0f, 0f))
            drawPath(curve(0.55f, 1f, 0.6f, 0.6f, 1f, 0.5f), Color(0xFFB7DFB0), style = Stroke(w * 0.18f))
            drawPath(road, Color(0xFF7D93B0), style = Stroke(w * 0.08f))
        }
        MapType.SATELLITE -> {
            drawRect(Color(0xFF3F5A3C))
            drawCircle(Color(0xFF5C6B4A), w * 0.35f, Offset(w * 0.8f, h * 0.8f))
            drawCircle(Color(0xFF2E4230), w * 0.3f, Offset(w * 0.15f, h * 0.2f))
            drawPath(road, Color(0xFF8A8D91), style = Stroke(w * 0.26f))
            drawPath(road, Color.White, style = Stroke(w * 0.03f))
        }
        MapType.ROADS -> {
            drawRect(Color(0xFFF1F0EC))
            drawPath(curve(0f, 0.25f, 0.5f, 0.45f, 1f, 0.8f), Color.White, style = Stroke(w * 0.14f))
            drawPath(curve(0.3f, 0f, 0.2f, 0.6f, 0.45f, 1f), Color.White, style = Stroke(w * 0.1f))
            drawPath(road, Color(0xFFFFD873), style = Stroke(w * 0.14f))
        }
    }
}
