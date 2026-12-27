# SuperHUThook

SuperHUThook 是用 Kotlin 编写的 LSPosed 模块，为智慧工大与 SuperHUT 提供扩展功能。

## 热水启停提醒

智慧工大热水页面使用同一个圆角余额浮层，进入、退出页面及设备启停成功时刷新学校余额。页面内部跳转和查询结果更新会复用浮层。右上角的三个圆形图标依次为编辑、缩小、关闭。卡片和气泡均可拖动，编辑状态支持双指缩放及拖动右下角调整大小。缩小后只显示同配色的余额气泡，点按气泡展开；关闭后在下次进入页面时重新显示。

位置使用可用窗口内的相对坐标，宽度、高度以 dp 独立保存，缩小状态单独持久化。调整大小只改变卡片尺寸，文字与图标大小固定，宽、高可分别调整。配置位于模块私有 `module_state` 偏好中的 `hut_balance_card.x`、`y`、`width_dp`、`height_dp`、`collapsed` 键，由受调用方校验的 Provider 原子保存。窗口变化时按可见区域放置卡片。

展开浮层底部与模块设置页均可填写六位设备码，默认空。输入完整六位数字后自动保存，清空可删除；两处同步显示，保留前导零。设备码仅存储在模块私有的 `saved_device_code` 配置中，填写不会触发设备操作。

SuperHUT 在设备开启或关闭成功时显示圆角提醒，余额来自热水页面最近提供的文本。查询失败或金额缺失时仍会提醒，关闭后的余额可能早于本次结算。

## 安装

安装模块 APK 后先打开模块设置页，再在 LSPosed 中启用「SuperHUThook」，勾选下表中的应用，退出并重新启动所选应用。首页的「开启热水时提醒」「关闭热水时提醒」和「修复小程序启动」使用独立开关，修改会同步到已启动的宿主进程。

Android 的应用可见性限制可能在覆盖安装后阻止宿主访问配置 Provider。模块会在更新广播和设置页启动时恢复 URI 可见性授权；受到后台广播限制时，打开模块设置页并返回目标应用会重新连接配置和诊断通道。

首页复用 ChaoxingHook1 的 `dev.nuke.ui` 本地组件库，包括 `NukePageScaffold`、`NukeSettingGroup`、`NukePreferenceRow` 和 `NukeSwitch`。智慧工大与超级工大的 Hook 内容使用独立入口，检测结果另设入口。设置页无底部导航，详情页面内按类、方法、接口或挂钩、触发、异常分类，通过 Navigation Compose 路由切换。底部单个背景 Box 在分类之间移动，使用本地 NUKE 分组相同的弹簧参数（阻尼比 0.5、刚度 400）并沿 X 轴拉伸回弹。页面使用 160 ms 线性横向滑动过渡。

日志等级在圆角下拉菜单中选择，默认 Info，可选 Debug、Info、Warn、Error 与关闭。详细日志会增加写入开销，可能影响性能。日志级别同步到宿主进程，Hook 检测计数单独累计。

| 应用与分析版本 | 推荐作用域 | 触发依据 |
| --- | --- | --- |
| 智慧工大 1.1.6.7 | `com.supwisdom.hut` | Android WebView 内校园热水接口返回成功后，查询学校校园卡页面的 `showbalanceid` 元素。 |
| SuperHUT 1.6.3 | `com.zhiquxy.rice` | Flutter 热水页面成功分支生成的新提示节点。余额来自同一帧语义树里的校园卡余额文本。 |

智慧工大的适配需要宿主内的 Android WebView 支持 `DOCUMENT_START_SCRIPT` 和 `WEB_MESSAGE_LISTENER`。脚本支持学校域名下的 `/waterpage/` 与 `/boiling/` 页面。进入热水页和启停成功后，由宿主原生层携带 H5Activity 当前使用的 `X-Id-Token` 和学校 Cookie，请求 `https://v8mobile.hut.edu.cn/homezzdx/openHomePage`。页面 Cookie 本身不足以完成此查询。登录态失效或请求超时会显示明确的失败状态，金额和令牌不写入模块配置。校园卡充值页使用的 `ecardh5.17wanxiao.com` 属于独立页面。

SuperHUT 的余额查询和设备操作位于 Dart 层。模块在本应用的 Flutter 引擎中请求界面语义数据，在 Android 端观察已更新的 `AccessibilityBridge`。它根据成功提示节点的出现和消失去重。打开页面发现已有设备运行、查询余额、操作失败均不会触发启停提醒。[上游热水页面逻辑](https://github.com/cc2562/superhut/blob/672c5e23415a3e4fdffdbdc70794772e0e98cd28/lib/pages/water/logic.dart)

## 小程序启动修复

智慧工大内置的 Weex SDK 把原生库加载任务投递到 JS 线程后，可能在主线程提前调用原生重置。模块在初始化已开始、原生库尚未就绪时，将重置操作排到同一 JS 队列中，保留 SDK 后续的框架初始化顺序。此修复针对日志中的 `nativeResetWXBridge` 调用时序，真实冷启动效果还需复测。

## 构建与检查

使用 JDK 21 和 Android SDK 37，支持 Android 9 起。项目包含 `app/libs/nuke-release.aar`，构建使用 Kotlin 2.4.10 和 Compose。Windows 下运行：

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
node --test app/src/test/js/hut-water.test.cjs
```

APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。JavaScript 回归测试使用 Node.js 18 或更新版本。
