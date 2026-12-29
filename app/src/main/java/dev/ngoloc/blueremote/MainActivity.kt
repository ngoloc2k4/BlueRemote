package dev.ngoloc.blueremote

import android.Manifest
import android.app.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

/**
 * Mouse/Keyboard screen matching Lộc's reference screenshot: top bar with device
 * selector, pink connection banner, huge dark-blue touchpad with scroll strip,
 * click pads, Undo/Redo/Copy/Paste, arrows, and Back/Home/Menu (Back unlocked).
 */
@android.annotation.TargetApi(28) // onCreate exits before constructing HID UI on Android 8.
@android.annotation.SuppressLint("MissingPermission") // Session entry checks runtime permissions.
class MainActivity : AppCompatActivity() {
    private var remote: RemoteService? = null
    private var bound = false
    private lateinit var layout: LinearLayout
    private lateinit var deviceSubtitle: TextView
    private lateinit var banner: LinearLayout
    private lateinit var bannerTitle: TextView
    private lateinit var bannerText: TextView
    private lateinit var bannerConnect: com.google.android.material.button.MaterialButton
    private lateinit var bannerRestart: com.google.android.material.button.MaterialButton
    private lateinit var drag: CompoundButton
    private lateinit var touchpad: Touchpad
    private lateinit var keyboard: KeyboardPanel
    private lateinit var mousePane: LinearLayout
    private lateinit var keyboardScroll: ScrollView
    private lateinit var wheel: ScrollWheel
    private var showingKeyboard = false
    private var updateChecking = false
    private var awaitingInstallPermission = false
    private var updateDialog: androidx.appcompat.app.AlertDialog? = null
    private val progressHandler = Handler(Looper.getMainLooper())

    private class DownloadState(val release: ReleaseInfo) {
        @Volatile var downloaded = 0L
        @Volatile var total = 0L
        @Volatile var cancelled = false
        @Volatile var done = false
        @Volatile var error: String? = null
        @Volatile var file: File? = null
    }

    private companion object {
        val updateExecutor = Executors.newSingleThreadExecutor()
        @Volatile var downloadState: DownloadState? = null
        @Volatile var installerLaunchedBuild = -1
    }
    private val wide get() = resources.configuration.screenWidthDp >= 600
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

    private fun iconButton(icon: Int, description: String, run: () -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        contentDescription = description
        setBackgroundColor(Color.TRANSPARENT)
        setColorFilter(0xFF1B1B1B.toInt())
        setOnClickListener { run() }
    }

    private fun pill(text: String, color: Int, description: String = text, heightDp: Int = 52, run: () -> Unit) =
        com.google.android.material.button.MaterialButton(this).apply {
            this.text = text
            contentDescription = description
            isAllCaps = false
            textSize = 16f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(color)
            cornerRadius = dp(16)
            insetTop = 0; insetBottom = 0
            minHeight = dp(heightDp)
            setOnClickListener { run() }
        }

    private fun row(views: List<View>, heightDp: Int): LinearLayout {
        val row = LinearLayout(this)
        views.forEachIndexed { index, view ->
            row.addView(view, LinearLayout.LayoutParams(0, dp(heightDp), 1f).apply {
                if (index > 0) leftMargin = dp(6)
            })
        }
        return row
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        layout = column().apply { setPadding(dp(8), 0, dp(8), dp(8)); setBackgroundColor(Color.WHITE) }
        layout.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(dp(8) + insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                dp(8) + insets.systemWindowInsetRight, insets.systemWindowInsetBottom); insets
        }
        setContentView(layout)

