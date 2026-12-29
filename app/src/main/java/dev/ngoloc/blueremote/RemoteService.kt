package dev.ngoloc.blueremote

import android.app.*
import android.bluetooth.*
import android.content.Intent
import android.os.*

@android.annotation.TargetApi(28)
@android.annotation.SuppressLint("MissingPermission") // Activity checks CONNECT before starting this private service.
class RemoteService : Service(), RemoteInput {
    companion object {
        var running = false; private set
        const val ACTION_DISCONNECT = "dev.ngoloc.blueremote.DISCONNECT"
        const val ACTION_CLOSE = "dev.ngoloc.blueremote.CLOSE_APP"
    }
    private var foregroundStarted = false
    inner class LocalBinder : Binder() { val service get() = this@RemoteService }
    private val adapter get() = getSystemService(BluetoothManager::class.java).adapter
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    /** Device we asked to connect; its failure events are ours to report, others are not. */
    private var pending: BluetoothDevice? = null
    private var registered = false
    var status = "Đang đăng ký Bluetooth HID…"; private set
    var onStatus: ((String) -> Unit)? = null
    private var buttons = 0
    private var destroyed = false
    private val debug by lazy { DebugLog(this) }
    private val profile by lazy {
        HidReports.Profile.valueOf(getSharedPreferences("debug", MODE_PRIVATE).getString("profile", "COMBINED") ?: "COMBINED")
    }
    private var bootProtocol = false
    fun debugSnapshot() {
        debug.write("snapshot profile=$profile registered=$registered connected=${host != null} boot=$bootProtocol descriptor=${HidReports.descriptor(profile).joinToString("") { "%02x".format(it) }}")
    }
    private val handler = Handler(Looper.getMainLooper())
    private val keys = KeyQueue()
    private var pendingX = 0
    private var pendingY = 0
    private var pendingWheel = 0
    private var clickRelease = false
    private var lastKeyboard = HidReports.keyboard()
    private var lastConsumer = 0
    private val consumerRelease = Runnable {
        lastConsumer = 0
        send(HidReports.ID_CONSUMER, HidReports.consumer())
    }
    var keyInterval = 30L
    private var nextKeyAt = 0L
    data class Transfer(val done: Int, val total: Int, val state: String)
    var transfer = Transfer(0, 0, "Chưa gửi"); private set
    var onTransfer: ((Transfer) -> Unit)? = null
    val connected get() = host != null
    val hostName get() = host?.let { it.name ?: it.address }
    val hostAddress get() = host?.address
    val pendingName get() = pending?.let { it.name ?: it.address }
    val pendingAddress get() = pending?.address
    val isRegistered get() = registered
    /** Consumer keys need the combined profile and report protocol on the host. */
    val consumerReady get() = connected && profile == HidReports.Profile.COMBINED && !bootProtocol
    /**
     * Explicit disconnect (UI or notification) suppresses auto-reconnect
     * until the user explicitly connects again; the activity's retry loop
     * checks this so a notification Disconnect is never resurrected.
     */
    var suppressAutoReconnect = false; private set
    var onUserDisconnect: (() -> Unit)? = null
    var onCloseApp: (() -> Unit)? = null
    fun allowAutoReconnect() { suppressAutoReconnect = false }
    fun disconnect() {
        suppressAutoReconnect = true
        release()
        val targets = listOfNotNull(host, pending).distinct()
        if (targets.isEmpty()) { updateNotification(); return }
        val accepted = targets.map { hid?.disconnect(it) == true }
        // If Bluetooth refused every disconnect there will be no callback to
        // clear state; clear it here so input/session do not zombie.
        if (accepted.none { it }) { host = null; pending = null }
        updateNotification()
    }
    private fun disconnectFromNotification() {
        onUserDisconnect?.invoke() // Cancel activity retries immediately.
        disconnect()
        update("Đã ngắt kết nối")
    }
    /** Quick close: drop the host, remove notification, finish UI, stop service. */
    private fun closeApp() {
        suppressAutoReconnect = true
        onUserDisconnect?.invoke()
        release()
        listOfNotNull(host, pending).distinct().forEach { hid?.disconnect(it) }
        host = null; pending = null
        foregroundStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(1)
        onCloseApp?.invoke()
        stopSelf()
    }
    private fun progress(state: String) {
        transfer = transfer.copy(done = transfer.total - keys.remainingReports, state = state)
        onTransfer?.invoke(transfer)
    }
    private val pump = object : Runnable {
        override fun run() {
            if (host != null) {
                if (clickRelease) { sendPointer(buttons); clickRelease = false }
                flushPointer()
                if (SystemClock.uptimeMillis() >= nextKeyAt) {
                    keys.next()?.let {
                        lastKeyboard = it
                        send(HidReports.ID_KEYBOARD, it)
                        if (host != null) progress(if (keys.busy) "Đang phát phím" else "Đã phát hết phím — chưa xác nhận nội dung máy đích")
                        nextKeyAt = SystemClock.uptimeMillis() + keyInterval
                    }
                }
            }
            handler.postDelayed(this, 16)
        }
    }
    var onRelease: (() -> Unit)? = null
    private fun update(value: String) {
        status = value; debug.write("state=$value"); updateNotification(); onStatus?.invoke(value)
    }

