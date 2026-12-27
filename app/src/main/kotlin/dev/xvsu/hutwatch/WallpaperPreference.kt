package dev.xvsu.hutwatch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nuke.ui.NukeDivider
import dev.nuke.ui.NukePreferenceRow
import dev.nuke.ui.NukeText
import dev.nuke.ui.NukeTheme
import kotlin.math.roundToInt

@Composable
internal fun WallpaperPreference(hasImage: Boolean, opacity: Int, nightEnabled: Boolean, nightScrim: Int,
    pick: () -> Unit, remove: () -> Unit, savePercent: (String, Int) -> Unit) {
    val colors = NukeTheme.colors
    NukePreferenceRow(title = "背景图片", description = if (hasImage) "已设置，点按更换" else "选择一张图片替换页面白底",
        onClick = { pick() }, trailing = { NukeText("›", fontSize = 24, lineHeight = 28, color = colors.textSecondary) })
    WallpaperOptions(visible = hasImage) {
        Column {
            NukeDivider()
            PercentSlider("图片不透明度", opacity) { savePercent(WALLPAPER_OPACITY, it) }
            WallpaperOptions(visible = nightEnabled) {
                Column {
                    NukeDivider()
                    PercentSlider("夜间暗色遮罩", nightScrim, "仅系统夜间生效，数值越大，图片越暗。") {
                        savePercent(WALLPAPER_NIGHT_SCRIM, it)
                    }
                }
            }
            NukePreferenceRow(title = "移除背景图片", onClick = { remove() })
        }
    }
}

@Composable
private fun WallpaperOptions(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible,
        enter = expandVertically(spring(dampingRatio = .5f, stiffness = 400f), expandFrom = Alignment.Top),
        exit = shrinkVertically(spring(dampingRatio = .5f, stiffness = 400f), shrinkTowards = Alignment.Top)) {
        content()
    }
}

@Composable
private fun PercentSlider(title: String, saved: Int, description: String? = null, save: (Int) -> Unit) {
    var value by remember(saved) { mutableIntStateOf(saved) }
    val colors = NukeTheme.colors
    Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 18.dp, top = 12.dp)) {
        NukeText("$title　$value%", fontSize = 14, lineHeight = 20, color = colors.textPrimary)
        if (description != null) NukeText(description, fontSize = 12, lineHeight = 18, color = colors.textSecondary)
        Slider(value = value.toFloat(), onValueChange = { value = it.roundToInt() },
            onValueChangeFinished = { save(value) }, valueRange = 0f..100f,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
            colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent,
                inactiveTrackColor = colors.border))
    }
}
