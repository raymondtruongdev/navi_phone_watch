package dev.gpsmock.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.gpsmock.R
import dev.gpsmock.core.RepeatMode
import dev.gpsmock.data.Profile
import dev.gpsmock.sim.SimSettings
import kotlin.math.roundToInt

data class Preset(val label: String, val speed: Double, val profile: Profile, @DrawableRes val icon: Int)

val presets = listOf(
    Preset("Đi bộ", 5.0, Profile.FOOT, R.drawable.ic_walk),
    Preset("Mô tô", 35.0, Profile.MOTO, R.drawable.ic_moto),
    Preset("Ô tô", 40.0, Profile.CAR, R.drawable.ic_car),
)

private const val MIN_SPEED = 1.0
private const val MAX_SPEED = 120.0

/** The body of the control sheet: vehicle, speed, repeat mode and switches. */
@Composable
fun ControlPanel(
    selected: Profile?,
    onPreset: (Preset) -> Unit,
    settings: SimSettings,
    onSettings: (SimSettings) -> Unit,
    followRoads: Boolean,
    onFollowRoads: (Boolean) -> Unit,
    canChangeRoads: Boolean,
    follow: Boolean,
    onFollow: (Boolean) -> Unit,
) {
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Choices(presets, { it.profile == selected }, onPreset) { preset ->
            Icon(painterResource(preset.icon), null, Modifier.size(18.dp))
            Text("  ${preset.label}")
        }

        SpeedControl(settings.speedKmh) { onSettings(settings.copy(speedKmh = it)) }

        val modes = listOf(RepeatMode.ONCE to "Một lượt", RepeatMode.LOOP to "Lặp lại", RepeatMode.ROUND_TRIP to "Khứ hồi")
        Choices(modes, { it.first == settings.repeat }, { onSettings(settings.copy(repeat = it.first)) }) { Text(it.second) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tile = Modifier.weight(1f)
            Toggle(R.drawable.ic_route, "Bám đường", followRoads, onFollowRoads, tile, canChangeRoads)
            Toggle(R.drawable.ic_my_location, "Sai số GPS", settings.jitter, { onSettings(settings.copy(jitter = it)) }, tile)
            Toggle(R.drawable.ic_follow, "Theo dõi", follow, onFollow, tile)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choices(options: List<T>, isSelected: (T) -> Boolean, onSelect: (T) -> Unit, label: @Composable (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = isSelected(option),
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = {},
                label = { Row(verticalAlignment = Alignment.CenterVertically) { label(option) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedControl(speed: Double, onSpeed: (Double) -> Unit) {
    fun set(value: Double) = onSpeed(value.coerceIn(MIN_SPEED, MAX_SPEED))
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = { set(speed - 1) }, enabled = speed > MIN_SPEED) {
                Icon(painterResource(R.drawable.ic_remove), "Giảm tốc độ")
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                Text(
                    "${speed.roundToInt()}",
                    Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    " km/h",
                    Modifier.alignByBaseline(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            FilledTonalIconButton(onClick = { set(speed + 1) }, enabled = speed < MAX_SPEED) {
                Icon(painterResource(R.drawable.ic_add), "Tăng tốc độ")
            }
        }
        Slider(
            value = speed.toFloat(),
            onValueChange = { set(it.roundToInt().toDouble()) },
            valueRange = MIN_SPEED.toFloat()..MAX_SPEED.toFloat(),
            modifier = Modifier.height(32.dp),
            thumb = {
                Surface(
                    Modifier.size(22.dp), shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary, shadowElevation = 3.dp,
                ) {}
            },
            track = {
                SliderDefaults.Track(it, Modifier.height(4.dp), thumbTrackGapSize = 0.dp, drawStopIndicator = null)
            },
        )
    }
}

@Composable
private fun Toggle(
    @DrawableRes icon: Int,
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (checked) colors.primaryContainer else colors.surfaceVariant,
        contentColor = when {
            !enabled -> colors.outline
            checked -> colors.onPrimaryContainer
            else -> colors.onSurfaceVariant
        },
    ) {
        Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box { Icon(painterResource(icon), null, Modifier.size(20.dp)) }
            Text(label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}
