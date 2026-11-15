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
    private lateinit var drag: Switch
    private lateinit var touchpad: Touchpad
    private val debug by lazy { DebugLog(this) }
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
        touchpad = Touchpad(this) { remote }
        val speed = TextView(this).apply { text = "Độ nhạy: 1.0× • Touchpad tương đối" }
        layout.addView(speed)
        layout.addView(SeekBar(this).apply {
            max = 175; progress = 75
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {
                    touchpad.sensitivity = (value + 25) / 100f
                    speed.text = "Độ nhạy: ${touchpad.sensitivity}× • Touchpad tương đối"
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        })
        layout.addView(touchpad, LinearLayout.LayoutParams(-1, 0, 1f))
        row("Click trái" to { remote?.click() }, "Click phải" to { remote?.click(true) })
        drag = Switch(this).apply { text = "Giữ chuột để kéo"; setOnCheckedChangeListener { _, checked -> remote?.hold(checked) } }
        layout.addView(drag)
        row("↑" to { key(82) }, "↓" to { key(81) }, "←" to { key(80) }, "→" to { key(79) })
        row("Enter" to { key(40) }, "⌫" to { key(42) }, "Tab" to { key(43) }, "Esc" to { key(41) })
        row("Bàn phím" to { KeyboardDialog(this) { remote }.show() }, "Dừng" to { stopSession() })
        row("Cài đặt / Debug" to { settings() })
        debug.write("activity created Android=${Build.VERSION.SDK_INT} model=${Build.MANUFACTURER}/${Build.MODEL}")
    }
    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 28 && hasPermissions() && !bound && RemoteService.running) {
            // Attach only; flags=0 must never create a new session.
            bound = bindService(Intent(this, RemoteService::class.java), connection, 0)
        }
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
    private fun key(code: Int) { remote?.key(code) }
    private fun settings() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 16) }
        panel.addView(Switch(this).apply {
            text = "Bật ghi log debug"; isChecked = debug.enabled
            setOnCheckedChangeListener { _, enabled -> debug.enabled = enabled; remote?.debugSnapshot() }
        })
        panel.addView(Button(this).apply {
            text = "Chọn profile HID"
            setOnClickListener {
                val profiles = HidReports.Profile.values()
                AlertDialog.Builder(this@MainActivity).setTitle("Đổi profile cần quên ghép đôi cả hai máy")
                    .setItems(profiles.map { it.label }.toTypedArray()) { _, index ->
                        stopSession()
                        getSharedPreferences("debug", MODE_PRIVATE).edit().putString("profile", profiles[index].name).apply()
                        status.text = "Đã chọn ${profiles[index].label}. Quên ghép đôi cả hai máy, Bật phiên rồi ghép lại."
                    }.show()
            }
        })
        panel.addView(TextView(this).apply {
            text = "Bật debug, thử kết nối/vuốt/gõ, sau đó Xuất log. Chọn hoặc tạo thư mục BlueRemote trong Bộ nhớ trong để lưu tại /storage/emulated/0/BlueRemote/. Log không chứa nội dung văn bản/phím gõ."
        })
        panel.addView(Button(this).apply {
            text = "Chọn thư mục BlueRemote"
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), 40)
            }
        })
        panel.addView(Button(this).apply { text = "Xuất log"; setOnClickListener { Toast.makeText(this@MainActivity, debug.export(), Toast.LENGTH_LONG).show() } })
        AlertDialog.Builder(this).setTitle("Cài đặt / Debug").setView(panel).setPositiveButton("Đóng", null).show()
    }
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 40 && result == RESULT_OK) data?.data?.let { uri ->
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                debug.folder(uri)
                Toast.makeText(this, debug.export(), Toast.LENGTH_LONG).show()
            } catch (error: SecurityException) { Toast.makeText(this, "Không được cấp quyền thư mục", Toast.LENGTH_LONG).show() }
        }
    }
    private fun stopSession() {
        remote?.release(); remote?.onStatus = null; remote?.onRelease = null
        if (bound) { unbindService(connection); bound = false }
        remote = null; stopService(Intent(this, RemoteService::class.java)); status.text = "Phiên đã dừng"
    }
    override fun onPause() { remote?.release(); super.onPause() }
    override fun onDestroy() {
        remote?.onStatus = null; remote?.onRelease = null
        if (bound) unbindService(connection)
        super.onDestroy()
    }
}
