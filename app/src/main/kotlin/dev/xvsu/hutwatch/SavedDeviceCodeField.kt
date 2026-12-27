package dev.xvsu.hutwatch

import android.annotation.SuppressLint
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

@SuppressLint("ClickableViewAccessibility")
internal class SavedDeviceCodeField(context: Context, primary: Int, secondary: Int, container: Int,
    private val onEditingChanged: (Boolean) -> Unit, private val onSaved: () -> Unit) : LinearLayout(context) {
    private val store = DeviceCodeStore(context)
    private var savedCode = ""
    private var replacing = false
    private var observing = false
    private val hint = context.label("未保存", 12, secondary)
    private val input = EditText(context).apply {
        setSingleLine(true)
        keyListener = DigitsKeyListener.getInstance("0123456789")
        filters = arrayOf(InputFilter.LengthFilter(6))
        imeOptions = EditorInfo.IME_ACTION_DONE
        textSize = 18f
        setTextColor(primary)
        setHintTextColor(secondary)
        hint = "六位设备码"
        contentDescription = "保存的六位设备码"
        background = panel(container, context.dp(12).toFloat())
        setPadding(context.dp(12), 0, context.dp(12), 0)
    }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { reload() }
    }

    init {
        orientation = VERTICAL
        isFocusableInTouchMode = true
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(context.label("设备码", 13, secondary), LayoutParams(0, -2, 1f))
            addView(hint)
        })
        space(6)
        addView(input, LayoutParams(-1, context.dp(48)))
        input.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) onEditingChanged(true)
            false
        }
        input.setOnFocusChangeListener { _, focused ->
            if (!focused) {
                if (!isValidDeviceCode(input.text.toString())) {
                    replace(savedCode)
                    Toast.makeText(context, "请输入完整的六位数字", Toast.LENGTH_SHORT).show()
                }
                onEditingChanged(false)
            }
        }
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) { finishEditing(); true } else false
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (replacing) return
                val value = s.toString()
                if (!isValidDeviceCode(value)) {
                    hint.text = "六位数字，填满自动保存"
                    return
                }
                hint.text = "保存中…"
                store.save(value) { saved ->
                    if (saved) {
                        savedCode = value
                        onSaved()
                    }
                    if (input.text.toString() == value) hint.text = when {
                        !saved -> "保存失败"
                        value.isEmpty() -> "未保存"
                        else -> "已保存"
                    }
                }
            }
        })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        try {
            context.contentResolver.registerContentObserver(deviceCodeUri, false, observer)
            observing = true
        } catch (error: SecurityException) {
            input.isEnabled = false
            hint.text = "请先打开模块设置"
            hookLog("设备码同步被拒绝 ${error.javaClass.simpleName}", ModuleLogLevel.WARN)
            return
        }
        reload()
    }

    override fun onDetachedFromWindow() {
        if (observing) context.contentResolver.unregisterContentObserver(observer)
        observing = false
        super.onDetachedFromWindow()
    }

    fun finishEditing() {
        requestFocus()
        onEditingChanged(false)
    }

    private fun reload() {
        val code = store.load()
        input.isEnabled = code != null
        if (code == null) {
            hint.text = "请先打开模块设置"
            return
        }
        savedCode = code
        if (!input.hasFocus()) replace(code)
    }

    private fun replace(code: String) {
        replacing = true
        input.setText(code)
        input.setSelection(code.length)
        hint.text = if (code.isEmpty()) "未保存" else "已保存"
        replacing = false
    }
}
