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
    var onRelease: (() -> Unit)? = null
    private fun update(value: String) { status = value; onStatus?.invoke(value) }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, active: Boolean) {
            registered = active
            if (!active) { host = null; buttons = 0 }
            update(if (active) "Sẵn sàng — chọn thiết bị đã ghép đôi" else "HID đã bị hủy đăng ký. Dừng rồi bật lại phiên.")
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device; buttons = 0; release()
                update("Đã kết nối: ${device.name ?: device.address}")
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (host == device) host = null
                buttons = 0; onRelease?.invoke(); update("Đã ngắt kết nối")
            } else update("Đang thay đổi kết nối…")
        }
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, size: Int) {
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && id.toInt() in 1..2) {
                hid?.replyReport(device, type, id, if (id.toInt() == 1) HidReports.mouse(buttons) else HidReports.keyboard())
            } else hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
        }
    }
    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (destroyed) { adapter?.closeProfileProxy(profile, proxy); return }
            hid = proxy as BluetoothHidDevice
            val info = BluetoothHidDeviceAppSdpSettings("BlueRemote", "Mouse and keyboard", "BlueRemote", 0xC0.toByte(), HidReports.descriptor)
            if (!proxy.registerApp(info, null, null, mainExecutor, callback)) update("Không đăng ký được HID trên điện thoại này")
        }
        override fun onServiceDisconnected(profile: Int) {
            hid = null; host = null; registered = false; buttons = 0
            update("Bluetooth không khả dụng. Dừng rồi bật lại phiên.")
        }
    }
    override fun onCreate() {
        super.onCreate()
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
    private fun send(id: Int, data: ByteArray) { host?.let { if (hid?.sendReport(it, id, data) != true) update("Không gửi được thao tác") } }
    override fun move(x: Int, y: Int) {
        var dx = x; var dy = y
        while (dx != 0 || dy != 0) {
            val sx = dx.coerceIn(-127, 127); val sy = dy.coerceIn(-127, 127)
            send(1, HidReports.mouse(buttons, sx, sy)); dx -= sx; dy -= sy
        }
    }
    override fun scroll(amount: Int) = send(1, HidReports.mouse(buttons, wheel = amount))
    fun hold(down: Boolean) { buttons = if (down) 1 else 0; send(1, HidReports.mouse(buttons)) }
    override fun click(right: Boolean) { send(1, HidReports.mouse(buttons or if (right) 2 else 1)); send(1, HidReports.mouse(buttons)) }
    fun key(code: Int, modifiers: Int = 0) { send(2, HidReports.keyboard(code, modifiers)); send(2, HidReports.keyboard()) }
    override fun release() { buttons = 0; send(1, HidReports.mouse(0)); send(2, HidReports.keyboard()); onRelease?.invoke() }
    override fun onDestroy() {
        destroyed = true
        release(); host?.let { hid?.disconnect(it) }; hid?.unregisterApp()
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        onStatus?.invoke("Phiên đã dừng"); onStatus = null
        super.onDestroy()
    }
}