        // Top bar: hamburger, title + device selector, keyboard, settings.
        val topBar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        topBar.addView(iconButton(R.drawable.ic_menu, "Menu") { mainMenu() },
            LinearLayout.LayoutParams(dp(48), dp(56)))
        val titles = column()
        titles.addView(TextView(this).apply { text = "Mouse / Keyboard"; textSize = 20f; setTextColor(0xFF1B1B1B.toInt()) })
        deviceSubtitle = TextView(this).apply {
            textSize = 14f; setTextColor(0xFF475569.toInt())
            contentDescription = "Chọn thiết bị"
            setOnClickListener { deviceMenu() }
        }
        titles.addView(deviceSubtitle)
        topBar.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        topBar.addView(iconButton(R.drawable.ic_keyboard, "Bàn phím") { toggleKeyboard() },
            LinearLayout.LayoutParams(dp(48), dp(56)))
        topBar.addView(iconButton(R.drawable.ic_settings, "Cài đặt") { settings() },
            LinearLayout.LayoutParams(dp(48), dp(56)))
        layout.addView(topBar)

        if (Build.VERSION.SDK_INT < 28) {
            deviceSubtitle.text = "Android 8 chưa có API Bluetooth HID Device. Cần Android 9+ trên điện thoại làm remote."
            updateOnLaunch()
            return
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Pink connection banner, shown whenever not connected.
        banner = column().apply {
            background = GradientDrawable().apply {
                setColor(0xFFFBD9D7.toInt()); cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val bannerHead = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val btIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_bluetooth_off)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            setPadding(dp(10), dp(10), dp(10), dp(10))
            contentDescription = null
        }
        bannerHead.addView(btIcon, LinearLayout.LayoutParams(dp(48), dp(48)))
        val bannerTexts = column().apply { setPadding(dp(12), 0, 0, 0) }
        bannerTitle = TextView(this).apply {
            text = "Bluetooth connection failed"; textSize = 16f
            setTextColor(0xFF8B1A1A.toInt()); typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        bannerText = TextView(this).apply {
            text = "Make sure Bluetooth is enabled on the remote device."; textSize = 14f
            setTextColor(0xFF8B1A1A.toInt())
        }
        bannerTexts.addView(bannerTitle); bannerTexts.addView(bannerText)
        bannerHead.addView(bannerTexts, LinearLayout.LayoutParams(0, -2, 1f))
        banner.addView(bannerHead)
        val bannerButtons = LinearLayout(this).apply { gravity = Gravity.END }
        bannerRestart = com.google.android.material.button.MaterialButton(
            this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Khởi động lại phiên"; isAllCaps = false
            setTextColor(0xFF8B1A1A.toInt())
            strokeColor = ColorStateList.valueOf(0xFF8B1A1A.toInt())
            cornerRadius = dp(24)
            setOnClickListener { restartSession() }
        }
        bannerConnect = com.google.android.material.button.MaterialButton(
            this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Connect"; isAllCaps = false
            setTextColor(0xFF8B1A1A.toInt())
            strokeColor = ColorStateList.valueOf(0xFF8B1A1A.toInt())
            cornerRadius = dp(24)
            setOnClickListener { connectAction() }
        }
        bannerButtons.addView(bannerRestart)
        bannerButtons.addView(bannerConnect, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        banner.addView(bannerButtons)
        layout.addView(banner, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val controls = LinearLayout(this)
        layout.addView(controls, LinearLayout.LayoutParams(-1, 0, 1f))

        // Mouse pane: touchpad + button rows exactly like the screenshot.
        mousePane = column()
        touchpad = Touchpad(this) { remote }
        touchpad.sensitivity = getSharedPreferences("ui", MODE_PRIVATE).getFloat("sensitivity", 1f)
        val padFrame = FrameLayout(this)
        padFrame.addView(touchpad, FrameLayout.LayoutParams(-1, -1))
        padFrame.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_mouse_outline); contentDescription = null
        }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        val divider = View(this).apply { setBackgroundColor(0x66BFE3F2) }
        padFrame.addView(divider, FrameLayout.LayoutParams(dp(1), -1, Gravity.END).apply {
            rightMargin = dp(36); topMargin = dp(16); bottomMargin = dp(48)
        })
        wheel = ScrollWheel(this) { remote?.scroll(it) }
        wheel.sensitivity = touchpad.sensitivity
        padFrame.addView(wheel, FrameLayout.LayoutParams(dp(36), -1, Gravity.END))
        mousePane.addView(padFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        val blue = 0xFF3578A6.toInt()
        val grey = 0xFF5F7D8C.toInt()
        fun spaced(view: View) = view.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        }
        mousePane.addView(spaced(row(listOf(
            pill("", blue, "Click trái", 64) { clickAction(1) },
            pill("", blue, "Click phải", 64) { clickAction(2) }
        ), 64)))
        // Ctrl+Z / Ctrl+Y / Ctrl+C / Ctrl+V through the existing key path.
        mousePane.addView(spaced(row(listOf(
            pill("Undo", blue) { keyAction(29, 1) },
            pill("Redo", blue) { keyAction(28, 1) },
            pill("Copy", blue) { keyAction(6, 1) },
            pill("Paste", blue) { keyAction(25, 1) }
        ), 52)))
        mousePane.addView(spaced(row(listOf(
            pill("←", blue, "Mũi tên trái") { keyAction(80) },
            pill("→", blue, "Mũi tên phải") { keyAction(79) }
        ), 52)))
        // Back is unlocked and works like Home/Menu: consumer keys, no lock state.
        mousePane.addView(spaced(row(listOf(
            pill("Back", grey) { remote?.consumerKey(HidReports.CONSUMER_BACK) ?: notConnected() },
            pill("Home", grey) { remote?.consumerKey(HidReports.CONSUMER_HOME) ?: notConnected() },
            pill("Menu", grey) { remote?.consumerKey(HidReports.CONSUMER_MENU) ?: notConnected() }
        ), 52)))
        drag = com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            text = "Giữ chuột để kéo"; setTextColor(0xFF1B1B1B.toInt())
            setOnCheckedChangeListener { _, checked -> remote?.hold(checked); touchpad.doubleTapDrag = !checked }
        }
        controls.addView(mousePane, LinearLayout.LayoutParams(-1, -1))

        keyboard = KeyboardPanel(this) { remote }
        keyboardScroll = ScrollView(this).apply {
            isFillViewport = true; addView(keyboard.view); visibility = View.GONE
        }
        controls.addView(keyboardScroll, LinearLayout.LayoutParams(-1, -1))
        if (wide) {
            controls.orientation = LinearLayout.HORIZONTAL
            mousePane.layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            keyboardScroll.layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            keyboardScroll.visibility = View.VISIBLE
        }
        renderStatus("Chưa kết nối")
        debug.write("activity created Android=${Build.VERSION.SDK_INT} model=${Build.MANUFACTURER}/${Build.MODEL}")
        updateOnLaunch()
    }

