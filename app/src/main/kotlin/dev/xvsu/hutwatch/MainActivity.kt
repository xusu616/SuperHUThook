package dev.xvsu.hutwatch

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var content: LinearLayout
    private val versions = mutableMapOf<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Ink.ground)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            pad(22, 24)
        }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
            insets
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        scroll.addView(content)
        setContentView(scroll)

        content.addView(HazardStripe(this), -1, dp(7))
        content.space(26)
        content.addView(label(getString(R.string.app_name), 40, Ink.text, bold = true))
        content.space(9)
        content.addView(label("适用于智慧工大与 SuperHUT 的 LSPosed 模块", 15, Ink.muted))
        content.space(30)

        val targets = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(Ink.panel, Ink.line)
            pad(16, 16)
        }
        targets.addView(label("模块作用域", 19, Ink.text, bold = true))
        targets.space(16)
        targets.rule()
        addTarget(targets, "智慧工大", HUT)
        targets.rule()
        addTarget(targets, "SuperHUT", SUPER_HUT)
        content.addView(targets)
        content.space(12)
        content.addView(label("在 LSPosed 中启用模块并勾选这两个应用，然后重新打开目标应用。", 14, Ink.muted))
        content.space(28)
        content.addView(label("热水启停提醒", 20, Ink.text, bold = true))
        content.space(8)
        content.addView(label("使用示例余额，预览不会操作热水设备。", 14, Ink.muted))
        content.space(14)

        val actions = LinearLayout(this)
        for (event in ShowerEvent.entries) {
            val primary = event == ShowerEvent.START
            if (!primary) actions.addView(View(this), dp(10), 1)
            val button = Button(this).apply {
                text = if (primary) "预览开启" else "预览关闭"
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (primary) Ink.ground else Ink.bright)
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x44666666),
                    panel(if (primary) Ink.bright else Ink.panel, Ink.bright), null)
                setOnClickListener { WarningPanel.show(it, Alert(event, "12.80"), preview = true) }
            }
            actions.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
        }
        content.addView(actions)
    }

    private fun addTarget(parent: LinearLayout, name: String, pkg: String) {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            pad(0, 12)
        }
        val identity = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(name, 18, Ink.text, bold = true))
            space(4)
            addView(label(pkg, 12, Ink.muted, mono = true))
        }
        row.addView(identity, LinearLayout.LayoutParams(0, -2, 1f))
        val version = label("", 13, Ink.bright, mono = true)
        versions[pkg] = version
        row.addView(version)
        parent.addView(row)
    }

    override fun onResume() {
        super.onResume()
        for ((pkg, view) in versions) {
            view.text = try {
                @Suppress("DEPRECATION")
                val version = packageManager.getPackageInfo(pkg, 0).versionName
                version?.let { "v$it" } ?: "已安装"
            } catch (_: PackageManager.NameNotFoundException) {
                "未安装"
            }
        }
    }
}
