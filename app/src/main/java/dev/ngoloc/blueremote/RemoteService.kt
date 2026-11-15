package dev.ngoloc.blueremote

import android.app.*
import android.bluetooth.*
import android.content.Intent
import android.os.*

@android.annotation.TargetApi(28)
@android.annotation.SuppressLint("MissingPermission") // Activity checks CONNECT before starting this private service.
class RemoteService : Service(), RemoteInput {
    inner class LocalBinder : Binder() { val service get() = this@RemoteService }
    private val adapter get() = getSystemService(BluetoothManager::class.java).adapter
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var registered = false
    var status = "Đang đăng ký Bluetooth HID…"; private set
    var onStatus: ((String) -> Unit)? = null
    private var buttons = 0
    private var destroyed = false
    private val debug by lazy { DebugLog(this) }
    private val handler = Handler(Looper.getMainLooper())
    private val keys = KeyQueue()
    private var pendingX = 0
    private var pendingY = 0
    private var pendingWheel = 0
    private var absoluteMode = false
    private var absoluteX = 16384
    private var absoluteY = 16384
    private var pointPending = false
    private var clickRelease = false
    private var lastKeyboard = HidReports.keyboard()
    var keyInterval = 30L
    private var nextKeyAt = 0L
    private val pump = object : Runnable {
        override fun run() {
            if (host != null) {
                if (clickRelease) { sendPointer(buttons); clickRelease = false }
                flushPointer()
                if (SystemClock.uptimeMillis() >= nextKeyAt) {
                    keys.next()?.let {
                        lastKeyboard = it
                        if (!send(2, it)) { keys.clear(); send(2, HidReports.keyboard()) }
                        nextKeyAt = SystemClock.uptimeMillis() + keyInterval
                    }
                }
            }
            handler.postDelayed(this, 16)
        }
    }
    var onRelease: (() -> Unit)? = null
    private fun update(value: String) { status = value; debug.write("state=$value"); onStatus?.invoke(value) }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, active: Boolean) {
            debug.write("HID registration active=$active")
            registered = active
            if (!active) { host = null; release() }
            update(if (active) "Sẵn sàng — chọn thiết bị đã ghép đôi" else "HID đã bị hủy đăng ký. Dừng rồi bật lại phiên.")
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            debug.write("connection state=$state")
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device; buttons = 0; release()
                update("Đã kết nối: ${device.name ?: device.address}")
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (host == device) host = null
                release(); update("Đã ngắt kết nối")
            } else update("Đang thay đổi kết nối…")
        }
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, size: Int) {
            debug.write("GET_REPORT type=$type id=$id size=$size")
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && id.toInt() in 1..3) {
                val report = when (id.toInt()) {
                    1 -> HidReports.mouse(if (absoluteMode) 0 else buttons)
                    2 -> lastKeyboard
                    else -> HidReports.absolute(if (absoluteMode) buttons else 0, absoluteX, absoluteY)
                }
                hid?.replyReport(device, type, id, report)
            } else hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
        }
        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            debug.write("SET_PROTOCOL=$protocol (0=boot,1=report)")
            if (protocol.toInt() == 0) update("Máy đích yêu cầu boot protocol; hãy quên ghép đôi rồi ghép lại")
        }
        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            debug.write("SET_REPORT type=$type id=$id length=${data.size}")
            hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
        }
    }
    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (destroyed) { adapter?.closeProfileProxy(profile, proxy); return }
            hid = proxy as BluetoothHidDevice
            val info = BluetoothHidDeviceAppSdpSettings("BlueRemote", "Mouse and keyboard", "BlueRemote", 0xC0.toByte(), HidReports.descriptor)
            debug.write("register descriptor=${HidReports.descriptor.joinToString("") { "%02x".format(it) }}")
            if (!proxy.registerApp(info, null, null, mainExecutor, callback)) update("Không đăng ký được HID trên điện thoại này")
        }
        override fun onServiceDisconnected(profile: Int) {
            hid = null; host = null; registered = false; buttons = 0
            release()
            update("Bluetooth không khả dụng. Dừng rồi bật lại phiên.")
        }
    }
    override fun onCreate() {
        super.onCreate()
        handler.post(pump)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("remote", "Phiên điều khiển", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "remote").setContentTitle("BlueRemote đang hoạt động")
            .setContentText("Mở ứng dụng để điều khiển hoặc dừng phiên")
            .setSmallIcon(android.R.drawable.ic_menu_compass).setContentIntent(open).build())
        if (adapter?.getProfileProxy(this, listener, BluetoothProfile.HID_DEVICE) != true) update("Thiết bị không cung cấp HID profile")
    }
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent) = LocalBinder()
    fun devices(): List<BluetoothDevice> = adapter?.bondedDevices?.toList().orEmpty().sortedBy { it.name ?: it.address }
    fun connect(device: BluetoothDevice) {
        if (!registered) { update("HID chưa sẵn sàng"); return }
        if (host != null) { update("Dừng phiên hiện tại trước khi đổi thiết bị"); return }
        if (hid?.connect(device) != true) update("Không bắt đầu được kết nối")
    }
    private fun send(id: Int, data: ByteArray): Boolean {
        val device = host ?: return false
        val sent = hid?.sendReport(device, id, data) == true
        if (debug.enabled) debug.write("SEND id=$id length=${data.size} accepted=$sent payload=${if (id == 2) "keyboard-redacted" else data.joinToString("") { "%02x".format(it) }}")
        if (!sent) update("Không gửi được thao tác — dừng gửi và kết nối lại")
        return sent
    }
    override fun move(x: Int, y: Int) {
        if (host == null) return
        pendingX = (pendingX + x).coerceIn(-1024, 1024)
        pendingY = (pendingY + y).coerceIn(-1024, 1024)
    }
    override fun point(x: Int, y: Int) {
        if (host == null) return
        absoluteX = x; absoluteY = y; pointPending = true
    }
    fun setAbsolute(enabled: Boolean) { release(); absoluteMode = enabled }
    private fun flushPointer() {
        if (pointPending && absoluteMode) { sendPointer(buttons); pointPending = false }
        if (pendingX != 0 || pendingY != 0 || pendingWheel != 0) {
            val dx = pendingX.coerceIn(-127, 127); val dy = pendingY.coerceIn(-127, 127)
            val wheel = pendingWheel.coerceIn(-127, 127)
            send(1, HidReports.mouse(if (absoluteMode) 0 else buttons, dx, dy, wheel))
            pendingX -= dx; pendingY -= dy; pendingWheel -= wheel
        }
    }
    private fun sendPointer(mask: Int) {
        if (absoluteMode) send(3, HidReports.absolute(mask, absoluteX, absoluteY))
        else send(1, HidReports.mouse(mask))
    }
    override fun scroll(amount: Int) { if (host != null) pendingWheel = (pendingWheel + amount).coerceIn(-127, 127) }
    fun hold(down: Boolean) { buttons = if (down && host != null) 1 else 0; sendPointer(buttons) }
    override fun click(right: Boolean) {
        if (host == null || clickRelease) return
        flushPointer(); sendPointer(buttons or if (right) 2 else 1); clickRelease = true
    }
    fun key(code: Int, modifiers: Int = 0) {
        if (host == null) { update("Chưa kết nối"); return }
        if (!keys.add(listOf(KeyStroke(code, modifiers)))) update("Hàng đợi đầy")
    }
    fun text(value: String, telex: Boolean): String {
        if (host == null) return "Chưa kết nối"
        if (keys.busy) return "Đang gửi. Chờ hoặc chọn Hủy gửi."
        return try {
            val encoded = TextEncoder.encode(value, telex)
            if (keys.add(encoded)) "Đã xếp ${encoded.size} phím; khoảng ${encoded.size * keyInterval * 2 / 1000} giây. Giữ app mở."
            else "Đoạn văn bản quá dài"
        } catch (error: IllegalArgumentException) { error.message ?: "Văn bản không hỗ trợ" }
    }
    override fun release() {
        keys.clear(); lastKeyboard = HidReports.keyboard()
        pendingX = 0; pendingY = 0; pendingWheel = 0; pointPending = false; clickRelease = false
        buttons = 0; sendPointer(0); send(2, lastKeyboard); onRelease?.invoke()
    }
    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        release(); host?.let { hid?.disconnect(it) }; hid?.unregisterApp()
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        onStatus?.invoke("Phiên đã dừng"); onStatus = null
        super.onDestroy()
    }
}
