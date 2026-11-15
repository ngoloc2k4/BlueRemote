package dev.ngoloc.blueremote

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.widget.*

class KeyboardDialog(private val context: Context, private val remote: () -> RemoteService?) {
    fun show() {
        var modifiers = 0
        val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun row(keys: List<Pair<String, Int>>) {
            val line = LinearLayout(context)
            line.minimumWidth = (680 * context.resources.displayMetrics.density).toInt()
            keys.forEach { (label, code) ->
                line.addView(Button(context).apply {
                    text = label; textSize = 12f; minWidth = 0; minimumWidth = 0; setPadding(0, 0, 0, 0)
                    setOnClickListener { remote()?.key(code, modifiers) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            panel.addView(HorizontalScrollView(context).apply { addView(line) })
        }
        row(listOf("Esc" to 41) + (1..12).map { "F$it" to (57 + it) })
        listOf("`1234567890-=", "qwertyuiop[]\\", "asdfghjkl;'", "zxcvbnm,./").forEach { chars ->
            row(chars.map { it.toString() to TextEncoder.key(it).code })
        }
        row(listOf("Tab" to 43, "Caps" to 57, "Space" to 44, "Enter" to 40, "⌫" to 42, "Del" to 76))
        row(listOf("Home" to 74, "End" to 77, "PgUp" to 75, "PgDn" to 78, "←" to 80, "↑" to 82, "↓" to 81, "→" to 79))
        val toggles = LinearLayout(context)
        listOf("Ctrl" to 1, "Shift" to 2, "Alt" to 4, "Win" to 8).forEach { (label, bit) ->
            toggles.addView(CheckBox(context).apply {
                text = label
                setOnCheckedChangeListener { _, checked -> modifiers = if (checked) modifiers or bit else modifiers and bit.inv() }
            })
        }
        panel.addView(toggles)
        val input = ComposingEditText(context).apply {
            hint = "Nhập/dán đoạn văn bằng bàn phím điện thoại rồi Gửi"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3; maxLines = 6
        }
        panel.addView(input)
        val telex = CheckBox(context).apply { text = "Chuyển tiếng Việt → Telex (bộ gõ máy đích phải bật Telex)" }
        panel.addView(telex)
        panel.addView(TextView(context).apply { text = "Layout máy đích: US; tắt Caps Lock khi gửi đoạn. Telex là thử nghiệm, bộ gõ có thể đổi chữ Anh hoặc đặt dấu khác. Emoji/chữ ngoài US và tiếng Việt chưa hỗ trợ." })
        val result = TextView(context)
        val automatic = CheckBox(context).apply {
            text = "Tự gửi từng từ khi nhập dấu cách / xuống dòng"
            isChecked = true
        }
        panel.addView(automatic)
        var clearing = false
        fun sendCompletedWord() {
            val text = input.text
            if (clearing || !automatic.isChecked || text.isEmpty() || !text.last().isWhitespace()) return
            if (android.view.inputmethod.BaseInputConnection.getComposingSpanStart(text) >= 0) return
            val message = remote()?.text(text.toString(), telex.isChecked) ?: "Chưa bật phiên"
            result.text = message
            if (message.startsWith("Đã xếp")) { clearing = true; text.clear(); clearing = false }
        }
        input.onImeSettled = { sendCompletedWord() }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(text: Editable) {
                sendCompletedWord()
            }
        })
        val slow = CheckBox(context).apply {
            text = "Gửi chậm (60 ms/report)"; isChecked = remote()?.keyInterval == 60L
            setOnCheckedChangeListener { _, value -> remote()?.keyInterval = if (value) 60 else 30 }
        }
        panel.addView(slow)
        panel.addView(Button(context).apply {
            text = "Xem chuỗi phím"
            setOnClickListener {
                result.text = try { if (telex.isChecked) TextEncoder.toTelex(input.text.toString()) else input.text.toString() }
                catch (error: IllegalArgumentException) { error.message }
            }
        })
        panel.addView(Button(context).apply {
            text = "Gửi cả đoạn"
            setOnClickListener { result.text = remote()?.text(input.text.toString(), telex.isChecked) ?: "Chưa bật phiên" }
        })
        panel.addView(Button(context).apply { text = "Hủy gửi / nhả phím"; setOnClickListener { remote()?.release(); result.text = "Đã hủy" } })
        panel.addView(result)
        AlertDialog.Builder(context).setTitle("Bàn phím PC / nhập từ điện thoại")
            .setView(ScrollView(context).apply { addView(panel) }).setPositiveButton("Đóng", null).show()
    }
}
