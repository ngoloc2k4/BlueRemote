package dev.ngoloc.blueremote

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.inputmethod.BaseInputConnection
import android.widget.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputLayout

/** Two explicit text modes; draft storage is independent from the transport queue. */
class KeyboardPanel(
    private val context: Context,
    private val palette: Palette = Palette.of(Design.LIGHT, false, ThemeColor.DEFAULT),
    /** PC keyboard screen: only the full PC rows, no text editor or mode toggle. */
    private val pcOnly: Boolean = false,
    private val remote: () -> RemoteService?
) {
    val view = context.column()
    private val preferences = context.getSharedPreferences("keyboard", Context.MODE_PRIVATE)
    private var direct = false
    private var pcMode = false
    private val savedMode = preferences.getString("mode", "compose")
    private var pcExpanded = false
    private val textControls = mutableListOf<android.view.View>()
    private var expandButton: MaterialButton? = null
    private var clearing = false
    private var directArmed = false
    private val result = context.label("Chọn ô nhập trên máy đích trước khi gửi.", color = palette.text)
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
    private val transferLabel = context.label("Chưa gửi", color = palette.text)
    private val input = ComposingEditText(context)
    private val field = TextInputLayout(context)
    private val telex = MaterialSwitch(context).apply {
        text = "Tiếng Việt qua Telex (chỉ gửi cả cụm)"; setTextColor(palette.text); isChecked = preferences.getBoolean("telex", false)
        setOnCheckedChangeListener { _, enabled -> preferences.edit().putBoolean("telex", enabled).apply() }
    }
    private val modeHint = context.label("", color = palette.muted)
    private val send = context.action("Gửi đoạn văn", textColor = palette.onAccent) { sendText() }
    private val pc = context.column()
    private var modifiers = 0
    private val modifierButtons = mutableListOf<MaterialButton>()

    init {
        view.addView(context.label(if (pcOnly) "PC keyboard" else "Bàn phím", 22f, palette.text))
        val modes = MaterialButtonToggleGroup(context).apply { isSingleSelection = true; isSelectionRequired = true }
        listOf("Soạn & gửi", "Gõ trực tiếp", "PC keyboard").forEachIndexed { index, title ->
            val button = context.action(title, true) {}.apply {
                id = android.view.View.generateViewId()
                backgroundTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.accent, palette.surface))
                setTextColor(ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.onAccent, palette.accent)))
            }
            modes.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
            if (index == if (savedMode == "pc") 2 else 0) modes.check(button.id)
            button.setOnClickListener {
                remote()?.release()
                directArmed = false
                direct = index == 1
                pcMode = index == 2
                if (!pcMode) pcExpanded = false
                preferences.edit().putString("mode", if (pcMode) "pc" else "compose").apply()
                clearing = true
                // Direct starts empty and never echoes; only Compose restores its draft.
                input.setText(if (direct) "" else preferences.getString("draft", ""))
                clearing = false
                configureMode()
                if (pcMode) {
                    input.clearFocus()
                    context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken, 0)
                }
            }
        }
        if (!pcOnly) view.addView(modes)
        view.addView(modeHint)
        field.hint = "Nội dung gửi đến máy đích"
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.minLines = 2; input.maxLines = 5; input.setTextColor(palette.text); input.setHintTextColor(palette.muted)
        input.setText(preferences.getString("draft", ""))
        field.addView(input)
        if (!pcOnly) { view.addView(field); view.addView(telex) }
        val targetHint = context.label("Máy đích: layout US, Caps Lock tắt. Telex cần bộ gõ hỗ trợ bàn phím vật lý; emoji chưa hỗ trợ.", color = palette.muted)
        if (!pcOnly) { view.addView(targetHint); view.addView(send) }
        val clipboard = context.action("Gửi clipboard sang máy đích", true, palette.accent) { sendClipboard() }
        if (!pcOnly) view.addView(clipboard)
        val restore = context.action("Khôi phục phần gõ trực tiếp vừa xếp hàng", true, palette.accent) {
            if (direct) result.text = "Chuyển sang Soạn & gửi để khôi phục và xem lại nội dung."
            else if (input.text.isNotEmpty()) result.text = "Ô nhập đang có nội dung. Sao chép/cất nội dung trước khi khôi phục."
            else {
                directArmed = false
                clearing = true
                input.setText(preferences.getString("lastQueued", ""))
                clearing = false
                result.text = "Đã khôi phục để chỉnh sửa. Máy đích có thể đã nhận một phần; kiểm tra trước khi gửi lại."
            }
        }
        if (!pcOnly) view.addView(restore)
        // Explicit list: only the text-editing controls hide in PC mode.
        textControls.addAll(listOf(field, telex, targetHint, send, clipboard, restore, result))
        if (!pcOnly) { view.addView(result); view.addView(progress); view.addView(transferLabel) }
        view.addView(context.action("Dừng gửi / nhả phím", true, palette.accent) { directArmed = false; remote()?.release() })
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(text: Editable) {
                // Compose draft is kept; Direct text is never stored or shown again.
                if (!direct) preferences.edit().putString("draft", text.toString()).apply()
                else preferences.edit().remove("direct").apply()
                if (!clearing) { directArmed = true; input.post { flushDirect() } }
            }
        })
        input.onImeSettled = { flushDirect() }
        input.onDeleteEmpty = { if (direct) remote()?.key(42) }
        input.onEnter = { if (direct && input.text.isEmpty()) remote()?.key(40) else sendText() }
        if (!pcOnly) view.addView(context.label("Phím PC", 18f, palette.text))
        addKeyRow(listOf("Tab" to 43, "Esc" to 41, "⌫" to 42, "Enter" to 40))
        addKeyRow(listOf("←" to 80, "↑" to 82, "↓" to 81, "→" to 79, "Space" to 44))
        val modifiersRow = LinearLayout(context)
        listOf("Ctrl" to 1, "Shift" to 2, "Alt" to 4, "Win" to 8).forEach { (name, bit) ->
            val button = keyButton(name) {}.apply {
                isCheckable = true
                backgroundTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.accent, palette.surface))
                setTextColor(ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.onAccent, palette.accent)))
                setOnClickListener { modifiers = if (isChecked) modifiers or bit else modifiers and bit.inv() }
                contentDescription = "$name cho phím tiếp theo"
            }
            modifierButtons.add(button)
            modifiersRow.addView(button, LinearLayout.LayoutParams(0, context.dp(52), 1f).apply { if (modifierButtons.size > 1) leftMargin = context.dp(4) })
        }
        view.addView(modifiersRow)
        view.addView(context.label("Ctrl/Shift/Alt/Win áp dụng một lần cho phím PC tiếp theo.", color = palette.muted))
        val expanded = context.action("Hiện bàn phím PC đầy đủ", true, palette.accent) {
            pcExpanded = !pcExpanded
            configureMode()
        }
        expandButton = expanded
        view.addView(expanded)
        // Full PC rows scale to the screen width: no clipped keys, no horizontal scroll.
        listOf("`1234567890-=", "qwertyuiop[]\\", "asdfghjkl;'", "zxcvbnm,./").forEach { chars ->
            val row = LinearLayout(context)
            chars.forEachIndexed { index, char ->
                row.addView(keyButton(char.toString()) { pcKey(TextEncoder.key(char).code) },
                    LinearLayout.LayoutParams(0, context.dp(48), 1f).apply {
                        if (index > 0) leftMargin = context.dp(2)
                    })
            }
            pc.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(4) })
        }
        addKeyRow((1..6).map { "F$it" to it + 57 }, pc)
        addKeyRow((7..12).map { "F$it" to it + 57 }, pc)
        addKeyRow(listOf("Home" to 74, "End" to 77, "PgUp" to 75, "PgDn" to 78, "Del" to 76), pc)
        pc.visibility = android.view.View.GONE; view.addView(pc)
        pcMode = pcOnly || savedMode == "pc"
        if (pcOnly) pcExpanded = true
        configureMode()
    }
    /** Compact rectangular key that can shrink to fit its row instead of clipping. */
    private fun keyButton(label: String, run: () -> Unit) =
        MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label; isAllCaps = false; textSize = 14f
            cornerRadius = context.dp(8); insetTop = 0; insetBottom = 0
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(0, 0, 0, 0); setTextColor(palette.accent)
            setOnClickListener { run() }
        }
    private fun addKeyRow(keys: List<Pair<String, Int>>, parent: LinearLayout = view) {
        val row = LinearLayout(context)
        keys.forEachIndexed { index, (label, code) ->
            row.addView(keyButton(label) { pcKey(code) }.apply {
                contentDescription = when (code) { 42 -> "Xóa lùi trên máy đích"; 80 -> "Trái"; 81 -> "Xuống"; 82 -> "Lên"; 79 -> "Phải"; else -> label }
            }, LinearLayout.LayoutParams(0, context.dp(52), 1f).apply {
                if (index > 0) leftMargin = context.dp(4)
            })
        }
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(4) })
    }
    private fun pcKey(code: Int) {
        remote()?.key(code, modifiers)
        modifiers = 0; modifierButtons.forEach { it.isChecked = false }
    }
    private fun configureMode() {
        textControls.forEach { it.visibility = if (pcMode) android.view.View.GONE else android.view.View.VISIBLE }
        // Keep the mode explanation visible while hiding the text editor in PC mode.
        modeHint.visibility = android.view.View.VISIBLE
        pc.visibility = if (pcMode || pcExpanded) android.view.View.VISIBLE else android.view.View.GONE
        // PC mode already shows the full keyboard, so the expand toggle only applies to the text modes.
        expandButton?.visibility = if (pcMode) android.view.View.GONE else android.view.View.VISIBLE
        expandButton?.text = if (pcExpanded) "Ẩn bàn phím PC đầy đủ" else "Hiện bàn phím PC đầy đủ"
        input.echoHidden = direct
        field.hint = if (direct) "Gõ là gửi ngay (không hiện lại)" else "Nội dung gửi đến máy đích"
        modeHint.text = if (direct) "Gõ trực tiếp như bàn phím Bluetooth thường: phím gửi ngay nguyên văn, không hiện lại trong ô, bộ gõ trên máy đích tự xử lý (Telex…). Backspace khi ô trống xóa trên máy đích."
            else if (pcMode) "Phím PC gửi trực tiếp đến máy đích. Ctrl/Shift/Alt/Win dùng cho phím tiếp theo."
            else "Soạn hoặc dán, sửa rồi nhấn Gửi. Không tự gửi. Bản nháp luôn được giữ để khôi phục."
        send.text = if (direct) "Gửi phần còn lại" else "Gửi đoạn văn"
    }
    private fun sendText() {
        val response = remote()?.text(input.text.toString(), telex = !direct && telex.isChecked, lenient = direct)
        result.text = response?.message ?: "Chưa kết nối"
        field.error = if (response?.queued == true) null else result.text
        if (direct && response?.queued == true) {
            preferences.edit().putString("lastQueued", input.text.toString()).apply()
            clearing = true; input.text.clear(); clearing = false
        }
    }
    private fun sendClipboard() {
        val manager = context.getSystemService(ClipboardManager::class.java)
        val clip = manager?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString()
        if (clip.isNullOrEmpty()) {
            result.text = "Clipboard đang trống. Sao chép nội dung trước rồi bấm Gửi clipboard."
            field.error = null
            return
        }
        val response = remote()?.text(clip, telex = !direct && telex.isChecked, lenient = direct)
        result.text = if (response == null) "Chưa kết nối — kết nối thiết bị trước khi gửi clipboard."
            else "Clipboard: ${response.message}"
        field.error = if (response?.queued == true) null else result.text
    }
    private fun flushDirect() {
        if (!direct || !directArmed || clearing || input.text.isEmpty()) return
        if (BaseInputConnection.getComposingSpanStart(input.text) >= 0) return
        if (remote()?.transfer?.state == "Đang phát phím") return
        sendText()
    }
    fun showTransfer(transfer: RemoteService.Transfer) {
        if (transfer.state.startsWith("Đã dừng")) directArmed = false
        progress.progress = if (transfer.total == 0) 0 else transfer.done * 100 / transfer.total
        transferLabel.text = "${transfer.state} · ${transfer.done / 2}/${transfer.total / 2} phím (phía gửi)"
        if (transfer.done == transfer.total) input.post { flushDirect() }
    }
    /** Settings "Keyboard language" drives the same Telex switch shown here. */
    fun setTelex(enabled: Boolean) {
        if (telex.isChecked != enabled) telex.isChecked = enabled
    }
    fun setConnected(connected: Boolean) {
        send.isEnabled = connected
        if (!connected) {
            directArmed = false
            result.text = NOT_CONNECTED
        } else if (result.text.toString() == NOT_CONNECTED) {
            // Clear the stale not-connected message once a host is connected.
            result.text = "Đã kết nối — chọn ô nhập trên máy đích trước khi gửi."
            field.error = null
        }
    }
    private companion object { const val NOT_CONNECTED = "Kết nối thiết bị để gửi. Nội dung đang soạn được giữ lại." }
}
