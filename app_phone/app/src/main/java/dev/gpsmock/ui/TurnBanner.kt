package dev.gpsmock.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gpsmock.R
import dev.gpsmock.core.Maneuver
import dev.gpsmock.core.Turn
import dev.gpsmock.core.distanceLabel
import dev.gpsmock.core.instruction

private val Green = Color(0xFF0B6E4F)

/**
 * The green panel of a navigation app: the next turn, how far off it is, and where it leads. A [message]
 * such as "recalculating" takes the place of the turn.
 */
@Composable
fun TurnBanner(next: Maneuver?, metres: Double, modifier: Modifier = Modifier, message: String? = null) {
    Surface(
        modifier.fillMaxWidth().padding(8.dp),
        color = Green,
        contentColor = Color.White,
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TurnIcon(if (message != null && next?.turn != Turn.ARRIVE) null else next?.turn, Modifier.size(48.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                when {
                    message != null -> Text(message, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    next != null -> {
                        Text(distanceLabel(metres), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(next.instruction(), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    else -> Text("Đang dẫn đường", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** One arrow, turned to point the way of the turn. */
@Composable
private fun TurnIcon(turn: Turn?, modifier: Modifier) {
    val (icon, angle) = when (turn) {
        Turn.ROUNDABOUT -> R.drawable.ic_roundabout to 0f
        Turn.ARRIVE -> R.drawable.ic_flag to 0f
        Turn.SLIGHT_RIGHT -> R.drawable.ic_arrow_up to 45f
        Turn.RIGHT -> R.drawable.ic_arrow_up to 90f
        Turn.SHARP_RIGHT -> R.drawable.ic_arrow_up to 135f
        Turn.UTURN -> R.drawable.ic_arrow_up to 180f
        Turn.SHARP_LEFT -> R.drawable.ic_arrow_up to -135f
        Turn.LEFT -> R.drawable.ic_arrow_up to -90f
        Turn.SLIGHT_LEFT -> R.drawable.ic_arrow_up to -45f
        else -> R.drawable.ic_arrow_up to 0f
    }
    Icon(painterResource(icon), null, modifier.rotate(angle), tint = Color.White)
}
