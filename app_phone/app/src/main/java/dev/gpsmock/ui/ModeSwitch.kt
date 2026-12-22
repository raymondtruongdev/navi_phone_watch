package dev.gpsmock.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Amber = Color(0xFFF9A825)
private val Brown = Color(0xFF3E2723)

/**
 * The switch between the ordinary map and the fake location, always on screen so the mode is never in doubt:
 * plain and white while off, amber while on.
 */
@Composable
fun ModeSwitch(mock: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier,
        shape = CircleShape,
        color = if (mock) Amber else Color.White,
        shadowElevation = 4.dp,
    ) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (mock) "GIẢ LẬP" else "Giả lập",
                color = if (mock) Brown else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (mock) FontWeight.Bold else FontWeight.Medium,
            )
            Switch(
                checked = mock,
                onCheckedChange = onChange,
                enabled = enabled,
                modifier = Modifier.padding(start = 8.dp),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Amber,
                    checkedTrackColor = Brown,
                    checkedBorderColor = Brown,
                ),
            )
        }
    }
}