    /** Ongoing notification mirrors the reference: "<device> connected" + tap to control. */
    private fun updateNotification() {
        if (!foregroundStarted) return
        val name = hostName ?: pendingName
            ?: getSharedPreferences("ui", MODE_PRIVATE).getString("lastDeviceName", null)
        val state = when {
            suppressAutoReconnect -> "disconnected" // User intent, even while BT teardown finishes.
            host != null -> "connected"
            pending != null -> "connecting"
            else -> "disconnected"
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun actionIntent(code: Int, action: String) = PendingIntent.getService(
            this, code, Intent(this, RemoteService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = Notification.Builder(this, "remote")
            .setContentTitle(NotificationText.title(name, state))
            .setContentText(NotificationText.TEXT)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        for (label in NotificationText.actions(state)) {
            val action = if (label == "Disconnect") ACTION_DISCONNECT else ACTION_CLOSE
            val code = if (label == "Disconnect") 1 else 2
            builder.addAction(
                Notification.Action.Builder(null, label, actionIntent(code, action)).build()
            )
        }
        val notification = builder.build()
        getSystemService(NotificationManager::class.java).notify(1, notification)
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, active: Boolean) {
            debug.write("HID registration active=$active")
            registered = active
            if (!active) { host = null; pending = null; release() }
            update(if (active) "Sẵn sàng — chọn thiết bị đã ghép đôi" else "HID đã bị hủy đăng ký. Dừng rồi bật lại phiên.")
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            debug.write("connection state=$state device=${device.address} host=${host?.address} pending=${pending?.address}")
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> when {
                    device == host -> Unit // Duplicate event for the current host changes nothing.
                    host != null -> {
                        // A second paired device must never steal the session from the current host.
                        hid?.disconnect(device)
                        update("Đã từ chối thiết bị thứ hai; vẫn kết nối: ${host?.name ?: host?.address}")
                    }
                    else -> {
                        suppressAutoReconnect = false
                        bootProtocol = false
                        host = device; pending = null; buttons = 0; release(); debugSnapshot()
                        update("Đã kết nối: ${device.name ?: device.address}")
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> when {
                    device == host -> { host = null; pending = null; release(); update("Đã ngắt kết nối") }
                    device == pending -> { pending = null; release(); update("Không kết nối được thiết bị đã chọn") }
                    // Another device coming and going must not release input or overwrite status.
                    else -> debug.write("ignored disconnect from non-host device")
                }
                else -> if (host == null || device == host || device == pending) update("Đang thay đổi kết nối…")
            }
        }
        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, size: Int) {
            debug.write("GET_REPORT type=$type id=$id size=$size")
            if (host != null && device != host) { hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ); return }
            val logicalId = (1..3).firstOrNull { HidReports.wireId(profile, it, bootProtocol) == id.toInt() }
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && logicalId != null) {
                val report = when (logicalId) {
                    HidReports.ID_KEYBOARD -> lastKeyboard
                    HidReports.ID_CONSUMER -> HidReports.consumer(lastConsumer)
                    else -> HidReports.mouse(buttons)
                }
                val payload = HidReports.payload(logicalId, report, bootProtocol)
                hid?.replyReport(device, type, id, HidReports.reply(payload, id.toInt(), size))
            } else hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
        }
        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            debug.write("SET_PROTOCOL=$protocol (0=boot,1=report)")
            if (host != null && device != host) return
            release()
            bootProtocol = protocol.toInt() == 0
            release()
        }
        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            debug.write("SET_REPORT type=$type id=$id length=${data.size}")
            if (host != null && device != host) { hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ); return }
            hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
        }
    }
    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profileId: Int, proxy: BluetoothProfile) {
            if (destroyed) { adapter?.closeProfileProxy(profileId, proxy); return }
            hid = proxy as BluetoothHidDevice
            val info = BluetoothHidDeviceAppSdpSettings("BlueRemote ${profile.name}", "Mouse and keyboard", "BlueRemote", profile.subclass, HidReports.descriptor(profile))
            debugSnapshot()
            if (!proxy.registerApp(info, null, null, mainExecutor, callback)) update("Không đăng ký được HID trên điện thoại này")
        }
        override fun onServiceDisconnected(profile: Int) {
            hid = null; host = null; pending = null; registered = false; buttons = 0
            release()
            update("Bluetooth không khả dụng. Dừng rồi bật lại phiên.")
        }
    }
    override fun onCreate() {
        super.onCreate()
        running = true
        keyInterval = if (getSharedPreferences("ui", MODE_PRIVATE).getBoolean("slowSend", false)) 60L else 30L
        handler.post(pump)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("remote", "Connection", NotificationManager.IMPORTANCE_LOW)
        )
        // Placeholder until updateNotification fills in device + state below.
        startForeground(1, Notification.Builder(this, "remote")
            .setContentTitle(NotificationText.title(null, "disconnected"))
            .setContentText(NotificationText.TEXT)
            .setSmallIcon(android.R.drawable.ic_menu_compass).build())
        foregroundStarted = true
        updateNotification()
        if (adapter?.getProfileProxy(this, listener, BluetoothProfile.HID_DEVICE) != true) update("Thiết bị không cung cấp HID profile")
    }
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> disconnectFromNotification()
            ACTION_CLOSE -> closeApp()
        }
        return START_NOT_STICKY
    }
    override fun onBind(intent: Intent) = LocalBinder()
    fun devices(): List<BluetoothDevice> = adapter?.bondedDevices?.toList().orEmpty().sortedBy { it.name ?: it.address }
    fun connect(device: BluetoothDevice) {
        suppressAutoReconnect = false // Explicit connect re-arms auto-reconnect.
        if (!registered) { update("HID chưa sẵn sàng"); return }
        if (host != null) { update("Ngắt kết nối máy hiện tại trước khi đổi thiết bị"); return }
        if (pending != null) { update("Đang kết nối thiết bị đã chọn; chờ hoặc dừng phiên để chọn lại"); return }
        pending = device
        if (hid?.connect(device) != true) { pending = null; update("Không bắt đầu được kết nối") }
    }
    private fun send(id: Int, data: ByteArray): Boolean {
        val device = host ?: return false
        val wireId = HidReports.wireId(profile, id, bootProtocol) ?: return false
        val payload = HidReports.payload(id, data, bootProtocol)
        val sent = hid?.sendReport(device, wireId, payload) == true
        if (debug.enabled) debug.write("SEND logicalId=$id wireId=$wireId length=${payload.size} localAccepted=$sent receiverConfirmed=unknown payload=${if (id == HidReports.ID_KEYBOARD) "keyboard-redacted" else payload.joinToString("") { "%02x".format(it) }}")
        if (!sent) {
            // A failed release must not let later input continue against unknown host state.
            host = null; pending = null
            release()
            hid?.disconnect(device)
            update("Lỗi gửi HID: đã dừng đầu vào và yêu cầu ngắt kết nối. Kết nối lại để tiếp tục.")
        }
        return sent
    }
    override fun move(x: Int, y: Int) {
        if (host == null || profile == HidReports.Profile.KEYBOARD) return
        pendingX = (pendingX + x).coerceIn(-1024, 1024)
        pendingY = (pendingY + y).coerceIn(-1024, 1024)
    }
    private fun flushPointer() {
        if (pendingX != 0 || pendingY != 0 || pendingWheel != 0) {
            val dx = pendingX.coerceIn(-127, 127); val dy = pendingY.coerceIn(-127, 127)
            val wheel = pendingWheel.coerceIn(-127, 127)
            if (send(HidReports.ID_MOUSE, HidReports.mouse(buttons, dx, dy, wheel))) {
                pendingX -= dx; pendingY -= dy; pendingWheel -= wheel
            }
        }
    }
    private fun sendPointer(mask: Int) {
        send(HidReports.ID_MOUSE, HidReports.mouse(mask))
    }
    override fun scroll(amount: Int) { if (host != null && profile != HidReports.Profile.KEYBOARD) pendingWheel = (pendingWheel + amount).coerceIn(-127, 127) }
    override fun hold(down: Boolean) {
        if (profile == HidReports.Profile.KEYBOARD) return
        buttons = if (down && host != null) 1 else 0; sendPointer(buttons)
    }
    override fun click(mask: Int) {
        if (host == null || clickRelease || profile == HidReports.Profile.KEYBOARD) return
        if (mask !in intArrayOf(1, 2, 4)) return
        flushPointer(); sendPointer(buttons or mask); clickRelease = host != null
    }
    fun key(code: Int, modifiers: Int = 0) {
        if (profile == HidReports.Profile.MOUSE) { update("Profile chỉ chuột: đổi sang bàn phím trong Cài đặt"); return }
        if (host == null) { update("Chưa kết nối"); return }
        if (keys.busy) { update("Đang gửi văn bản; dừng gửi trước khi dùng phím PC"); return }
        if (keys.add(listOf(KeyStroke(code, modifiers)))) {
            transfer = Transfer(0, 2, "Đang phát phím"); onTransfer?.invoke(transfer)
        } else update("Hàng đợi đầy")
    }
    /** Back/Home/Menu consumer keys; free and unlocked, combined profile only. */
    fun consumerKey(usage: Int) {
        if (profile != HidReports.Profile.COMBINED) { update("Back/Home/Menu cần profile Chuột + bàn phím trong Cài đặt"); return }
        if (host == null) { update("Chưa kết nối"); return }
        if (bootProtocol) { update("Máy đích đang ở boot protocol; Back/Home/Menu cần report protocol"); return }
        handler.removeCallbacks(consumerRelease)
        lastConsumer = usage
        if (send(HidReports.ID_CONSUMER, HidReports.consumer(usage))) {
            handler.postDelayed(consumerRelease, 40)
        } else lastConsumer = 0
    }
    /**
     * Direct-mode edit queued atomically: [backspaces] deletes, then the new
     * suffix, so autocorrect rewrites land in order at the slow-send pace.
     * Always raw HID exactly as typed — no Telex/language conversion; the
     * host's own input engine composes, like a plain Bluetooth keyboard.
     */
    fun directEdit(backspaces: Int, suffix: String): SendResult {
        if (profile == HidReports.Profile.MOUSE) return SendResult(false, "Profile chỉ chuột không gửi bàn phím")
        if (host == null) return SendResult(false, "Chưa kết nối")
        if (keys.busy) return SendResult(false, "Đang gửi")
        return try {
            val strokes = List(backspaces) { KeyStroke(42) } + TextEncoder.encodeLenient(suffix)
            if (strokes.isEmpty()) return SendResult(true, "")
            if (keys.add(strokes)) {
                transfer = Transfer(0, strokes.size * 2, "Đang phát phím"); onTransfer?.invoke(transfer)
                SendResult(true, "")
            } else SendResult(false, "Hàng đợi đầy")
        } catch (error: IllegalArgumentException) { SendResult(false, error.message ?: "Văn bản không hỗ trợ") }
    }
    data class SendResult(val queued: Boolean, val message: String)
    fun text(value: String, telex: Boolean, lenient: Boolean = false): SendResult {
        if (profile == HidReports.Profile.MOUSE) return SendResult(false, "Profile chỉ chuột không gửi bàn phím")
        if (host == null) return SendResult(false, "Chưa kết nối")
        if (keys.busy) return SendResult(false, "Đang gửi. Chờ hoặc chọn Dừng gửi.")
        return try {
            val encoded = when {
                lenient -> TextEncoder.encodeLenient(value)
                else -> try {
                    TextEncoder.encode(value, telex)
                } catch (error: IllegalArgumentException) {
                    // Compose chunk with Vietnamese text while language is
                    // English US: fall back to Telex keystrokes instead of
                    // failing the send outright.
                    if (telex) throw error
                    TextEncoder.encode(value, telex = true)
                }
            }
            if (encoded.isEmpty()) return SendResult(false, "Nhập nội dung trước")
            if (keys.add(encoded)) {
                transfer = Transfer(0, encoded.size * 2, "Đang phát phím"); onTransfer?.invoke(transfer)
                SendResult(true, "Đã xếp ${encoded.size} phím. Giữ app mở; bản nháp được giữ nguyên.")
            } else SendResult(false, "Đoạn văn bản quá dài")
        } catch (error: IllegalArgumentException) { SendResult(false, error.message ?: "Văn bản không hỗ trợ") }
    }
    override fun release() {
        if (keys.busy) progress("Đã dừng — máy đích có thể mới nhận một phần. Bản nháp vẫn được giữ.")
        keys.clear(); lastKeyboard = HidReports.keyboard()
        handler.removeCallbacks(consumerRelease)
        val hadConsumer = lastConsumer != 0; lastConsumer = 0
        pendingX = 0; pendingY = 0; pendingWheel = 0; clickRelease = false
        buttons = 0; sendPointer(0); send(HidReports.ID_KEYBOARD, lastKeyboard)
        if (hadConsumer) send(HidReports.ID_CONSUMER, HidReports.consumer())
        onRelease?.invoke()
    }
    override fun onDestroy() {
        destroyed = true
        running = false
        foregroundStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(1)
        handler.removeCallbacksAndMessages(null)
        release(); host?.let { hid?.disconnect(it) }; hid?.unregisterApp()
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        onStatus?.invoke("Phiên đã dừng"); onStatus = null
        super.onDestroy()
    }
}
