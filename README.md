# SuperHUThook

SuperHUThook 是用 Kotlin 编写的 LSPosed 模块，为智慧工大与 SuperHUT 提供扩展功能。

## 热水启停提醒

应用确认淋浴设备开启或关闭时，模块会弹出圆角提醒。智慧工大使用当前校园登录态查询学校的校园卡余额页面，SuperHUT 显示热水页面最近提供的余额。查询失败或金额缺失时仍会提醒，关闭后的余额可能早于本次结算。

## 安装

安装模块 APK 后先打开模块设置页，再在 LSPosed 中启用「SuperHUThook」，勾选下表中的应用，退出并重新启动所选应用。首页的「开启热水时提醒」「关闭热水时提醒」和「修复小程序启动」使用独立开关，修改会同步到已启动的宿主进程。

Android 的应用可见性限制可能在覆盖安装后阻止宿主访问配置 Provider。模块会在更新广播和设置页启动时恢复 URI 可见性授权；受到后台广播限制时，打开模块设置页并返回目标应用会重新连接配置和诊断通道。

SuperHUT 另有「进入热水页提示余额」开关。每次进入热水页面，等待页面取得有效余额后提示一次，离开页面后结束本次等待。该功能读取 SuperHUT 已显示的余额，网络请求仍由宿主应用负责。

首页复用 ChaoxingHook1 的 `dev.nuke.ui` 本地组件库，包括 `NukePageScaffold`、`NukeSettingGroup`、`NukePreferenceRow` 和 `NukeSwitch`。Hook 检测按宿主展示方法、最近加载时间、相关事件累计次数和最近触发时间，数据由实际宿主回报。

| 应用与分析版本 | 推荐作用域 | 触发依据 |
| --- | --- | --- |
| 智慧工大 1.1.6.7 | `com.supwisdom.hut` | Android WebView 内校园热水接口返回成功后，查询学校校园卡页面的 `showbalanceid` 元素。 |
| SuperHUT 1.6.3 | `com.zhiquxy.rice` | Flutter 热水页面成功分支生成的新提示节点。余额来自同一帧语义树里的校园卡余额文本。 |

智慧工大的适配需要宿主内的 Android WebView 支持 `DOCUMENT_START_SCRIPT` 和 `WEB_MESSAGE_LISTENER`。脚本仅在 `https://v8mobile.hut.edu.cn/boiling/` 下工作。启停成功后以当前登录态请求 `https://v8mobile.hut.edu.cn/homezzdx/openHomePage`，每个结果绑定自己的查询编号。学校登录态失效或请求超时会显示余额查询未完成。校园卡充值页使用的 `ecardh5.17wanxiao.com` 属于独立页面。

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
