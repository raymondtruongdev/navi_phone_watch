package dev.gpsmock.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gpsmock.R

private val Panel = Color(0xFF1C1F24)
private val Muted = Color(0xFFB0B7C0)

/** The dark bar of a navigation app: a few figures about the trip, and a button to end it. */
@Composable
fun NavBar(
    stats: List<Pair<String, String>>,
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
    onStop: () -> Unit,
    expandable: Boolean = true,
) {
    Surface(
        Modifier.fillMaxWidth(),
        color = Panel,
        contentColor = Color.White,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            if (expandable) Box(
                Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Thu gọn" else "Mở rộng") { onExpand(!expanded) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(28.dp).rotate(if (expanded) 180f else 0f), tint = Muted)
            } else Spacer(Modifier.size(12.dp))
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                    stats.forEach { (value, label) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                value,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            Text(label, color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                IconButton(onClick = onStop) { Icon(painterResource(R.drawable.ic_close), "Dừng", tint = Color.White) }
            }
        }
    }
}

/** The name of the street the marker is on, floating above [NavBar]. */
@Composable
fun StreetChip(name: String, modifier: Modifier = Modifier) {
    Surface(modifier.padding(bottom = 12.dp), color = Panel, contentColor = Color.White, shape = CircleShape, shadowElevation = 6.dp) {
        Text(
            name,
            Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The clock time of arriving [seconds] from now. */
internal fun arrivalClock(seconds: Double): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(System.currentTimeMillis() + (seconds * 1000).toLong()))

internal fun durationLabel(seconds: Double): String {
    val minutes = Math.round(seconds / 60).toInt()
    return if (minutes < 60) "$minutes phút" else "${minutes / 60} giờ ${minutes % 60} phút"
}
