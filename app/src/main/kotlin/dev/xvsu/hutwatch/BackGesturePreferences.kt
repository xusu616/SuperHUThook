package dev.xvsu.hutwatch

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.nuke.ui.NukeDivider
import dev.nuke.ui.NukePreferenceRow
import dev.nuke.ui.NukeSettingGroup
import dev.nuke.ui.NukeSwitch
import dev.nuke.ui.NukeText
import dev.nuke.ui.NukeTheme
import kotlin.math.roundToInt

private const val MAX_STRENGTH = 5

internal class BackGesturePreferences(private val prefs: SharedPreferences) {
    var enabled by mutableStateOf(prefs.getBoolean("predictive_back", true))
        private set
    var strength by mutableIntStateOf(prefs.getInt("back_strength", 3))
        private set

    fun updateEnabled(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean("predictive_back", value).apply()
    }

    fun updateStrength(value: Int) {
        if (value == strength) return
        strength = value
        prefs.edit().putInt("back_strength", value).apply()
    }

    // At the middle step the settings page travels its original quarter-screen distance.
    fun backgroundStartX(width: Int): Int = -width * strength / 12
}

@Composable
internal fun BackGesturePreferenceGroup(settings: BackGesturePreferences) {
    NukeSettingGroup(title = "导航") {
        NukePreferenceRow(title = "预测性返回", description = "从详情页侧滑时预览设置页", trailing = {
            NukeSwitch(checked = settings.enabled, onCheckedChange = settings::updateEnabled,
                modifier = Modifier.semantics {
                    role = Role.Switch
                    contentDescription = "预测性返回"
                    toggleableState = ToggleableState(settings.enabled)
                })
        })
        if (settings.enabled) {
            NukeDivider()
            val colors = NukeTheme.colors
            Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 18.dp, top = 10.dp, bottom = 6.dp)) {
                NukeText("背景跟随强度　${settings.strength} / $MAX_STRENGTH", color = colors.textSecondary,
                    fontSize = 14, lineHeight = 20)
                Slider(value = settings.strength.toFloat(), onValueChange = { settings.updateStrength(it.roundToInt()) },
                    valueRange = 1f..MAX_STRENGTH.toFloat(), steps = MAX_STRENGTH - 2,
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = "背景跟随强度"
                        stateDescription = "第 ${settings.strength} 档，共 $MAX_STRENGTH 档"
                    },
                    colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.border, inactiveTickColor = colors.textSecondary,
                        activeTickColor = colors.surface))
            }
        }
    }
}
