package dev.ngoloc.blueremote

import android.Manifest
import android.app.*
import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.widget.*

@android.annotation.TargetApi(28) // onCreate exits before constructing HID UI on Android 8.
@android.annotation.SuppressLint("MissingPermission") // Session entry checks runtime permissions.
class MainActivity : Activity() {
    private var remote: RemoteService? = null
    private var bound = false
    private lateinit var status: TextView
    private lateinit var layout: LinearLayout
    private var shift = false
    private var ctrl = false
    private lateinit var drag: Switch
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            remote = (binder as RemoteService.LocalBinder).service
            remote?.onRelease = { drag.isChecked = false }
            remote?.onStatus = { status.text = it }; status.text = remote?.status
        }
        override fun onServiceDisconnected(name: ComponentName) {
            if (bound) unbindService(this)
            bound = false; remote = null; drag.isChecked = false; status.text = "Phiên đã dừng"
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 16) }
        layout.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(16 + insets.systemWindowInsetLeft, 16 + insets.systemWindowInsetTop,
                16 + insets.systemWindowInsetRight, 16 + insets.systemWindowInsetBottom); insets
        }
        setContentView(layout)
        status = TextView(this).apply { text = "BlueRemote — điều khiển Android qua Bluetooth"; textSize = 18f }
        layout.addView(status)
        if (Build.VERSION.SDK_INT < 28) {
            status.text = "Android 8 chưa có API Bluetooth HID Device. Cần Android 9+ trên điện thoại làm remote."
            return
        }
        row("Bật phiên" to { startSession() }, "Ghép đôi" to { discoverable() }, "Kết nối" to { chooseHost() })
        layout.addView(TextView(this).apply { text = "Chạm: click • Hai ngón: cuộn • Ghép đôi từ cài đặt Bluetooth của máy đích" })
        layout.addView(Touchpad(this) { remote }, LinearLayout.LayoutParams(-1, 0, 1f))
        row("Click trái" to { remote?.click() }, "Click phải" to { remote?.click(true) })
        drag = Switch(this).apply { text = "Giữ chuột để kéo"; setOnCheckedChangeListener { _, checked -> remote?.hold(checked) } }
        layout.addView(drag)
        row("↑" to { key(82) }, "↓" to { key(81) }, "←" to { key(80) }, "→" to { key(79) })
        row("Enter" to { key(40) }, "⌫" to { key(42) }, "Tab" to { key(43) }, "Esc" to { key(41) })
        row("Bàn phím" to { keyboard() }, "Dừng" to { stopSession() })
        if (state?.getBoolean("session") == true) startSession()
    }
    private fun row(vararg actions: Pair<String, () -> Unit>) {
        val line = LinearLayout(this)
        actions.forEach { (label, action) -> line.addView(Button(this).apply { text = label; setOnClickListener { action() } }, LinearLayout.LayoutParams(0, -2, 1f)) }
        layout.addView(line)
    }
    private fun hasPermissions(): Boolean = Build.VERSION.SDK_INT < 31 ||
        listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE).all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private fun startSession() {
        if (!hasPermissions()) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE), 1); return
        }
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        if (adapter == null) { status.text = "Không có Bluetooth"; return }
        if (!adapter.isEnabled) { startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        if (bound) return
        val intent = Intent(this, RemoteService::class.java)
        startForegroundService(intent); bound = bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }
    private fun discoverable() {
        if (!hasPermissions()) { startSession(); return }
        startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
    }
    private fun chooseHost() {
        val devices = remote?.devices().orEmpty()
        if (devices.isEmpty()) { status.text = "Bật phiên rồi ghép đôi từ thiết bị Android muốn điều khiển"; return }
        AlertDialog.Builder(this).setTitle("Thiết bị đã ghép đôi")
            .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, index -> remote?.connect(devices[index]) }.show()
    }
    private fun key(code: Int) { remote?.key(code, (if (shift) 2 else 0) or (if (ctrl) 1 else 0)) }
    private fun keyboard() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(TextView(this).apply { text = "Layout US. Tiếng Việt phụ thuộc bộ gõ trên máy đích." })
        for (letters in listOf("1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm")) {
            val line = LinearLayout(this)
            letters.forEach { letter ->
                line.addView(Button(this).apply {
                    text = letter.toString(); minWidth = 0; minimumWidth = 0; setPadding(0, 0, 0, 0)
                    setOnClickListener { key(if (letter in 'a'..'z') letter - 'a' + 4 else if (letter == '0') 39 else letter - '1' + 30) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            panel.addView(line)
        }
        panel.addView(CheckBox(this).apply { text = "Shift"; isChecked = shift; setOnCheckedChangeListener { _, value -> shift = value } })
        panel.addView(CheckBox(this).apply { text = "Ctrl"; isChecked = ctrl; setOnCheckedChangeListener { _, value -> ctrl = value } })
        panel.addView(Button(this).apply { text = "Space"; setOnClickListener { key(44) } })
        panel.addView(Button(this).apply { text = "⌫"; setOnClickListener { key(42) } })
        AlertDialog.Builder(this).setView(panel).setPositiveButton("Đóng", null).show()
    }
    private fun stopSession() {
        remote?.release(); remote?.onStatus = null; remote?.onRelease = null
        if (bound) { unbindService(connection); bound = false }
        remote = null; stopService(Intent(this, RemoteService::class.java)); status.text = "Phiên đã dừng"
    }
    override fun onPause() { remote?.release(); super.onPause() }
    override fun onSaveInstanceState(outState: Bundle) { outState.putBoolean("session", bound); super.onSaveInstanceState(outState) }
    override fun onDestroy() {
        remote?.onStatus = null; remote?.onRelease = null
        if (bound) unbindService(connection)
        super.onDestroy()
    }
}
