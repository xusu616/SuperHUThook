package dev.xvsu.hutwatch

import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import dev.nuke.ui.NukeDivider
import dev.nuke.ui.NukePageScaffold
import dev.nuke.ui.NukePreferenceRow
import dev.nuke.ui.NukeSettingGroup
import dev.nuke.ui.NukeStatusPill
import dev.nuke.ui.NukeText
import dev.nuke.ui.NukeTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun HookDetailsScreen(records: List<HookRecord>, section: String, category: String,
    host: String?, onBack: () -> Unit) {
    val content = section == "hooks"
    val visible = records.filter { record ->
        (!content || record.point.host == host) && when (category) {
            "classes", "methods" -> record.point != HookPoint.BALANCE
            "interfaces" -> record.point == HookPoint.BALANCE
            "installed" -> record.installedAt > 0
            "triggered" -> record.hits > 0
            "errors" -> record.error != null
            else -> false
        }
    }
    NukePageScaffold(title = when {
        !content -> "检测结果"
        host == HUT -> "智慧工大 Hook 内容"
        else -> "超级工大 Hook 内容"
    }, onBack = { onBack() },
        contentPadding = PaddingValues(18.dp, 4.dp, 18.dp, 24.dp)) {
        for ((host, name) in listOf(HUT to "智慧工大", SUPER_HUT to "SuperHUT")) {
            val hostRecords = visible.filter { it.point.host == host }
            if (hostRecords.isNotEmpty()) item(key = host) {
                NukeSettingGroup(title = name) {
                    for ((index, record) in hostRecords.withIndex()) {
                        if (index > 0) NukeDivider()
                        if (content) {
                            NukePreferenceRow(title = record.point.title, description =
                                if (category == "classes") record.point.hookedTypes.joinToString("\n") else record.point.method)
                        } else ResultRow(record, category)
                    }
                }
            }
        }
        if (visible.isEmpty()) item(key = "empty") {
            NukeSettingGroup(title = null) {
                NukePreferenceRow(title = when (category) {
                    "errors" -> "暂无异常记录"
                    "triggered" -> "暂无触发记录"
                    else -> if (content) "当前分类暂无适配项" else "等待目标应用回报"
                }, description = if (content) "本宿主当前没有该类型的适配项" else "记录由实际宿主进程回报")
            }
        }
    }
}

/** Lives outside NavHost destinations so one indicator survives all category changes. */
@Composable
internal fun HookCategoryNavigation(section: String, category: String, onCategory: (String) -> Unit) {
    val tabs = if (section == "hooks") listOf("classes" to "类", "methods" to "方法", "interfaces" to "接口")
        else listOf("installed" to "已挂钩", "triggered" to "已触发", "errors" to "异常")
    val index = tabs.indexOfFirst { it.first == category }
    require(index >= 0)
    // These are the local NUKE AAR's SettingGroupOffsetAnimation parameters.
    val position by animateFloatAsState(index.toFloat(), spring(dampingRatio = .5f, stiffness = 400f),
        label = "Hook 分类指示块位置")
    val stretch = remember { Animatable(.82f) }
    LaunchedEffect(index) {
        stretch.animateTo(1f, spring(dampingRatio = .5f, stiffness = 400f), initialVelocity = 3f)
    }
    val colors = NukeTheme.colors
    Box(Modifier.fillMaxWidth().background(colors.background).navigationBarsPadding().padding(18.dp, 10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(colors.surface).padding(4.dp)) {
            val segment = maxWidth / tabs.size
            Box(Modifier.offset { IntOffset((segment.toPx() * position).roundToInt(), 0) }
                .width(segment).height(48.dp).graphicsLayer { scaleX = stretch.value }
                .background(Color(0xFF91B451).copy(alpha = .22f), RoundedCornerShape(18.dp)))
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                for ((route, label) in tabs) {
                    Box(Modifier.weight(1f).height(48.dp).selectable(selected = route == category, role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        onClick = { if (route != category) onCategory(route) }), contentAlignment = Alignment.Center) {
                        NukeText(label, fontSize = 14, lineHeight = 20, color = colors.textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(record: HookRecord, category: String) {
    val detail = when (category) {
        "installed" -> "最近加载 ${formatTime(record.installedAt)}"
        "triggered" -> "最近触发 ${formatTime(record.lastHitAt)}"
        else -> record.error.orEmpty()
    }
    NukePreferenceRow(title = record.point.title, description = detail, trailing = {
        NukeStatusPill(text = when (category) {
            "installed" -> "已挂钩"
            "triggered" -> "${record.hits} 次"
            else -> "适配失败"
        }, color = if (category == "errors") NukeTheme.colors.textSecondary else Color(0xFF91B451))
    })
}

private val HookPoint.hookedTypes: List<String> get() = when (this) {
    HookPoint.WEB -> listOf("android.webkit.WebView", "android.webkit.WebViewClient")
    HookPoint.RESULT -> listOf("androidx.webkit.WebViewCompat.WebMessageListener")
    HookPoint.DEVICE_CODE -> listOf("androidx.webkit.JavaScriptReplyProxy")
    HookPoint.FLUTTER -> listOf("io.flutter.view.AccessibilityBridge", "io.flutter.embedding.engine.systemchannels.AccessibilityChannel")
    HookPoint.WEEX -> listOf("com.taobao.weex.bridge.WXBridgeManager")
    HookPoint.BALANCE -> emptyList()
}

private fun formatTime(time: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(time))
