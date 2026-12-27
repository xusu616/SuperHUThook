package dev.xvsu.hutwatch

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.roundToInt

/** One window per water screen. Query results and mode changes only update its content. */
@SuppressLint("ClickableViewAccessibility")
internal class BalanceCard(private val anchor: View, private val onClose: () -> Unit,
    onDeviceCodeSaved: () -> Unit) {
    private val context = anchor.context
    private val store = BalanceCardStore(context)
    private var geometry = store.load()
    private var editing = false
    private var lastEvent: ShowerEvent? = null
    private val frame = Rect()
    private val density = context.resources.displayMetrics.density
    private val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val surfaceColor = Color.parseColor(if (dark) "#292D24" else "#F0F3E8")
    private val foreground = Color.parseColor(if (dark) "#E2E4D8" else "#1A1D16")
    private val secondary = Color.parseColor(if (dark) "#C3C8B7" else "#454B3E")
    private val primary = Color.parseColor(if (dark) "#B8D58B" else "#466729")
    private val container = Color.parseColor(if (dark) "#2F4F14" else "#D2EDAE")
    private val title = context.label("校园卡余额", 18, foreground, bold = true).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
    }
    private val amount = context.label("正在查询…", 28, primary, bold = true)
    private val status = context.label("", 13, secondary)
    private val bubble = context.label("查询中…", 16, primary, bold = true).apply {
        gravity = Gravity.CENTER
        setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
        background = panel(surfaceColor, context.dp(24).toFloat())
        contentDescription = "余额气泡，点按展开，拖动调整位置"
        setOnClickListener { geometry = geometry.copy(collapsed = false); render(); save() }
    }
    private val edit = action("编辑", Icon.EDIT) { editing = !editing; render(); if (!editing) save() }
    private val deviceCode = SavedDeviceCodeField(context, primary, secondary, container,
        onEditingChanged = { focus -> inputFocus(focus) }, onSaved = onDeviceCodeSaved)
    private val card: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = panel(surfaceColor, context.dp(24).toFloat())
        clipToOutline = true
        pad(18, 14)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(edit, LinearLayout.LayoutParams(context.dp(48), context.dp(48)))
            addView(action("缩小", Icon.MINIMIZE) {
                deviceCode.finishEditing()
                editing = false
                geometry = geometry.copy(collapsed = true)
                render()
                save()
            }, LinearLayout.LayoutParams(context.dp(48), context.dp(48)))
            addView(action("关闭", Icon.CLOSE) { hide(); onClose() },
                LinearLayout.LayoutParams(context.dp(48), context.dp(48)))
        }, LinearLayout.LayoutParams(-1, context.dp(48)))
        space(12)
        addView(amount)
        space(6)
        addView(status, LinearLayout.LayoutParams(-1, -2))
        space(16)
        addView(deviceCode, LinearLayout.LayoutParams(-1, -2))
    }
    private val resize = context.label("↘", 22, primary).apply {
        gravity = Gravity.CENTER
        contentDescription = "拖动调整余额卡片大小"
    }
    private val root: MovingSurface = MovingSurface(context).apply {
        clipChildren = false
        addView(card)
        addView(bubble)
        addView(resize, FrameLayout.LayoutParams(context.dp(32), context.dp(32), Gravity.BOTTOM or Gravity.RIGHT))
    }
    private val popup: PopupWindow = PopupWindow(root, 1, 1, false).apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        elevation = context.dp(6).toFloat()
        if (Build.VERSION.SDK_INT >= 29) setIsLaidOutInScreen(true)
        setAttachedInDecor(false)
        inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
    }
    private var bounds = CardBounds(0, 0, 1, 1)
    private var minimumWidth = context.dp(270)
    private var minimumHeight = context.dp(144)
    private var windowOffsetX = 0
    private var windowOffsetY = 0

    init {
        var downX = 0f
        var downY = 0f
        var initialWidth = 1
        var initialHeight = 1
        resize.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.parent.requestDisallowInterceptTouchEvent(true)
                    downX = event.rawX
                    downY = event.rawY
                    initialWidth = bounds.width
                    initialHeight = bounds.height
                }
                MotionEvent.ACTION_MOVE -> setSize((initialWidth + event.rawX - downX) / density,
                    (initialHeight + event.rawY - downY) / density)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> save()
            }
            true
        }
        anchor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { hide(); v.removeOnAttachStateChangeListener(this) }
        })
        anchor.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (popup.isShowing) render() }
    }

    fun show() {
        if (popup.isShowing || !anchor.isAttachedToWindow || !anchor.isShown) return
        render()
        popup.showAtLocation(anchor, Gravity.TOP or Gravity.LEFT,
            frame.left + bounds.x - windowOffsetX, frame.top + bounds.y - windowOffsetY)
    }

    fun hide() {
        deviceCode.finishEditing()
        popup.dismiss()
    }

    private fun inputFocus(focus: Boolean) {
        if (!focus) context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
        popup.isFocusable = focus
        popup.inputMethodMode = if (focus) PopupWindow.INPUT_METHOD_NEEDED else PopupWindow.INPUT_METHOD_NOT_NEEDED
        if (Build.VERSION.SDK_INT >= 29) popup.setTouchModal(false)
        if (popup.isShowing) popup.update()
    }

    fun beginVisit() {
        editing = false
        lastEvent = null
        title.text = "校园卡余额"
    }

    fun querying() {
        status.text = lastEvent?.instruction ?: "正在刷新校园卡余额…"
    }

    fun update(result: HutBalanceResult) {
        when (result) {
            is HutBalanceResult.Available -> {
                amount.text = "¥${result.amount}"
                bubble.text = "¥${result.amount}"
                bubble.contentDescription = "校园卡余额 ¥${result.amount}，点按展开，拖动调整位置"
                status.text = lastEvent?.instruction.orEmpty()
            }
            HutBalanceResult.LoginRequired -> {
                amount.text = "登录已失效"
                bubble.text = "请登录"
                bubble.contentDescription = "校园卡登录已失效，点按展开"
                status.text = "请在校园卡服务中重新登录"
            }
            HutBalanceResult.Unavailable -> {
                amount.text = "查询未完成"
                bubble.text = "查询失败"
                bubble.contentDescription = "校园卡余额查询失败，点按展开"
                status.text = "学校暂未返回有效余额，请稍后核对"
            }
        }
        render()
    }

    fun event(event: ShowerEvent) {
        lastEvent = event
        title.text = event.title
        status.text = event.instruction
        if (geometry.collapsed) Toast.makeText(context, event.title, Toast.LENGTH_SHORT).show()
    }

    private fun action(label: String, icon: Icon, click: () -> Unit) = ImageButton(context).apply {
        contentDescription = "余额卡片$label"
        setImageDrawable(ActionDrawable(icon, primary))
        background = RippleDrawable(ColorStateList.valueOf(0x22466729),
            android.graphics.drawable.InsetDrawable(panel(container, context.dp(22).toFloat()), context.dp(3)), null)
        setPadding(context.dp(14), context.dp(14), context.dp(14), context.dp(14))
        setOnClickListener { click() }
    }

    private fun render() {
        status.visibility = if (status.text.isEmpty()) View.GONE else View.VISIBLE
        anchor.getWindowVisibleDisplayFrame(frame)
        if (frame.width() <= 0 || frame.height() <= 0) return
        if (Build.VERSION.SDK_INT < 29) {
            val screen = IntArray(2)
            val window = IntArray(2)
            anchor.getLocationOnScreen(screen)
            anchor.getLocationInWindow(window)
            windowOffsetX = screen[0] - window[0]
            windowOffsetY = screen[1] - window[1]
        }
        bubble.measure(View.MeasureSpec.makeMeasureSpec(frame.width(), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(frame.height(), View.MeasureSpec.AT_MOST))
        minimumWidth = (title.paint.measureText(title.text.toString()) + context.dp(36 + 48 * 3)).roundToInt()
        geometry = geometry.copy(widthDp = maxOf(geometry.widthDp, minimumWidth / density))
        val cardWidth = minOf((geometry.widthDp * density).roundToInt(), frame.width())
        card.measure(View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        minimumHeight = card.measuredHeight
        geometry = geometry.copy(heightDp = maxOf(geometry.heightDp, minimumHeight / density))
        bounds = geometry.place(frame.width(), frame.height(), density, bubble.measuredWidth, bubble.measuredHeight)
        card.visibility = if (geometry.collapsed) View.GONE else View.VISIBLE
        bubble.visibility = if (geometry.collapsed) View.VISIBLE else View.GONE
        resize.visibility = if (editing) View.VISIBLE else View.GONE
        edit.setImageDrawable(ActionDrawable(if (editing) Icon.DONE else Icon.EDIT, primary))
        edit.contentDescription = if (editing) "余额卡片完成" else "余额卡片编辑"
        title.contentDescription = if (editing) "拖动卡片或双指缩放，右下角可调整大小" else null
        card.layoutParams = FrameLayout.LayoutParams(bounds.width, bounds.height)
        bubble.layoutParams = FrameLayout.LayoutParams(bounds.width, bounds.height)
        popup.width = bounds.width
        popup.height = bounds.height
        if (popup.isShowing) popup.update(frame.left + bounds.x - windowOffsetX,
            frame.top + bounds.y - windowOffsetY, bounds.width, bounds.height)
    }

    private fun setSize(widthDp: Float, heightDp: Float) {
        val maxWidth = minOf(1200f, frame.width() / density)
        val maxHeight = minOf(1200f, frame.height() / density)
        geometry = geometry.copy(
            widthDp = widthDp.coerceIn(minOf(minimumWidth / density, maxWidth), maxWidth),
            heightDp = heightDp.coerceIn(minOf(minimumHeight / density, maxHeight), maxHeight))
        render()
    }

    private fun save() {
        store.save(geometry) { saved ->
            if (!saved) Toast.makeText(context, "布局未能保存，请打开模块设置后重试", Toast.LENGTH_LONG).show()
        }
    }

    private enum class Icon { EDIT, DONE, MINIMIZE, CLOSE }

    /** Draw locally so injected views do not depend on the host's resource identifiers. */
    private class ActionDrawable(private val icon: Icon, color: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 1.8f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(canvas: Canvas) {
            val saved = canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
            when (icon) {
                Icon.MINIMIZE -> canvas.drawLine(5f, 12f, 19f, 12f, paint)
                Icon.CLOSE -> {
                    canvas.drawLine(6f, 6f, 18f, 18f, paint)
                    canvas.drawLine(18f, 6f, 6f, 18f, paint)
                }
                Icon.DONE -> canvas.drawPath(Path().apply {
                    moveTo(5f, 12f); lineTo(10f, 17f); lineTo(20f, 7f)
                }, paint)
                Icon.EDIT -> {
                    canvas.drawPath(Path().apply {
                        moveTo(4f, 16f); lineTo(4f, 20f); lineTo(8f, 20f)
                        lineTo(20f, 8f); lineTo(16f, 4f); close()
                    }, paint)
                    canvas.drawLine(13f, 7f, 17f, 11f, paint)
                }
            }
            canvas.restoreToCount(saved)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
        @Deprecated("Drawable opacity is no longer used")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private inner class MovingSurface(context: Context) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var initialX = 0
        private var initialY = 0
        private var moving = false
        private var scaling = false
        private var resizeWidth = 0
        private var resizeHeight = 0
        private var spanX = 0f
        private var spanY = 0f
        private val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                scaling = editing && !geometry.collapsed
                resizeWidth = bounds.width
                resizeHeight = bounds.height
                spanX = detector.currentSpanX
                spanY = detector.currentSpanY
                return scaling
            }
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                setSize((resizeWidth + detector.currentSpanX - spanX) / density,
                    (resizeHeight + detector.currentSpanY - spanY) / density)
                return true
            }
        })

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                downX = event.rawX
                downY = event.rawY
                initialX = bounds.x
                initialY = bounds.y
                moving = false
                scaling = false
            }
            if (editing) detector.onTouchEvent(event)
            val handled = super.dispatchTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                if (moving || scaling) save()
            }
            return handled
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_MOVE &&
                (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop)) moving = true
            return moving || scaling
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_MOVE &&
                (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop)) moving = true
            if (moving && !scaling && event.pointerCount == 1 && event.actionMasked == MotionEvent.ACTION_MOVE) {
                val freeX = frame.width() - bounds.width
                val freeY = frame.height() - bounds.height
                geometry = geometry.copy(
                    x = if (freeX > 0) ((initialX + event.rawX - downX) / freeX).coerceIn(0f, 1f) else 0f,
                    y = if (freeY > 0) ((initialY + event.rawY - downY) / freeY).coerceIn(0f, 1f) else 0f)
                render()
            }
            return true
        }
    }
}
