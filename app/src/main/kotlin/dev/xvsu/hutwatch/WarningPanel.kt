package dev.xvsu.hutwatch

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.Toast
import android.widget.TextView
import java.lang.ref.WeakReference

internal object WarningPanel {
    private var current = WeakReference<PopupWindow>(null)

    fun show(anchor: View, alert: Alert, queryingBalance: Boolean = false): PopupNotice? {
        val balance = if (queryingBalance) "正在查询校园卡余额…" else balanceText(alert.balance)
        return display(anchor, alert.event.title, balance, alert.event.instruction)
    }

    fun showBalance(anchor: View, amount: String): PopupNotice? =
        display(anchor, "校园卡余额", entryBalanceText(amount), "来自智慧工大校园卡服务")

    fun showBalanceFailure(anchor: View, result: HutBalanceResult): PopupNotice? {
        val reason = if (result == HutBalanceResult.LoginRequired) "校园卡登录态已失效" else "学校暂未返回有效余额"
        return display(anchor, "校园卡余额", reason, "请在智慧工大校园卡服务中核对")
    }

    fun entryBalanceText(amount: String): String = "当前余额  ¥$amount"

    private fun display(anchor: View, title: String, balance: String, instruction: String): PopupNotice? {
        current.get()?.dismiss()
        val context = anchor.context
        if (!anchor.isAttachedToWindow || !anchor.isShown) {
            Toast.makeText(context, "$title · $balance", Toast.LENGTH_LONG).show()
            return null
        }

        val dark = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val surface = Color.parseColor(if (dark) "#292D24" else "#F0F3E8")
        val foreground = Color.parseColor(if (dark) "#E2E4D8" else "#1A1D16")
        val secondary = Color.parseColor(if (dark) "#C3C8B7" else "#454B3E")
        val primary = Color.parseColor(if (dark) "#B8D58B" else "#466729")
        val container = Color.parseColor(if (dark) "#2F4F14" else "#D2EDAE")
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = panel(surface, radius = context.dp(28).toFloat())
            clipToOutline = true
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
            pad(24, 24)
        }
        box.addView(context.label(title, 24, foreground))
        box.space(16)
        val amount = context.label(balance, 18, primary, bold = true)
        box.addView(amount)
        box.space(8)
        box.addView(context.label(instruction, 14, secondary).apply {
            setLineSpacing(context.dp(3).toFloat(), 1f)
        })
        box.space(24)
        val row = LinearLayout(context).apply { gravity = Gravity.END }
        val close = Button(context).apply {
            text = "知道了"
            contentDescription = "收起提醒"
            isAllCaps = false
            textSize = 14f
            setTextColor(primary)
            background = RippleDrawable(ColorStateList.valueOf(0x22466729),
                panel(container, radius = context.dp(24).toFloat()), null)
            setPadding(context.dp(24), 0, context.dp(24), 0)
            minHeight = context.dp(48)
            minimumHeight = context.dp(48)
        }
        row.addView(close)
        box.addView(row)
        val width = minOf(anchor.rootView.width - context.dp(48), context.dp(420))
        if (width <= 0) return null
        val popup = PopupWindow(box, width, LinearLayout.LayoutParams.WRAP_CONTENT, false).apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            elevation = context.dp(6).toFloat()
        }
        current = WeakReference(popup)
        close.setOnClickListener { popup.dismiss() }
        val detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = popup.dismiss()
        }
        val dismiss = Runnable { popup.dismiss() }
        popup.setOnDismissListener {
            anchor.removeOnAttachStateChangeListener(detach)
            anchor.removeCallbacks(dismiss)
        }
        anchor.addOnAttachStateChangeListener(detach)
        val bottomInset = if (Build.VERSION.SDK_INT >= 30) {
            anchor.rootWindowInsets?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())?.bottom ?: 0
        } else 0
        popup.showAtLocation(anchor, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, bottomInset + context.dp(24))
        val manager = context.getSystemService(AccessibilityManager::class.java)
        val timeout = if (Build.VERSION.SDK_INT >= 29) manager.getRecommendedTimeoutMillis(
            8000, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
        ) else 8000
        anchor.postDelayed(dismiss, timeout.toLong())
        return PopupNotice(popup, amount)
    }

    fun balanceText(amount: String?, fresh: Boolean = false): String = when {
        amount == null && fresh -> "余额查询未完成，请在校园卡页核对"
        amount == null -> "当前页面未取得余额"
        fresh -> "学校查询余额  ¥$amount"
        else -> "最近显示余额  ¥$amount"
    }
}

internal class PopupNotice(popup: PopupWindow, amount: TextView) {
    private val window = WeakReference(popup)
    private val label = WeakReference(amount)

    val isShowing: Boolean get() = window.get()?.isShowing == true
    fun updateBalance(text: String) { label.get()?.text = text }
    fun dismiss() { window.get()?.dismiss() }
}
