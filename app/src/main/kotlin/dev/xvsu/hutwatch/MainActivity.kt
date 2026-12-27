package dev.xvsu.hutwatch

import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavBackStackEntry

class MainActivity : ComponentActivity() {
    private var revision by mutableIntStateOf(0)
    private val preferences by lazy { modulePreferences() }
    private val deviceCodes by lazy { DeviceCodeStore(this) }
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
            NukeTheme(config = config) { ModulePages(revision) }
        }
    }

    @Composable
    private fun ModulePages(version: Int) {
        val nav = rememberNavController()
        val records = remember(version) { hookRecords() }
        val entry by nav.currentBackStackEntryAsState()
        val section = entry?.destination?.route?.substringBefore('/')
        val category = entry?.arguments?.getString("category")
        val host = entry?.arguments?.getString("host")
        fun selectCategory(target: String) {
            val route = if (section == "hooks") "hooks/$host/$target" else "results/$target"
            nav.navigate(route) {
                popUpTo("settings")
                launchSingleTop = true
            }
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                NavHost(navController = nav, startDestination = "settings",
                    enterTransition = {
                        slideInHorizontally(tween(durationMillis = 160, easing = LinearEasing)) { width ->
                            width * if (targetState.pageOrder() >= initialState.pageOrder()) 1 else -1
                        }
                    }, exitTransition = {
                        slideOutHorizontally(tween(durationMillis = 160, easing = LinearEasing)) { width ->
                            -width * if (targetState.pageOrder() >= initialState.pageOrder()) 1 else -1
                        }
                    }) {
                    composable("settings") { PageEnterMotion { SettingsPage(version) { nav.navigate(it) } } }
                    composable("hooks/{host}/{category}") { page ->
                        val hostPackage = when (page.arguments?.getString("host")) {
                            "hut" -> HUT
                            "super" -> SUPER_HUT
                            else -> error("未知的 Hook 宿主路由")
                        }
                        PageEnterMotion {
                            HookDetailsScreen(records, "hooks", requireNotNull(page.arguments?.getString("category")),
                                host = hostPackage, onBack = { nav.popBackStack("settings", false) })
                        }
                    }
                    composable("results/{category}") { page ->
                        PageEnterMotion {
                            HookDetailsScreen(records, "results", requireNotNull(page.arguments?.getString("category")),
                                host = null, onBack = { nav.popBackStack("settings", false) })
                        }
                    }
                }
            }
            if (section in listOf("hooks", "results") && category != null) {
                key(section, host) { HookCategoryNavigation(requireNotNull(section), category, ::selectCategory) }
            }
        }
    }

    @Composable
    private fun SettingsPage(version: Int, openDetails: (String) -> Unit) {
        val switches = remember(version) {
            Feature.entries.associateWith { preferences.getBoolean(it.key, it.defaultEnabled) }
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
                    FeatureSwitch("显示校园卡余额", "热水页显示可编辑的余额浮层，进出时刷新",
                        Feature.HUT_BALANCE, switches.getValue(Feature.HUT_BALANCE))
                    NukeDivider()
                    FeatureSwitch("修复小程序启动", "调整原生库加载与重置顺序", Feature.WEEX, switches.getValue(Feature.WEEX))
                    NukeDivider()
                    DeviceCodePreference(version)
                    NukeDivider()
                    FeatureSwitch("自动填入设备码", "进入热水首页时填入已保存的六码，默认关闭",
                        Feature.AUTO_DEVICE_CODE, switches.getValue(Feature.AUTO_DEVICE_CODE))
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

private fun NavBackStackEntry.pageOrder(): Int = when (destination.route) {
    "settings" -> 0
    else -> when (arguments?.getString("category")) {
        "classes", "installed" -> 1
        "methods", "triggered" -> 2
        "interfaces", "errors" -> 3
        else -> error("未知的 Hook 分类路由")
    }
}

/** Decorative settling does not hold NavHost's transition or destination lifecycle open. */
@Composable
private fun PageEnterMotion(content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(dampingRatio = .82f, stiffness = 1100f)) }
    Box(Modifier.fillMaxSize().graphicsLayer {
        scaleX = .985f + .015f * progress.value
        scaleY = .985f + .015f * progress.value
        translationY = 4.dp.toPx() * (1f - progress.value)
    }) { content() }
}