    private fun notConnected() { renderStatus("Chưa kết nối") }

    private fun keyAction(code: Int, modifiers: Int = 0) {
        if (remote == null) notConnected() else remote?.key(code, modifiers)
    }

    private fun clickAction(mask: Int) {
        if (remote?.connected == true) remote?.click(mask) else notConnected()
    }

    private fun toggleKeyboard() {
        if (Build.VERSION.SDK_INT < 28 || wide) return // Both panes already visible side by side.
        showingKeyboard = !showingKeyboard
        if (showingKeyboard) keyboard.setConnected(remote?.connected == true)
        mousePane.visibility = if (showingKeyboard) View.GONE else View.VISIBLE
        keyboardScroll.visibility = if (showingKeyboard) View.VISIBLE else View.GONE
        if (!showingKeyboard) {
            val manager = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            manager.hideSoftInputFromWindow(layout.windowToken, 0)
        }
    }

    private fun mainMenu() {
        if (Build.VERSION.SDK_INT < 28) return
        val panel = column().apply { setPadding(dp(24), dp(16), dp(24), dp(16)) }
        lateinit var dialog: androidx.appcompat.app.AlertDialog
        fun item(text: String, run: () -> Unit) {
            panel.addView(action(text, true) { dialog.dismiss(); run() })
        }
        item("Mouse / Keyboard") { if (showingKeyboard) toggleKeyboard() }
        item("Bàn phím / văn bản") { if (!showingKeyboard) toggleKeyboard() }
        (drag.parent as? android.view.ViewGroup)?.removeView(drag)
        panel.addView(drag)
        item("Click giữa") { clickAction(4) }
        item("Cuộn lên") { remote?.scroll(3) }
        item("Cuộn xuống") { remote?.scroll(-3) }
        item("Dừng phiên") { stopSession() }
        item("Khởi động lại phiên") { restartSession() }
        item("Cài đặt") { settings() }
        dialog = MaterialAlertDialogBuilder(this).setTitle("BlueRemote")
            .setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton("Đóng", null).show()
    }

