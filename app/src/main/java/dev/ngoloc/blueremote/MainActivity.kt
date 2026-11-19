package dev.ngoloc.blueremote

import android.Manifest
import android.app.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.widget.*

@android.annotation.TargetApi(28) // onCreate exits before constructing HID UI on Android 8.
@android.annotation.SuppressLint("MissingPermission") // Session entry checks runtime permissions.
class MainActivity : AppCompatActivity() {
    private var remote: RemoteService? = null
    private var bound = false
    private lateinit var status: TextView
    private lateinit var layout: LinearLayout
    private lateinit var drag: CompoundButton
    private lateinit var touchpad: Touchpad
    private lateinit var keyboard: KeyboardPanel
    private lateinit var connectButton: com.google.android.material.button.MaterialButton
    private lateinit var controls: LinearLayout
    private lateinit var wheel: ScrollWheel
    private val debug by lazy { DebugLog(this) }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            remote = (binder as RemoteService.LocalBinder).service
            remote?.onRelease = { drag.isChecked = false }
            remote?.onStatus = { renderStatus(it) }
            remote?.onTransfer = { keyboard.showTransfer(it) }
            remote?.let { renderStatus(it.status); keyboard.showTransfer(it.transfer) }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            if (bound) unbindService(this)
            bound = false; remote = null; drag.isChecked = false; renderStatus("Phiên đã dừng")
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        layout = column().apply { setPadding(dp(16), 0, dp(16), 0) }
        layout.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(dp(16) + insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                dp(16) + insets.systemWindowInsetRight, insets.systemWindowInsetBottom); insets
        }
        setContentView(layout)
        val toolbar = MaterialToolbar(this).apply {
            title = "BlueRemote"
            menu.add("Cài đặt").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_NEVER)
            setOnMenuItemClickListener { settings(); true }
        }
        if (Build.VERSION.SDK_INT < 28) toolbar.menu.clear()
        layout.addView(toolbar)
        status = label("Chưa kết nối • Chọn thiết bị để bắt đầu")
        status.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        layout.addView(status)
        if (Build.VERSION.SDK_INT < 28) {
            status.text = "Android 8 chưa có API Bluetooth HID Device. Cần Android 9+ trên điện thoại làm remote."
            return
        }
        connectButton = action("Kết nối thiết bị") {
            if (remote?.connected == true) remote?.disconnect()
            else if (remote == null) startSession() else chooseHost()
        }
        layout.addView(connectButton)
        val tabs = TabLayout(this).apply {
            addTab(newTab().setText("Touchpad")); addTab(newTab().setText("Bàn phím"))
        }
        layout.addView(tabs)
        controls = column()
        layout.addView(controls, LinearLayout.LayoutParams(-1, 0, 1f))
        val mouse = column()
        controls.addView(mouse, LinearLayout.LayoutParams(-1, -1))
        mouse.addView(label("Một ngón di chuyển • Chạm để click • Hai ngón cuộn"))
        touchpad = Touchpad(this) { remote }
        touchpad.sensitivity = getSharedPreferences("ui", MODE_PRIVATE).getFloat("sensitivity", 1f)
        val pointerArea = LinearLayout(this)
        pointerArea.addView(touchpad, LinearLayout.LayoutParams(0, -1, 1f))
        wheel = ScrollWheel(this) { remote?.scroll(it) }
        wheel.sensitivity = touchpad.sensitivity
        pointerArea.addView(wheel, LinearLayout.LayoutParams(dp(72), -1).apply { leftMargin = dp(8) })
        mouse.addView(pointerArea, LinearLayout.LayoutParams(-1, 0, 1f))
        val clicks = LinearLayout(this)
        clicks.addView(action("Click trái", true) { remote?.click() }, LinearLayout.LayoutParams(0, -2, 1f))
        clicks.addView(action("Click phải", true) { remote?.click(true) }, LinearLayout.LayoutParams(0, -2, 1f))
        mouse.addView(clicks)
        drag = com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            text = "Giữ chuột để kéo"; setOnCheckedChangeListener { _, checked -> remote?.hold(checked); touchpad.doubleTapDrag = !checked }
        }
        mouse.addView(drag)
        val scroll = LinearLayout(this)
        scroll.addView(action("Cuộn lên", true) { remote?.scroll(3) }, LinearLayout.LayoutParams(0, -2, 1f))
        scroll.addView(action("Cuộn xuống", true) { remote?.scroll(-3) }, LinearLayout.LayoutParams(0, -2, 1f))
        mouse.addView(scroll)
        keyboard = KeyboardPanel(this) { remote }
        val keyboardScroll = ScrollView(this).apply { isFillViewport = true; addView(keyboard.view); visibility = android.view.View.GONE }
        controls.addView(keyboardScroll, LinearLayout.LayoutParams(-1, -1))
        if (resources.configuration.screenWidthDp >= 600) {
            controls.orientation = LinearLayout.HORIZONTAL
            mouse.layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            keyboardScroll.layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            keyboardScroll.visibility = android.view.View.VISIBLE
            tabs.visibility = android.view.View.GONE
        }
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                mouse.visibility = if (tab.position == 0) android.view.View.VISIBLE else android.view.View.GONE
                keyboardScroll.visibility = if (tab.position == 1) android.view.View.VISIBLE else android.view.View.GONE
                if (tab.position == 0) {
                    val manager = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    manager.hideSoftInputFromWindow(layout.windowToken, 0)
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
        renderStatus(status.text.toString())
        debug.write("activity created Android=${Build.VERSION.SDK_INT} model=${Build.MANUFACTURER}/${Build.MODEL}")
    }
    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 28 && hasPermissions() && !bound && RemoteService.running) {
            // Attach only; flags=0 must never create a new session.
            bound = bindService(Intent(this, RemoteService::class.java), connection, 0)
        }
    }
    private fun renderStatus(message: String) {
        status.text = message
        val connected = remote?.connected == true
        connectButton.text = if (connected) "Ngắt kết nối" else if (remote == null) "Kết nối thiết bị" else "Chọn thiết bị"
        touchpad.isEnabled = connected; drag.isEnabled = connected; wheel.isEnabled = connected
        keyboard.setConnected(connected)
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
        status.text = "Đang chuẩn bị Bluetooth… Sau đó chọn thiết bị hoặc ghép đôi mới."
    }
    private fun discoverable() {
        if (!hasPermissions()) { startSession(); return }
        startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
    }
    private fun chooseHost() {
        val devices = remote?.devices().orEmpty()
        MaterialAlertDialogBuilder(this).setTitle("Kết nối thiết bị")
            .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, index -> remote?.connect(devices[index]) }
            .setNeutralButton("Ghép đôi mới") { _, _ -> discoverable() }
            .setNegativeButton("Đóng", null).show()
    }
    private fun settings() {
        val panel = column().apply { setPadding(dp(24), dp(16), dp(24), dp(16)) }
        panel.addView(com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            text = "Đảo chiều cuộn (con lăn và hai ngón)"
            isChecked = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("reverseScroll", false)
            setOnCheckedChangeListener { _, enabled -> getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("reverseScroll", enabled).apply() }
        })
        val sensitivity = label("Độ nhạy: ${touchpad.sensitivity}×")
        panel.addView(sensitivity)
        panel.addView(com.google.android.material.slider.Slider(this).apply {
            valueFrom = 0.25f; valueTo = 2f; stepSize = 0.25f; value = touchpad.sensitivity
            contentDescription = "Độ nhạy touchpad"
            addOnChangeListener { _, value, _ ->
                touchpad.sensitivity = value; wheel.sensitivity = value
                sensitivity.text = "Độ nhạy: $value×"
                getSharedPreferences("ui", MODE_PRIVATE).edit().putFloat("sensitivity", value).apply()
            }
        })
        panel.addView(com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            text = "Gửi chậm (60 ms/report)"; isChecked = remote?.keyInterval == 60L
            setOnCheckedChangeListener { _, enabled -> remote?.keyInterval = if (enabled) 60 else 30 }
        })
        panel.addView(Switch(this).apply {
            text = "Bật ghi log debug"; isChecked = debug.enabled
            setOnCheckedChangeListener { _, enabled -> debug.enabled = enabled; remote?.debugSnapshot() }
        })
        panel.addView(Button(this).apply {
            text = "Chọn profile HID"
            setOnClickListener {
                val profiles = HidReports.Profile.values()
                MaterialAlertDialogBuilder(this@MainActivity).setTitle("Đổi profile cần quên ghép đôi cả hai máy")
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
        panel.addView(action("Dừng phiên Bluetooth", true) { stopSession() })
        MaterialAlertDialogBuilder(this).setTitle("Cài đặt").setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("Đóng", null).show()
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
        remote?.release(); remote?.onStatus = null; remote?.onRelease = null; remote?.onTransfer = null
        if (bound) { unbindService(connection); bound = false }
        remote = null; stopService(Intent(this, RemoteService::class.java)); renderStatus("Phiên đã dừng")
    }
    override fun onPause() { remote?.release(); super.onPause() }
    override fun onDestroy() {
        remote?.onStatus = null; remote?.onRelease = null; remote?.onTransfer = null
        if (bound) unbindService(connection)
        super.onDestroy()
    }
}
