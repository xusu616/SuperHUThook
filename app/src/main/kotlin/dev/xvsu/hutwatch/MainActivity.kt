package dev.xvsu.hutwatch

import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.nuke.ui.NukeDivider
import dev.nuke.ui.NukePageScaffold
import dev.nuke.ui.NukePreferenceRow
import dev.nuke.ui.NukeSettingGroup
import dev.nuke.ui.NukeStatusPill
import dev.nuke.ui.NukeSwitch
import dev.nuke.ui.NukeText
import dev.nuke.ui.NukeTheme
import dev.nuke.ui.NukeThemeConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var revision by mutableIntStateOf(0)
    private val preferences by lazy { modulePreferences() }
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preferences.registerOnSharedPreferenceChangeListener(listener)
        for (host in listOf(HUT, SUPER_HUT)) {
            try {
                packageManager.getApplicationInfo(host, 0)
                grantUriPermission(host, stateUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: PackageManager.NameNotFoundException) {
                // The host may be installed after the module.
            }
        }
        setContent {
            val dark = isSystemInDarkTheme()
            val config = remember(dark) {
                NukeThemeConfig(darkTheme = dark, accent = Color(0xFF91B451),
                    hapticsEnabled = true, immediatePressFeedback = true)
            }
            NukeTheme(config = config) { SettingsPage(revision) }
        }
    }

    @Composable
    private fun SettingsPage(version: Int) {
        val records = remember(version) { hookRecords() }
        val switches = remember(version) {
            Feature.entries.associateWith { preferences.getBoolean(it.key, true) }
        }
        NukePageScaffold(
            title = getString(R.string.app_name),
            onBack = { finish() },
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp)
        ) {
            item(key = "alerts") {
                NukeSettingGroup(title = "热水提醒") {
                    FeatureSwitch("开启热水时提醒", "设备开启成功后显示校园卡余额", Feature.START, switches.getValue(Feature.START))
                    NukeDivider()
                    FeatureSwitch("关闭热水时提醒", "设备关闭成功后显示校园卡余额", Feature.END, switches.getValue(Feature.END))
                }
            }
            item(key = "startup") {
                NukeSettingGroup(title = "智慧工大") {
                    FeatureSwitch("修复小程序启动", "调整原生库加载与重置顺序", Feature.WEEX, switches.getValue(Feature.WEEX))
                }
            }
            for ((host, name) in listOf(HUT to "智慧工大", SUPER_HUT to "SuperHUT")) {
                item(key = "hooks-$host") {
                    NukeSettingGroup(title = "$name · Hook 检测") {
                        records.filter { it.point.host == host }.forEachIndexed { index, record ->
                            if (index > 0) NukeDivider()
                            HookRow(record)
                        }
                    }
                }
            }
            item(key = "diagnostic-help") {
                NukeText(
                    text = "在 LSPosed 中启用模块后，重新打开目标应用。检测记录由目标进程回报，次数累计保存。",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    color = NukeTheme.colors.textSecondary, fontSize = 12, lineHeight = 19
                )
            }
        }
    }

    @Composable
    private fun FeatureSwitch(title: String, description: String, feature: Feature, checked: Boolean) {
        NukePreferenceRow(
            title = title,
            description = description,
            onClick = {},
            trailing = {
                NukeSwitch(
                    checked = checked,
                    modifier = Modifier.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(checked)
                        contentDescription = title
                    },
                    onCheckedChange = { checked ->
                        preferences.edit().putBoolean(feature.key, checked).apply()
                        contentResolver.notifyChange(stateUri.buildUpon().appendPath("settings").build(), null)
                    }
                )
            }
        )
    }

    @Composable
    private fun HookRow(record: HookRecord) {
        val colors = NukeTheme.colors
        val state = when {
            record.error != null -> "适配失败"
            record.hits > 0 -> "已触发 ${record.hits}"
            record.installedAt > 0 -> "已挂钩"
            else -> "待检测"
        }
        val detail = when {
            record.error != null -> record.error
            record.lastHitAt > 0 -> "最近触发 ${formatTime(record.lastHitAt)}"
            record.installedAt > 0 -> "最近加载 ${formatTime(record.installedAt)}"
            else -> "等待目标应用回报"
        }
        NukePreferenceRow(
            title = record.point.title,
            description = "${record.point.method}\n$detail",
            trailing = {
                NukeStatusPill(text = state,
                    color = if (record.installedAt > 0 && record.error == null) Color(0xFF91B451) else colors.textSecondary)
            }
        )
    }

    override fun onResume() {
        super.onResume()
        revision++
    }

    override fun onDestroy() {
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
        super.onDestroy()
    }
}

private fun formatTime(time: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(time))