    private fun deviceMenu() {
        if (Build.VERSION.SDK_INT < 28) return
        if (remote?.connected == true) {
            MaterialAlertDialogBuilder(this).setTitle(remote?.hostName ?: "Thiết bị")
                .setItems(arrayOf("Ngắt kết nối", "Dừng phiên", "Khởi động lại phiên")) { _, index ->
                    when (index) {
                        0 -> remote?.disconnect()
                        1 -> stopSession()
                        else -> restartSession()
                    }
                }.setNegativeButton("Đóng", null).show()
        } else connectAction()
    }

    private fun connectAction() {
        if (Build.VERSION.SDK_INT < 28) return
        val service = remote
        when {
            service?.connected == true -> service.disconnect()
            service == null -> startSession()
            else -> {
                // Reconnect the remembered device directly when it is still bonded.
                val last = getSharedPreferences("ui", MODE_PRIVATE).getString("lastDeviceAddress", null)
                val device = service.devices().firstOrNull { it.address == last }
                if (device != null && service.isRegistered) service.connect(device) else chooseHost()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 28 && hasPermissions() && !bound && RemoteService.running) {
            // Attach only; flags=0 must never create a new session.
            bound = bindService(Intent(this, RemoteService::class.java), connection, 0)
        }
    }

    private fun renderStatus(message: String) {
        if (!::banner.isInitialized) return
        val service = remote
        val connected = service?.connected == true
        val pending = service?.pendingName
        val lastName = getSharedPreferences("ui", MODE_PRIVATE).getString("lastDeviceName", null)
        val name = service?.hostName ?: pending ?: lastName ?: "Select device"
        val state = when {
            connected -> "connected"
            pending != null -> "connecting"
            else -> "disconnected"
        }
        deviceSubtitle.text = "$name $state ▾"
        banner.visibility = if (connected) View.GONE else View.VISIBLE
        if (!connected) {
            val connecting = pending != null ||
                message.contains("Đang chuẩn bị") || message.contains("Đang thay đổi") ||
                message.contains("Đang đăng ký")
            val ready = service?.isRegistered == true && message.startsWith("Sẵn sàng")
            bannerTitle.text = when {
                connecting -> "Connecting…"
                ready -> "Ready to connect"
                else -> "Bluetooth connection failed"
            }
            bannerText.text = when {
                connecting -> message
                ready -> "Choose the remote device to control."
                else -> "Make sure Bluetooth is enabled on the remote device."
            }
            bannerConnect.text = if (connecting) "Connecting…" else "Connect"
            bannerConnect.isEnabled = !connecting
            // Recovery stays visible in the failed state, not buried in Settings.
            bannerRestart.visibility =
                if (service != null || bound || RemoteService.running) View.VISIBLE else View.GONE
        }
        // No permanent status line: the subtitle already shows device + state,
        // and the banner covers connecting/ready/error while not connected.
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
        if (adapter == null) { renderStatus("Không có Bluetooth"); return }
        if (!adapter.isEnabled) { startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 3); return }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        if (bound) return
        val intent = Intent(this, RemoteService::class.java)
        startForegroundService(intent); bound = bindService(intent, connection, Context.BIND_AUTO_CREATE)
        renderStatus("Đang chuẩn bị Bluetooth… Sau đó chọn thiết bị hoặc ghép đôi mới.")
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(request, permissions, results)
        if (request != 1) return
        if (hasPermissions()) startSession()
        else renderStatus("Chưa cấp quyền Bluetooth. Bấm Connect để cấp quyền rồi thử lại.")
    }

