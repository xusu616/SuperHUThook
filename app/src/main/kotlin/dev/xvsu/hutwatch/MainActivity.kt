package dev.xvsu.hutwatch

import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpOffset
import dev.nuke.ui.NukeDivider
import dev.nuke.ui.NukePageScaffold
import dev.nuke.ui.NukePreferenceRow
import dev.nuke.ui.NukeSettingGroup
import dev.nuke.ui.NukeSwitch
import dev.nuke.ui.NukeText
import dev.nuke.ui.NukeTextField
import dev.nuke.ui.NukeTheme
import dev.nuke.ui.NukeThemeConfig
import dev.nuke.ui.nukeJellyClickable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

class MainActivity : ComponentActivity() {
    private var revision by mutableIntStateOf(0)
    private val preferences by lazy { modulePreferences() }
    private val deviceCodes by lazy { DeviceCodeStore(this) }
    private val backGesture by lazy { BackGesturePreferences(getPreferences(MODE_PRIVATE)) }
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == LOG_LEVEL) updateLogLevel()
        revision++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preferences.registerOnSharedPreferenceChangeListener(listener)
        updateLogLevel()
        grantHostAccess()
        setContent {
            val dark = isSystemInDarkTheme()
            val config = remember(dark) {
                NukeThemeConfig(darkTheme = dark, accent = Color(0xFF91B451),
                    hapticsEnabled = true, immediatePressFeedback = true)
            }
            NukeTheme(config = config) { ModulePages() }
        }
    }

    @Composable
    private fun ModulePages() {
        val nav = rememberNavController()
        fun backToSettings() {
            nav.popBackStack("settings", false)
        }
        NavHost(navController = nav, startDestination = "settings", modifier = Modifier.fillMaxSize(),
            enterTransition = { pageSlideIn(1) },
            exitTransition = { pageSlideOut(1) },
            popEnterTransition = {
                slideInHorizontally(tween(160, easing = LinearEasing)) { width ->
                    if (backGesture.enabled) backGesture.backgroundStartX(width) else -width / 4
                }
            },
            popExitTransition = {
                slideOutHorizontally(tween(160, easing = LinearEasing)) { it }
            }) {
            composable("settings") {
                SettingsPage(revision) { route -> nav.navigate(route) { launchSingleTop = true } }
            }
            composable("hooks/{host}/{category}") { page ->
                val host = when (page.arguments?.getString("host")) {
                    "hut" -> HUT
                    "super" -> SUPER_HUT
                    else -> error("未知的 Hook 宿主路由")
                }
                DetailDestination(host, requireNotNull(page.arguments?.getString("category")), ::backToSettings)
            }
            composable("results/{category}") { page ->
                DetailDestination(null, requireNotNull(page.arguments?.getString("category")), ::backToSettings)
            }
        }
    }

    @Composable
    private fun DetailDestination(host: String?, initialCategory: String, onBack: () -> Unit) {
        HookDetailsPage(remember(revision) { hookRecords() }, host, initialCategory, onBack)
        // With previews enabled NavHost owns progress, cancellation and the final pop.
        BackHandler(enabled = !backGesture.enabled, onBack = onBack)
    }

    @Composable
    private fun SettingsPage(version: Int, openDetails: (String) -> Unit) {
        val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) WallpaperStore.replace(this, uri)
        }
        val switches = remember(version) {
            Feature.entries.associateWith { preferences.getBoolean(it.key, it.defaultEnabled) }
        }
        val hasWallpaper = preferences.contains(WALLPAPER)
        val opacity = preferences.getInt(WALLPAPER_OPACITY, DEFAULT_OPACITY)
        val nightScrim = preferences.getInt(WALLPAPER_NIGHT_SCRIM, DEFAULT_NIGHT_SCRIM)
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
                    FeatureSwitch("显示校园卡余额", "热水页显示可编辑的余额浮层，进出时刷新",
                        Feature.HUT_BALANCE, switches.getValue(Feature.HUT_BALANCE))
                    NukeDivider()
                    FeatureSwitch("小程序启动优化", "原生库就绪后再重置 Weex，关闭后使用智慧工大原有的启动顺序",
                        Feature.WEEX, switches.getValue(Feature.WEEX))
                    NukeDivider()
                    FeatureSwitch("关闭服务中心手势刷新", "保留列表滑动，停用服务中心边缘上拉及下拉刷新",
                        Feature.DISABLE_SERVICE_REFRESH, switches.getValue(Feature.DISABLE_SERVICE_REFRESH))
                    NukeDivider()
                    DeviceCodePreference(version)
                    NukeDivider()
                    FeatureSwitch("自动填入设备码", "进入热水首页时填入已保存的六码，默认关闭",
                        Feature.AUTO_DEVICE_CODE, switches.getValue(Feature.AUTO_DEVICE_CODE))
                }
            }
            item(key = "hut-appearance") {
                NukeSettingGroup(title = "智慧工大外观") {
                    FeatureSwitch("夜间模式兼容", "跟随系统，夜间使用白色文字和暗色背景",
                        Feature.HUT_NIGHT, switches.getValue(Feature.HUT_NIGHT))
                    NukeDivider()
                    WallpaperPreference(
                        hasImage = hasWallpaper, opacity = opacity, nightEnabled = switches.getValue(Feature.HUT_NIGHT),
                        nightScrim = nightScrim,
                        pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                        remove = { WallpaperStore.replace(this@MainActivity, null) },
                        savePercent = { key, percent ->
                            preferences.edit().putInt(key, percent).apply()
                            notifySettingsChanged()
                        })
                }
            }
            for ((route, title, description) in listOf(
                Triple("hooks/hut/classes", "智慧工大 Hook 内容", "查看类、方法与学校接口"),
                Triple("hooks/super/classes", "超级工大 Hook 内容", "查看 Flutter 类与方法"),
                Triple("results/installed", "检测结果", "查看挂钩、触发与异常记录")
            )) {
                item(key = route) {
                    NukeSettingGroup(title = null) {
                        NukePreferenceRow(title = title, description = description,
                            onClick = { openDetails(route) },
                            trailing = { NukeText("›", color = NukeTheme.colors.textSecondary, fontSize = 24, lineHeight = 28) })
                    }
                }
            }
            item(key = "logging") {
                NukeSettingGroup(title = "日志") { LogLevelPreference(version) }
            }
            item(key = "back-gesture") {
                BackGesturePreferenceGroup(backGesture)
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

    private fun updateLogLevel() {
        ModuleLogger.level = ModuleLogLevel.valueOf(requireNotNull(preferences.getString(LOG_LEVEL, ModuleLogLevel.INFO.name)))
    }

    @Composable
    private fun LogLevelPreference(version: Int) {
        val level = remember(version) {
            ModuleLogLevel.valueOf(requireNotNull(preferences.getString(LOG_LEVEL, ModuleLogLevel.INFO.name)))
        }
        var expanded by remember { mutableStateOf(false) }
        NukePreferenceRow(title = "日志等级", description = "默认 Info。详细日志会增加写入开销，可能影响性能。",
            trailing = {
                Box(Modifier.wrapContentSize()) {
                    NukeText("${level.label} ›", fontSize = 14, lineHeight = 20, color = NukeTheme.colors.textSecondary,
                        modifier = Modifier.nukeJellyClickable(role = Role.Button) { expanded = true }
                            .padding(horizontal = 10.dp, vertical = 14.dp))
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                        offset = DpOffset(0.dp, 4.dp), shape = RoundedCornerShape(20.dp),
                        containerColor = NukeTheme.colors.surface) {
                        for (option in ModuleLogLevel.entries) DropdownMenuItem(
                            text = { NukeText(option.label, fontSize = 14, lineHeight = 20, color = NukeTheme.colors.textPrimary) },
                            trailingIcon = { if (option == level) NukeText("✓", fontSize = 16, lineHeight = 20, color = Color(0xFF91B451)) },
                            onClick = {
                                preferences.edit().putString(LOG_LEVEL, option.name).apply()
                                contentResolver.notifyChange(stateUri.buildUpon().appendPath("settings").build(), null)
                                expanded = false
                            })
                    }
                }
            })
    }

    @Composable
    private fun DeviceCodePreference(version: Int) {
        val saved = remember(version) { preferences.getString(DEVICE_CODE, "").orEmpty() }
        var draft by rememberSaveable { mutableStateOf(saved) }
        var focused by remember { mutableStateOf(false) }
        val focus = LocalFocusManager.current
        LaunchedEffect(saved, focused) { if (!focused) draft = saved }
        NukePreferenceRow(title = "设备码", description = "六位数字，填满自动保存；留空清除",
            trailing = {
                NukeTextField(value = draft, onValueChange = { value ->
                    if (isDeviceCodeDraft(value)) {
                        draft = value
                        if (isValidDeviceCode(value)) deviceCodes.save(value) { saved ->
                            if (!saved) Toast.makeText(this@MainActivity, "设备码保存失败", Toast.LENGTH_SHORT).show()
                        }
                    }
                }, modifier = Modifier.fillMaxWidth(.62f).onFocusChanged { focused = it.hasFocus }
                    .semantics { contentDescription = "保存的六位设备码" },
                    placeholder = "未保存", singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
            })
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

    override fun onResume() {
        super.onResume()
        revision++
    }

    override fun onDestroy() {
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
        super.onDestroy()
    }
}

internal fun pageSlideIn(direction: Int) =
    slideInHorizontally(spring(dampingRatio = 0.8f, stiffness = 200f)) { it * direction }

internal fun pageSlideOut(direction: Int) =
    slideOutHorizontally(tween(160, easing = LinearEasing)) { -it / 4 * direction }