    private fun restartSession(attempt: Int = 0) {
        if (attempt > 0 && (isFinishing || isDestroyed)) return
        if (attempt == 0) stopSession()
        when {
            !RemoteService.running -> startSession()
            attempt < 20 -> layout.postDelayed({ restartSession(attempt + 1) }, 100)
            else -> renderStatus("Phiên cũ chưa dừng hẳn. Bấm Connect để bắt đầu lại.")
        }
    }

    private fun discoverable() {
        if (!hasPermissions()) { startSession(); return }
        startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
    }

    private fun chooseHost() {
        val devices = remote?.devices().orEmpty()
        MaterialAlertDialogBuilder(this).setTitle("Kết nối thiết bị")
            .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, index ->
                val device = devices[index]
                getSharedPreferences("ui", MODE_PRIVATE).edit()
                    .putString("lastDeviceName", device.name ?: device.address)
                    .putString("lastDeviceAddress", device.address).apply()
                remote?.connect(device)
                renderStatus(remote?.status ?: "Đang thay đổi kết nối…")
            }
            .setNeutralButton("Ghép đôi mới") { _, _ -> discoverable() }
            .setNegativeButton("Đóng", null).show()
    }

    private fun settings() {
        val panel = column().apply { setPadding(dp(24), dp(16), dp(24), dp(16)) }
        val info = packageManager.getPackageInfo(packageName, 0)
        val build = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        panel.addView(label("BlueRemote ${info.versionName} (build $build)"))
        lateinit var settingsDialog: androidx.appcompat.app.AlertDialog
        panel.addView(action("Kiểm tra cập nhật", true) {
            settingsDialog.dismiss(); checkUpdate(manual = true)
        })
        if (Build.VERSION.SDK_INT < 28) {
            settingsDialog = MaterialAlertDialogBuilder(this).setTitle("Cài đặt")
                .setView(ScrollView(this).apply { addView(panel) })
                .setPositiveButton("Đóng", null).show()
            return
        }
        panel.addView(com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            text = "Đảo chiều cuộn (con lăn và hai ngón)"; setTextColor(0xFF1B1B1B.toInt())
            isChecked = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("reverseScroll", false)
            setOnCheckedChangeListener { _, enabled -> getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("reverseScroll", enabled).apply() }
        })
        val sensitivity = label("Độ nhạy chuột & cuộn: ${touchpad.sensitivity}×")
        panel.addView(sensitivity)
        panel.addView(com.google.android.material.slider.Slider(this).apply {
            valueFrom = 0.25f; valueTo = 2f; stepSize = 0.25f; value = touchpad.sensitivity
            contentDescription = "Độ nhạy chuột và cuộn"
            addOnChangeListener { _, value, _ ->
                touchpad.sensitivity = value; wheel.sensitivity = value
                sensitivity.text = "Độ nhạy chuột & cuộn: $value×"
                getSharedPreferences("ui", MODE_PRIVATE).edit().putFloat("sensitivity", value).apply()
            }
        })
        panel.addView(com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            text = "Gửi chậm (60 ms/report)"; setTextColor(0xFF1B1B1B.toInt())
            isChecked = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("slowSend", false)
            setOnCheckedChangeListener { _, enabled ->
                getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("slowSend", enabled).apply()
                remote?.keyInterval = if (enabled) 60 else 30
            }
        })
        panel.addView(com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            text = "Bật ghi log debug"; setTextColor(0xFF1B1B1B.toInt()); isChecked = debug.enabled
            setOnCheckedChangeListener { _, enabled -> debug.enabled = enabled; remote?.debugSnapshot() }
        })
        panel.addView(action("Chọn profile HID", true) {
                val profiles = HidReports.Profile.values()
                MaterialAlertDialogBuilder(this@MainActivity).setTitle("Đổi profile cần quên ghép đôi cả hai máy")
                    .setItems(profiles.map { it.label }.toTypedArray()) { _, index ->
                        stopSession()
                        getSharedPreferences("debug", MODE_PRIVATE).edit().putString("profile", profiles[index].name).apply()
                        renderStatus("Đã chọn ${profiles[index].label}. Quên ghép đôi cả hai máy, bấm Connect rồi ghép lại.")
                    }.show()
        })
        panel.addView(label("Bật debug, thử kết nối/vuốt/gõ, sau đó Xuất log. Chọn hoặc tạo thư mục BlueRemote trong Bộ nhớ trong để lưu tại /storage/emulated/0/BlueRemote/. Log không chứa nội dung văn bản/phím gõ."))
        panel.addView(action("Chọn thư mục BlueRemote", true) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), 40)
        })
        panel.addView(action("Xuất log", true) { Toast.makeText(this@MainActivity, debug.export(), Toast.LENGTH_LONG).show() })
        panel.addView(action("Dừng phiên Bluetooth", true) { stopSession() })
        settingsDialog = MaterialAlertDialogBuilder(this).setTitle("Cài đặt").setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("Đóng", null).show()
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 3) {
            val adapter = getSystemService(BluetoothManager::class.java).adapter
            if (adapter?.isEnabled == true) startSession()
            else renderStatus("Bluetooth chưa bật. Bấm Connect để bật Bluetooth rồi thử lại.")
        }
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

    override fun onResume() {
        super.onResume()
        if (awaitingInstallPermission && packageManager.canRequestPackageInstalls()) {
            awaitingInstallPermission = false
            pendingInstallFile()?.let { installNow(it) }
        }
    }

    override fun onPause() { remote?.release(); super.onPause() }
    override fun onDestroy() {
        progressHandler.removeCallbacksAndMessages(null)
        updateDialog?.dismiss(); updateDialog = null
        remote?.onStatus = null; remote?.onRelease = null; remote?.onTransfer = null
        if (bound) unbindService(connection)
        super.onDestroy()
    }

    // ---- In-app update (public GitHub Releases, no token) ----

    private fun updatePrefs() = getSharedPreferences("update", MODE_PRIVATE)

    private fun currentBuild(): Int {
        val info = packageManager.getPackageInfo(packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    }

    private fun updateOnLaunch() {
        // A download from before rotation/process recreation takes precedence,
        // then an already-downloaded update, then the throttled auto-check.
        downloadState?.let { if (!it.done) { showDownloadProgress(it); return } }
        val pending = pendingInstallFile()
        if (pending != null) {
            val pendingBuild = updatePrefs().getInt("pendingBuild", -1)
            if (pendingBuild > currentBuild() && installerLaunchedBuild != pendingBuild) {
                showPendingInstallDialog(pending, pendingBuild); return
            }
            if (pendingBuild <= currentBuild()) clearPendingInstall()
        }
        // Debug builds (incl. Robolectric tests) never auto-check; manual check still works.
        if (BuildConfig.DEBUG) return
        val now = System.currentTimeMillis()
        if (UpdateCheck.shouldAutoCheck(now, updatePrefs().getLong("lastCheckMs", 0))) {
            checkUpdate(manual = false)
        }
    }

    private fun checkUpdate(manual: Boolean) {
        if (updateChecking || isFinishing || isDestroyed) return
        updateChecking = true
        updatePrefs().edit().putLong("lastCheckMs", System.currentTimeMillis()).apply()
        val progress = if (manual) showBusyDialog("Đang kiểm tra cập nhật…") else null
        updateExecutor.execute {
            val result = runCatching { Updater.checkLatest() }
            runOnUiThread {
                updateChecking = false
                progress?.dismiss()
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.fold(
                    onSuccess = { release ->
                        val skipped = updatePrefs().getInt("skippedBuild", -1)
                        when (UpdateCheck.decide(release.build, currentBuild(), skipped, manual)) {
                            UpdateDecision.AVAILABLE -> showUpdateDialog(release)
                            UpdateDecision.UP_TO_DATE -> if (manual) showMessage(
                                "Đã là bản mới nhất",
                                "BlueRemote đang ở build ${currentBuild()}, không có bản mới hơn."
                            )
                            UpdateDecision.SKIPPED -> Unit // User chose "Để sau" for this build.
                        }
                    },
                    onFailure = { error ->
                        if (manual) showMessage("Không kiểm tra được cập nhật", error.message ?: "Lỗi không rõ")
                        else debug.write("auto update check failed: ${error.message}")
                    }
                )
            }
        }
    }

    private fun showUpdateDialog(release: ReleaseInfo) {
        if (isFinishing || isDestroyed) return
        val version = release.versionName?.let { " $it" } ?: ""
        val panel = column().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        panel.addView(label("BlueRemote$version (build ${release.build}) đã sẵn sàng. " +
            "Bản đang dùng: build ${currentBuild()}."))
        if (release.notes.isNotBlank()) {
            val notes = TextView(this).apply {
                text = release.notes; textSize = 14f; setTextColor(0xFF334155.toInt())
            }
            panel.addView(ScrollView(this).apply { addView(notes) },
                LinearLayout.LayoutParams(-1, dp(220)))
        }
        fun later() = updatePrefs().edit().putInt("skippedBuild", release.build).apply()
        updateDialog = MaterialAlertDialogBuilder(this)
            .setTitle("Có bản cập nhật mới")
            .setView(panel)
            .setPositiveButton("Cập nhật ngay") { _, _ -> startDownload(release) }
            .setNegativeButton("Để sau") { _, _ -> later() }
            .setOnCancelListener { later() }
            .show()
    }

    private fun startDownload(release: ReleaseInfo) {
        downloadState?.let { if (!it.done) { showDownloadProgress(it); return } }
        val state = DownloadState(release)
        downloadState = state
        showDownloadProgress(state)
        updateExecutor.execute {
            val dir = File(cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // Drop stale partials/old builds.
            val part = File(dir, "BlueRemote-build${release.build}.apk.part")
            val destination = File(dir, "BlueRemote-build${release.build}.apk")
            try {
                Updater.download(release, part, { state.cancelled }) { downloaded, total ->
                    state.downloaded = downloaded; state.total = total
                }
                val problem = Updater.verify(this, part, release, currentBuild())
                if (problem != null) throw UpdateException(problem)
                if (!part.renameTo(destination)) throw UpdateException("Không lưu được file cập nhật")
                updatePrefs().edit()
                    .putString("pendingPath", destination.absolutePath)
                    .putInt("pendingBuild", release.build).apply()
                state.file = destination
            } catch (error: CancellationException) {
                part.delete()
            } catch (error: Exception) {
                part.delete()
                state.error = error.message ?: "Tải cập nhật thất bại"
            } finally {
                state.done = true
            }
        }
    }

    private fun showDownloadProgress(state: DownloadState) {
        if (isFinishing || isDestroyed) return
        val panel = column().apply { setPadding(dp(24), dp(16), dp(24), dp(8)) }
        val status = label("Đang tải bản cập nhật build ${state.release.build}…")
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; isIndeterminate = true
        }
        panel.addView(status); panel.addView(bar)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Đang cập nhật")
            .setView(panel)
            .setCancelable(false)
            .setNegativeButton("Hủy tải") { _, _ -> state.cancelled = true }
            .show()
        updateDialog = dialog
        fun megabytes(bytes: Long) = String.format(java.util.Locale.US, "%.1f MB", bytes / 1_000_000.0)
        val tick = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed || !dialog.isShowing) return
                if (state.done) {
                    dialog.dismiss()
                    if (downloadState === state) downloadState = null
                    when {
                        state.cancelled -> Toast.makeText(
                            this@MainActivity, "Đã hủy tải cập nhật", Toast.LENGTH_SHORT).show()
                        state.error != null -> showMessage("Không cập nhật được", state.error!!)
                        state.file != null -> installNow(state.file!!)
                    }
                    return
                }
                if (state.total > 0) {
                    bar.isIndeterminate = false
                    bar.progress = (state.downloaded * 100 / state.total).toInt()
                    status.text = "Đang tải build ${state.release.build}: " +
                        "${megabytes(state.downloaded)} / ${megabytes(state.total)} (${bar.progress}%)"
                }
                progressHandler.postDelayed(this, 250)
            }
        }
        progressHandler.post(tick)
    }

    private fun showPendingInstallDialog(file: File, build: Int) {
        if (isFinishing || isDestroyed) return
        updateDialog = MaterialAlertDialogBuilder(this)
            .setTitle("Bản cập nhật đã tải sẵn")
            .setMessage("BlueRemote build $build đã tải xong và kiểm tra đạt. Cài ngay?")
            .setPositiveButton("Cập nhật ngay") { _, _ -> installNow(file) }
            .setNegativeButton("Để sau") { _, _ ->
                updatePrefs().edit().putInt("skippedBuild", build).apply()
                clearPendingInstall()
            }
            .show()
    }

    private fun installNow(file: File) {
        if (isFinishing || isDestroyed) return
        if (!packageManager.canRequestPackageInstalls()) {
            awaitingInstallPermission = true
            updateDialog = MaterialAlertDialogBuilder(this)
                .setTitle("Cần quyền cài ứng dụng")
                .setMessage("Android cần Lộc cho phép BlueRemote cài ứng dụng từ nguồn này. " +
                    "Bật quyền ở màn hình tiếp theo rồi quay lại, app sẽ cài tiếp bản đã tải.")
                .setPositiveButton("Mở cài đặt") { _, _ ->
                    startActivity(Updater.unknownSourcesIntent(this))
                }
                .setNegativeButton("Để sau") { _, _ -> awaitingInstallPermission = false }
                .show()
            return
        }
        installerLaunchedBuild = updatePrefs().getInt("pendingBuild", -1)
        try {
            startActivity(Updater.installIntent(this, file))
        } catch (error: Exception) {
            showMessage("Không mở được trình cài đặt", error.message ?: "Lỗi không rõ")
        }
    }

    private fun pendingInstallFile(): File? {
        val path = updatePrefs().getString("pendingPath", null) ?: return null
        return File(path).takeIf { it.isFile }
    }

    private fun clearPendingInstall() {
        pendingInstallFile()?.delete()
        updatePrefs().edit().remove("pendingPath").remove("pendingBuild").apply()
    }

    private fun showBusyDialog(message: String): androidx.appcompat.app.AlertDialog {
        val panel = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
            addView(ProgressBar(this@MainActivity))
            addView(label(message).apply { setPadding(dp(16), 0, 0, 0) })
        }
        return MaterialAlertDialogBuilder(this).setView(panel).setCancelable(false).show()
            .also { updateDialog = it }
    }

    private fun showMessage(title: String, message: String) {
        if (isFinishing || isDestroyed) return
        updateDialog = MaterialAlertDialogBuilder(this)
            .setTitle(title).setMessage(message)
            .setPositiveButton("Đóng", null).show()
    }
}
