package dev.ngoloc.blueremote

import android.Manifest
import android.app.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.bluetooth.*
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.*
import android.provider.Settings as AndroidSettings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.google.android.material.tabs.TabLayout
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

/**
 * Stage 1 AppGround-parity shell, clean-room on BlueRemote: navigation drawer
 * (Mouse/Keyboard, Multimedia, PC keyboard, Numpad, Presenter, Bluetooth
 * devices), settings bottom sheet (Controls/Mouse/Keyboard/Display), every
 * former PRO feature unlocked with no badges. Code scanner and custom layouts
 * are Stage 2 and intentionally absent. HID descriptor unchanged from 0.10.
 */
@android.annotation.TargetApi(28) // onCreate exits before constructing HID UI on Android 8.
@android.annotation.SuppressLint("MissingPermission") // Session entry checks runtime permissions.
class MainActivity : AppCompatActivity() {
    private enum class Screen(val title: String) {
        MOUSE("Mouse / Keyboard"), MULTIMEDIA("Multimedia"), PC("PC keyboard"),
        NUMPAD("Numpad"), PRESENTER("Presenter"), DEVICES("New connection"),
        SETUP("New connection"), TEXT("Mouse / Keyboard")
    }

    private var remote: RemoteService? = null
    private var bound = false
    private lateinit var settings: AppSettings
    private lateinit var palette: Palette
    private lateinit var root: FrameLayout
    private lateinit var layout: LinearLayout
    private lateinit var screenTitle: TextView
    private lateinit var deviceSubtitle: TextView
    private lateinit var banner: LinearLayout
    private lateinit var bannerTitle: TextView
    private lateinit var bannerText: TextView
    private lateinit var bannerConnect: com.google.android.material.button.MaterialButton
    private lateinit var bannerRestart: com.google.android.material.button.MaterialButton
    private lateinit var drag: MaterialSwitch
    private lateinit var touchpad: Touchpad
    private lateinit var wheel: ScrollWheel
    private lateinit var laserPad: Touchpad
    private lateinit var keyboard: KeyboardPanel
    private lateinit var pcPanel: KeyboardPanel
    private lateinit var mousePane: LinearLayout
    private lateinit var controls: LinearLayout
    private lateinit var keyboardScroll: ScrollView
    private lateinit var pcScroll: ScrollView
    private lateinit var multimediaView: View
    private var multimediaHint: TextView? = null
    private lateinit var numpadView: View
    private lateinit var presenterView: View
    private lateinit var devicesScroll: ScrollView
    private var devicesList: LinearLayout? = null
    private lateinit var devicesFrame: FrameLayout
    private lateinit var setupScroll: ScrollView
    private var setupList: LinearLayout? = null
    private lateinit var topLeftButton: ImageButton
    private lateinit var helpButton: ImageButton
    private lateinit var connectProgress: com.google.android.material.progressindicator.LinearProgressIndicator
    private lateinit var hintCard: TextView
    // Auto-reconnect state machine (see ReconnectPolicy).
    private enum class ReconnectPhase { IDLE, WAITING, ATTEMPTING, EXHAUSTED }
    private var reconnectPhase = ReconnectPhase.IDLE
    private var reconnectAttempt = 0
    private var reconnectTarget: String? = null
    private var userDisconnected = false
    private var reconnectScheduled = false
    private val reconnectRunnable = Runnable {
        reconnectScheduled = false
        attemptReconnect()
    }

    private fun scheduleReconnect(delayMs: Long = 0) {
        mainHandler.removeCallbacks(reconnectRunnable)
        reconnectScheduled = true
        mainHandler.postDelayed(reconnectRunnable, delayMs)
    }
    // Setup-remote-device flow state.
    private enum class SetupMode { OPTIONS, SEARCH, HIDDEN }
    private var setupMode = SetupMode.OPTIONS
    private val foundDevices = linkedMapOf<String, BluetoothDevice>()
    private var discoveryRunning = false
    private var searchAutoStarted = false
    private var desiredBondAddress: String? = null
    private val macEntry = MacEntry()
    private lateinit var inputBar: LinearLayout
    private lateinit var inputEdit: ComposingEditText
    private lateinit var modeLabel: TextView
    private lateinit var eyeButton: ImageButton
    private lateinit var sendButton: com.google.android.material.button.MaterialButton
    private lateinit var inputFieldFrame: FrameLayout
    private var directSent = ""
    private var restoredDirectBuffer = ""
    private var directBlockedFor: String? = null
    private var inputMasked = false
    private var clearingInput = false
    private var pendingDirectEnter = false
    private val directRetry = Runnable { flushDirect() }
    private lateinit var drawerScrim: View
    private lateinit var drawerPanel: LinearLayout
    private val drawerEntries = mutableMapOf<Screen, LinearLayout>()
    private var drawerOpen = false
    private var screen = Screen.MOUSE
    private var inputArmed = false
    private var imeVisible = false
    private var foreground = false
    private var fullscreenActive = false
    private var desiredDeviceAddress: String? = null
    private var settingsSheet: BottomSheetDialog? = null
    private var settingsTab = 0
    private var updateChecking = false
    private var awaitingInstallPermission = false
    private var updateDialog: androidx.appcompat.app.AlertDialog? = null
    private val progressHandler = Handler(Looper.getMainLooper())
    private val mainHandler = Handler(Looper.getMainLooper())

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
            remote?.onRelease = { if (::drag.isInitialized) drag.isChecked = false }
            remote?.onStatus = { renderStatus(it) }
            remote?.onTransfer = { keyboard.showTransfer(it); if (it.done >= it.total) mainHandler.post { flushDirect() } }
            // Notification quick actions work without opening the UI.
            remote?.onUserDisconnect = { userDisconnected = true; cancelReconnect() }
            remote?.onCloseApp = {
                userDisconnected = true; cancelReconnect(); stopDiscovery()
                finishAndRemoveTask()
            }
            remote?.let { renderStatus(it.status); keyboard.showTransfer(it.transfer) }
        }
        override fun onServiceDisconnected(name: ComponentName) {
            remote?.onUserDisconnect = null; remote?.onCloseApp = null
            if (bound) unbindService(this)
            bound = false; remote = null
            if (::drag.isInitialized) drag.isChecked = false
            renderStatus("Phiên đã dừng")
        }
    }

    // ---- Air mouse (gyroscope, connected + foreground only) ----
    private val sensorManager by lazy { getSystemService(SensorManager::class.java) }
    private val gyroscope: Sensor? get() = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private var airRegistered = false
    private var airLastTimestamp = 0L
    private var airRemainderX = 0f
    private var airRemainderY = 0f
    private val airListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!foreground || remote?.connected != true) return
            val dt = if (airLastTimestamp == 0L) 0f
                else (event.timestamp - airLastTimestamp) / 1_000_000_000f
            airLastTimestamp = event.timestamp
            val (dx, dy) = AirMouseMath.delta(
                event.values[0], event.values[2], settings.airMouseSensitivity, dt
            )
            airRemainderX += dx; airRemainderY += dy
            val mx = airRemainderX.toInt(); val my = airRemainderY.toInt()
            if (mx != 0 || my != 0) {
                remote?.move(mx, my)
                airRemainderX -= mx; airRemainderY -= my
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private fun updateAirMouse() {
        val shouldRun = settings.airMouse && foreground && remote?.connected == true && gyroscope != null
        if (shouldRun && !airRegistered) {
            airLastTimestamp = 0L; airRemainderX = 0f; airRemainderY = 0f
            airRegistered = sensorManager?.registerListener(
                airListener, gyroscope, SensorManager.SENSOR_DELAY_GAME
            ) == true
        } else if (!shouldRun && airRegistered) {
            sensorManager?.unregisterListener(airListener)
            airRegistered = false
        }
    }

    // ---- Mouse jiggler (connected + foreground only) ----
    private val jigglerTick = object : Runnable {
        override fun run() {
            if (!Jiggler.shouldRun(settings.jiggler, remote?.connected == true, foreground)) return
            val (forth, back) = Jiggler.steps
            remote?.move(forth.first, forth.second)
            mainHandler.postDelayed({ remote?.move(back.first, back.second) }, 300)
            mainHandler.postDelayed(this, Jiggler.INTERVAL_MS)
        }
    }

    private fun scheduleJiggler() {
        mainHandler.removeCallbacks(jigglerTick)
        if (Jiggler.shouldRun(settings.jiggler, remote?.connected == true, foreground)) {
            mainHandler.postDelayed(jigglerTick, Jiggler.INTERVAL_MS)
        }
    }

    private fun iconButton(icon: Int, description: String, run: () -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        contentDescription = description
        setBackgroundColor(Color.TRANSPARENT)
        setColorFilter(palette.text)
        setOnClickListener { run() }
    }

    private fun pill(
        text: String, color: Int, description: String = text, heightDp: Int = 52, run: () -> Unit
    ) = com.google.android.material.button.MaterialButton(this).apply {
        this.text = text
        contentDescription = description
        isAllCaps = false
        textSize = 16f
        setTextColor(palette.onAccent)
        backgroundTintList = ColorStateList.valueOf(color)
        if (palette.touchpadBorder != 0) {
            strokeColor = ColorStateList.valueOf(palette.touchpadBorder)
            strokeWidth = dp(1)
        }
        cornerRadius = dp(16)
        insetTop = 0; insetBottom = 0
        minHeight = dp(heightDp)
        setOnClickListener { haptic(settings.touchVibrations); run() }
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

    private fun spaced(view: View) = view.apply {
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        settings = AppSettings(this)
        // Direct is always the default mode; Compose is entered by tapping
        // the textbox and left automatically after sending.
        if (state == null) settings.mainInputMode = MainInputMode.DIRECT
        palette = settings.palette
        fullscreenActive = settings.startFullscreen
        screen = state?.getString("screen")?.let {
            runCatching { Screen.valueOf(it) }.getOrNull()
        } ?: Screen.MOUSE
        inputArmed = state?.getBoolean("inputArmed", false) ?: false
        directSent = state?.getString("directSent", "") ?: ""
        restoredDirectBuffer = state?.getString("directBuffer", "") ?: ""
        applyOrientation()
        applyLockScreen()
        window.statusBarColor = palette.background
        window.navigationBarColor = palette.background

        layout = column().apply { setPadding(dp(8), 0, dp(8), dp(8)); setBackgroundColor(palette.background) }
        layout.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(dp(8) + insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                dp(8) + insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            if (Build.VERSION.SDK_INT >= 30) {
                val nowIme = insets.isVisible(android.view.WindowInsets.Type.ime())
                if (nowIme != imeVisible) {
                    imeVisible = nowIme
                    if (!imeVisible) inputArmed = false
                    if (::inputBar.isInitialized) updateInputBar()
                }
            }
            insets
        }
        root = FrameLayout(this)
        root.addView(layout, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        WindowCompat.getInsetsController(window, layout).apply {
            isAppearanceLightStatusBars = palette.lightStatusBar
            isAppearanceLightNavigationBars = palette.lightStatusBar
        }

        // Top bar on every screen: hamburger, title + device selector, keyboard, settings.
        val topBar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        topLeftButton = iconButton(R.drawable.ic_menu, "Menu") { topLeftAction() }
        topBar.addView(topLeftButton, LinearLayout.LayoutParams(dp(48), dp(56)))
        val titles = column()
        screenTitle = TextView(this).apply {
            text = screen.title; textSize = 20f; setTextColor(palette.text)
        }
        titles.addView(screenTitle)
        deviceSubtitle = TextView(this).apply {
            textSize = 14f; setTextColor(palette.muted)
            contentDescription = "Chọn thiết bị"
            setOnClickListener { deviceMenu() }
        }
        titles.addView(deviceSubtitle)
        topBar.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        helpButton = iconButton(R.drawable.ic_help, "Help") { showConnectionHelp() }
        helpButton.visibility = View.GONE
        topBar.addView(helpButton, LinearLayout.LayoutParams(dp(48), dp(56)))
        topBar.addView(iconButton(R.drawable.ic_keyboard, "Bàn phím") { keyboardIcon() },
            LinearLayout.LayoutParams(dp(48), dp(56)))
        topBar.addView(iconButton(R.drawable.ic_settings, "Cài đặt") { openSettings() },
            LinearLayout.LayoutParams(dp(48), dp(56)))
        layout.addView(topBar)
        connectProgress = com.google.android.material.progressindicator.LinearProgressIndicator(this).apply {
            isIndeterminate = true
            visibility = View.GONE
            trackThickness = dp(3)
        }
        layout.addView(connectProgress, LinearLayout.LayoutParams(-1, -2))
        hintCard = TextView(this).apply {
            text = "Move your finger in the touch area below to control the mouse cursor on the remote device."
            textSize = 14f
            setTextColor(palette.muted)
            background = cardBackground(palette.surface)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            visibility = View.GONE
        }
        layout.addView(hintCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        buildDrawer()

        if (Build.VERSION.SDK_INT < 28) {
            deviceSubtitle.text = "Android 8 chưa có API Bluetooth HID Device. Cần Android 9+ trên điện thoại làm remote."
            layout.addView(label(
                "BlueRemote cần Android 9+ trên điện thoại làm remote để dùng Bluetooth HID Device.",
                color = palette.text
            ))
            updateOnLaunch()
            return
        }
        applyKeepScreenOn()

        buildBanner()
        layout.addView(banner, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val content = FrameLayout(this)
        layout.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        touchpad = Touchpad(this) { remote }
        laserPad = Touchpad(this) { remote }
        touchpad.onDisconnectedTouch = { kickReconnect() }
        laserPad.onDisconnectedTouch = { kickReconnect() }
        mousePane = column()
        controls = LinearLayout(this)
        controls.addView(mousePane, LinearLayout.LayoutParams(-1, -1))
        keyboard = KeyboardPanel(this, palette) { remote }
        keyboardScroll = ScrollView(this).apply {
            isFillViewport = true; addView(keyboard.view); visibility = View.GONE
        }
        controls.addView(keyboardScroll, LinearLayout.LayoutParams(-1, -1))
        content.addView(controls, FrameLayout.LayoutParams(-1, -1))

        pcPanel = KeyboardPanel(this, palette, pcOnly = true) { remote }
        pcScroll = ScrollView(this).apply { isFillViewport = true; addView(pcPanel.view) }
        content.addView(pcScroll, FrameLayout.LayoutParams(-1, -1))

        val actions = ScreenActions(
            consumer = { usage -> consumerAction(usage) },
            key = { code -> keyAction(code) },
            haptic = { view -> view.haptic(settings.touchVibrations) }
        )
        val (mediaView, mediaHint) = multimediaScreen(this, palette, actions)
        multimediaView = mediaView; multimediaHint = mediaHint
        content.addView(multimediaView, FrameLayout.LayoutParams(-1, -1))
        numpadView = numpadScreen(this, palette, actions)
        content.addView(numpadView, FrameLayout.LayoutParams(-1, -1))
        presenterView = presenterScreen(this, palette, actions, laserPad)
        content.addView(presenterView, FrameLayout.LayoutParams(-1, -1))
        devicesList = column()
        devicesScroll = ScrollView(this).apply { isFillViewport = true; addView(devicesList) }
        devicesFrame = FrameLayout(this)
        devicesFrame.addView(devicesScroll, FrameLayout.LayoutParams(-1, -1))
        devicesFrame.addView(pill("+ New device", palette.accent, "New device", 56) {
            setupMode = SetupMode.OPTIONS; showScreen(Screen.SETUP)
        }, FrameLayout.LayoutParams(-2, dp(56), Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dp(16); bottomMargin = dp(16)
        })
        content.addView(devicesFrame, FrameLayout.LayoutParams(-1, -1))
        setupList = column()
        setupScroll = ScrollView(this).apply { isFillViewport = true; addView(setupList) }
        content.addView(setupScroll, FrameLayout.LayoutParams(-1, -1))

        buildInputBar()
        layout.addView(inputBar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        applySettingsToViews()
        showScreen(screen)
        renderStatus("Chưa kết nối")
        debug.write("activity created Android=${Build.VERSION.SDK_INT} model=${Build.MANUFACTURER}/${Build.MODEL}")
        applyFullscreen()
        updateOnLaunch()
        // Reopen the settings sheet on the same tab after a theme/orientation recreate.
        val pendingTab = getSharedPreferences("ui", MODE_PRIVATE).getInt("pendingSettingsTab", -1)
        if (pendingTab >= 0) {
            getSharedPreferences("ui", MODE_PRIVATE).edit().remove("pendingSettingsTab").apply()
            layout.post { openSettings(pendingTab) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("screen", screen.name)
        outState.putBoolean("inputArmed", inputArmed)
        outState.putString("directSent", directSent)
        // Invisible Direct buffer survives rotation for diffing; never rendered.
        outState.putString("directBuffer",
            if (::inputEdit.isInitialized && settings.mainInputMode == MainInputMode.DIRECT)
                inputEdit.text.toString() else "")
    }

    private fun buildBanner() {
        // Connection banner, shown whenever not connected.
        banner = column().apply {
            background = GradientDrawable().apply {
                setColor(palette.bannerBackground); cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val bannerHead = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val btIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_bluetooth_off)
            setColorFilter(palette.bannerText)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(palette.surface) }
            setPadding(dp(10), dp(10), dp(10), dp(10))
            contentDescription = null
        }
        bannerHead.addView(btIcon, LinearLayout.LayoutParams(dp(48), dp(48)))
        val bannerTexts = column().apply { setPadding(dp(12), 0, 0, 0) }
        bannerTitle = TextView(this).apply {
            text = "Bluetooth connection failed"; textSize = 16f
            setTextColor(palette.bannerText); typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        bannerText = TextView(this).apply {
            text = "Make sure Bluetooth is enabled on the remote device."; textSize = 14f
            setTextColor(palette.bannerText)
        }
        bannerTexts.addView(bannerTitle); bannerTexts.addView(bannerText)
        bannerHead.addView(bannerTexts, LinearLayout.LayoutParams(0, -2, 1f))
        banner.addView(bannerHead)
        val bannerButtons = LinearLayout(this).apply { gravity = Gravity.END }
        fun bannerButton(text: String, run: () -> Unit) =
            com.google.android.material.button.MaterialButton(
                this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                this.text = text; isAllCaps = false
                setTextColor(palette.bannerText)
                strokeColor = ColorStateList.valueOf(palette.bannerText)
                cornerRadius = dp(24)
                setOnClickListener { run() }
            }
        bannerRestart = bannerButton("Khởi động lại phiên") { restartSession() }
        bannerConnect = bannerButton("Connect") { connectAction() }
        bannerButtons.addView(bannerRestart)
        bannerButtons.addView(bannerConnect, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        banner.addView(bannerButtons)
    }

    /** Rebuilds the Mouse/Keyboard pane so Controls/Mouse settings apply immediately. */
    private fun buildMousePane() {
        mousePane.removeAllViews()
        val padFrame = FrameLayout(this)
        (touchpad.parent as? android.view.ViewGroup)?.removeView(touchpad)
        padFrame.addView(touchpad, FrameLayout.LayoutParams(-1, -1))
        padFrame.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_mouse_outline); contentDescription = null
            if (palette.touchpadBorder != 0) setColorFilter(palette.touchpadBorder)
        }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        wheel = ScrollWheel(this) { remote?.scroll(it) }
        wheel.sensitivity = settings.scrollSpeed
        wheel.momentumEnabled = settings.scrollMomentum
        wheel.isEnabled = remote?.connected == true
        if (palette.touchpadBorder != 0) wheel.setTextColor(palette.touchpadBorder)
        val divider = View(this).apply { setBackgroundColor(0x66BFE3F2) }
        when (settings.scrollBarPosition) {
            ScrollBarPosition.RIGHT -> {
                wheel.setBarHorizontal(false)
                padFrame.addView(divider, FrameLayout.LayoutParams(dp(1), -1, Gravity.END).apply {
                    rightMargin = dp(36); topMargin = dp(16); bottomMargin = dp(48)
                })
                padFrame.addView(wheel, FrameLayout.LayoutParams(dp(36), -1, Gravity.END))
            }
            ScrollBarPosition.LEFT -> {
                wheel.setBarHorizontal(false)
                padFrame.addView(divider, FrameLayout.LayoutParams(dp(1), -1, Gravity.START).apply {
                    leftMargin = dp(36); topMargin = dp(16); bottomMargin = dp(48)
                })
                padFrame.addView(wheel, FrameLayout.LayoutParams(dp(36), -1, Gravity.START))
            }
            ScrollBarPosition.BOTTOM -> {
                wheel.setBarHorizontal(true)
                padFrame.addView(divider, FrameLayout.LayoutParams(-1, dp(1), Gravity.BOTTOM).apply {
                    bottomMargin = dp(36); leftMargin = dp(16); rightMargin = dp(48)
                })
                padFrame.addView(wheel, FrameLayout.LayoutParams(-1, dp(36), Gravity.BOTTOM))
            }
        }

        val pads = mutableListOf<View>()
        if (settings.mouseButtonsMask and 1 != 0) {
            pads += pill("", palette.accent, "Click trái", 64) { clickAction(1) }
        }
        if (settings.mouseButtonsMask and 4 != 0) {
            pads += pill("", palette.accent, "Click giữa", 64) { clickAction(4) }
        }
        if (settings.mouseButtonsMask and 2 != 0) {
            pads += pill("", palette.accent, "Click phải", 64) { clickAction(2) }
        }
        if (pads.isNotEmpty() && settings.mouseButtonsPosition == ButtonsPosition.TOP) {
            mousePane.addView(spaced(row(pads, 64)))
        }
        mousePane.addView(padFrame, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(6) })
        if (pads.isNotEmpty() && settings.mouseButtonsPosition == ButtonsPosition.BOTTOM) {
            mousePane.addView(spaced(row(pads, 64)))
        }
        if (settings.showMediaButtons) {
            mousePane.addView(spaced(row(listOf(
                pill("⏮", palette.accent, "Previous") { consumerAction(HidReports.CONSUMER_PREVIOUS) },
                pill("⏯", palette.accent, "Play / Pause") { consumerAction(HidReports.CONSUMER_PLAY_PAUSE) },
                pill("⏭", palette.accent, "Next") { consumerAction(HidReports.CONSUMER_NEXT) },
                pill("Volume −", palette.accent, "Volume down") { consumerAction(HidReports.CONSUMER_VOLUME_DOWN) },
                pill("Volume +", palette.accent, "Volume up") { consumerAction(HidReports.CONSUMER_VOLUME_UP) }
            ), 52)))
        }
        if (settings.showShortcuts) {
            // Ctrl+Z / Ctrl+Y / Ctrl+C / Ctrl+V through the existing key path.
            mousePane.addView(spaced(row(listOf(
                pill("Undo", palette.accent) { keyAction(29, 1) },
                pill("Redo", palette.accent) { keyAction(28, 1) },
                pill("Copy", palette.accent) { keyAction(6, 1) },
                pill("Paste", palette.accent) { keyAction(25, 1) }
            ), 52)))
            mousePane.addView(spaced(row(listOf(
                pill("←", palette.accent, "Mũi tên trái") { keyAction(80) },
                pill("→", palette.accent, "Mũi tên phải") { keyAction(79) }
            ), 52)))
        }
        if (settings.showNavButtons) {
            // Back is unlocked and works like Home/Menu: consumer keys, no lock state.
            mousePane.addView(spaced(row(listOf(
                pill("Back", palette.greyButton) { consumerAction(HidReports.CONSUMER_BACK) },
                pill("Home", palette.greyButton) { consumerAction(HidReports.CONSUMER_HOME) },
                pill("Menu", palette.greyButton) { consumerAction(HidReports.CONSUMER_MENU) }
            ), 52)))
        }
    }

    /**
     * Main-screen text bar like the reference: Direct/Compose pill, field
     * with clipboard inside, eye (mask) and globe (language). The touchpad
     * shrinks above it; click/shortcut/nav rows stay visible.
     */
    private fun buildInputBar() {
        inputBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        // Mode indicator only — never a button Lộc must press. Direct is
        // the default; tapping the textbox enters Compose, sending (or
        // Back) returns to Direct automatically.
        modeLabel = TextView(this).apply {
            text = settings.mainInputMode.label
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(palette.text)
            background = cardBackground(palette.selected, 16)
            contentDescription = "Chế độ nhập: ${settings.mainInputMode.label}"
        }
        inputBar.addView(modeLabel, LinearLayout.LayoutParams(dp(80), dp(52)))

        inputEdit = ComposingEditText(this).apply {
            id = View.generateViewId()
            hint = if (settings.mainInputMode == MainInputMode.DIRECT) "Type to send directly" else "Enter text and press send"
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEND
            isSingleLine = true
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            background = null
            setPadding(dp(14), dp(10), dp(4), dp(10))
        }
        inputEdit.setOnClickListener {
            if (settings.mainInputMode == MainInputMode.DIRECT) setInputMode(MainInputMode.COMPOSE)
        }
        inputEdit.onEnter = { inputEnter() }
        inputEdit.onDeleteEmpty = {
            // Field already empty: Direct backspace goes straight to the host.
            if (settings.mainInputMode == MainInputMode.DIRECT) {
                if (remote?.connected == true) remote?.key(42) else kickReconnect()
            }
        }
        inputEdit.onImeSettled = { flushDirect() }
        inputEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(text: Editable) {
                if (clearingInput) return
                directBlockedFor = null
                if (remote?.connected != true && text.isNotEmpty()) kickReconnect()
                inputEdit.post { flushDirect() }
            }
        })
        inputFieldFrame = FrameLayout(this).apply { background = cardBackground(palette.surface, 12) }
        inputFieldFrame.addView(inputEdit, FrameLayout.LayoutParams(-1, dp(52)).apply { rightMargin = dp(44) })
        inputFieldFrame.addView(iconButton(R.drawable.ic_clipboard, "Clipboard") { inputClipboard() },
            FrameLayout.LayoutParams(dp(44), dp(52), Gravity.END or Gravity.CENTER_VERTICAL))
        inputBar.addView(inputFieldFrame, LinearLayout.LayoutParams(0, dp(52), 1f).apply { leftMargin = dp(6) })

        eyeButton = iconButton(R.drawable.ic_eye, "Hiện/ẩn nội dung") { toggleInputMask() }
        inputBar.addView(eyeButton, LinearLayout.LayoutParams(dp(44), dp(52)))
        inputBar.addView(iconButton(R.drawable.ic_globe, "Ngôn ngữ bàn phím") { toggleInputLanguage() },
            LinearLayout.LayoutParams(dp(44), dp(52)))
        sendButton = pill("Gửi", palette.accent, "Gửi đoạn văn", 52) { sendInputBar() }
        inputBar.addView(sendButton, LinearLayout.LayoutParams(dp(64), dp(52)).apply { leftMargin = dp(4) })
        if (settings.mainInputMode == MainInputMode.DIRECT && restoredDirectBuffer.isNotEmpty()) {
            clearingInput = true
            inputEdit.setText(restoredDirectBuffer)
            inputEdit.setSelection(restoredDirectBuffer.length)
            clearingInput = false
            restoredDirectBuffer = ""
        }
        applyInputModeUi()
    }

    /**
     * Direct: textbox looks disabled (greyed, hint only, no eye/Send) but
     * still holds IME focus so typing sends immediately. Tapping it enters
     * Compose: field enabled, text shows, eye + explicit Send appear.
     */
    private fun applyInputModeUi() {
        val mode = settings.mainInputMode
        modeLabel.text = mode.label
        modeLabel.contentDescription = "Chế độ nhập: ${mode.label}"
        inputEdit.echoHidden = !mode.echoesText
        inputEdit.hint = if (mode == MainInputMode.DIRECT)
            "Type to send directly" else "Enter text and press send"
        inputFieldFrame.alpha = if (mode == MainInputMode.DIRECT) 0.55f else 1f
        eyeButton.visibility = if (mode.echoesText) View.VISIBLE else View.GONE
        sendButton.visibility = if (mode.echoesText) View.VISIBLE else View.GONE
    }

    /** Implicit mode switch — no pill tapping. Starts clean, keeps IME open. */
    private fun setInputMode(mode: MainInputMode) {
        if (settings.mainInputMode == mode) { applyInputModeUi(); return }
        settings.mainInputMode = mode
        clearingInput = true; inputEdit.text.clear(); clearingInput = false
        directSent = ""; directBlockedFor = null; pendingDirectEnter = false
        applyInputModeUi()
        Toast.makeText(this,
            if (mode == MainInputMode.DIRECT) "Direct: gõ là gửi ngay, không hiện lại"
            else "Compose: gõ cả cụm rồi bấm Gửi",
            Toast.LENGTH_SHORT).show()
        inputEdit.requestFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.showSoftInput(inputEdit, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    private fun toggleInputMask() {
        inputMasked = !inputMasked
        val selection = inputEdit.selectionStart
        inputEdit.transformationMethod =
            if (inputMasked) PasswordTransformationMethod.getInstance() else null
        eyeButton.setImageResource(if (inputMasked) R.drawable.ic_eye_off else R.drawable.ic_eye)
        if (selection >= 0) inputEdit.setSelection(selection.coerceAtMost(inputEdit.text.length))
    }

    /**
     * Globe: English US <-> Vietnamese Telex, same setting as Settings.
     * Applies to Compose (send whole chunk) only — Direct always sends raw
     * keystrokes and leaves composing to the host's input engine.
     */
    private fun toggleInputLanguage() {
        settings.keyboardLanguage = if (settings.telex) KeyboardLanguage.ENGLISH_US
            else KeyboardLanguage.VIETNAMESE_TELEX
        keyboard.setTelex(settings.telex); pcPanel.setTelex(settings.telex)
        Toast.makeText(this, settings.keyboardLanguage.label + " (Compose)", Toast.LENGTH_SHORT).show()
    }

    private fun inputClipboard() {
        val clip = getSystemService(ClipboardManager::class.java)?.primaryClip
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (clip.isNullOrEmpty()) {
            Toast.makeText(this, "Clipboard đang trống", Toast.LENGTH_SHORT).show(); return
        }
        if (settings.mainInputMode == MainInputMode.COMPOSE) {
            // Paste into the field for review; Enter sends the whole chunk.
            val start = inputEdit.selectionStart.coerceAtLeast(0)
            val end = inputEdit.selectionEnd.coerceAtLeast(start)
            inputEdit.text.replace(start, end, clip)
            inputEdit.setSelection(start + clip.length)
        } else {
            // Direct: clipboard goes straight to the host, never echoed in the box.
            if (remote?.connected != true) { kickReconnect(); return }
            if (clip.contains('\n')) {
                // Multi-line clipboard sends as one chunk; field starts fresh.
                val result = remote?.text(clip, telex = false, lenient = true) // Direct clipboard: raw/lenient, host engine composes
                Toast.makeText(this, result?.message ?: "Chưa kết nối", Toast.LENGTH_SHORT).show()
                if (result?.queued == true) {
                    clearingInput = true; inputEdit.text.clear(); clearingInput = false
                    directSent = ""
                }
                inputEdit.requestFocus(); return
            }
            clearingInput = true
            inputEdit.setText(clip); inputEdit.setSelection(clip.length)
            clearingInput = false
            flushDirect()
        }
        inputEdit.requestFocus()
    }

    private fun inputEnter() {
        when (settings.mainInputMode) {
            MainInputMode.COMPOSE -> sendInputBar()
            MainInputMode.DIRECT -> {
                // Flush the pending word first, then Enter on the host; the
                // field starts a fresh line so diffs stay exact.
                if (remote?.connected != true) { kickReconnect(); return }
                val pending = DirectDiff.between(directSent, inputEdit.text.toString())
                val result = remote?.directEdit(pending.backspaces, pending.suffix + "\n")
                if (result?.queued == true) {
                    clearingInput = true; inputEdit.text.clear(); clearingInput = false
                    directSent = ""
                } else if (result?.message == "Đang gửi") {
                    pendingDirectEnter = true
                    mainHandler.removeCallbacks(directRetry)
                    mainHandler.postDelayed(directRetry, 150)
                } else Toast.makeText(this, result?.message ?: "Chưa kết nối", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Compose: send the whole chunk at once (Telex check per language,
     * Vietnamese text falls back to Telex keystrokes in English mode).
     * Wired to both the IME send action and the visible Send button.
     * Success clears the field and returns to Direct automatically;
     * failure keeps the text and says why.
     */
    private fun sendInputBar() {
        val text = inputEdit.text.toString()
        if (text.isEmpty()) {
            Toast.makeText(this, "Nhập nội dung trước", Toast.LENGTH_SHORT).show(); return
        }
        if (remote?.connected != true) {
            kickReconnect()
            Toast.makeText(this, "Chưa kết nối — đang kết nối lại, nội dung được giữ nguyên",
                Toast.LENGTH_SHORT).show()
            return
        }
        val result = remote?.text(text, settings.telex)
        Toast.makeText(this, result?.message ?: "Chưa kết nối", Toast.LENGTH_SHORT).show()
        if (result?.queued == true) setInputMode(MainInputMode.DIRECT)
    }

    /**
     * Direct: send the invisible buffer to the host as raw keystrokes —
     * a plain Bluetooth keyboard; the host's engine composes (Telex etc.).
     * Waits only for the phone IME's own composition span to settle, diffs
     * against what was sent (autocorrect-safe), defers while a previous
     * chunk is still playing, and never advances past a failure.
     */
    private fun flushDirect() {
        if (!::inputEdit.isInitialized) return
        if (settings.mainInputMode != MainInputMode.DIRECT || clearingInput) return
        val current = inputEdit.text.toString()
        if (directBlockedFor == current) return
        if (android.view.inputmethod.BaseInputConnection
                .getComposingSpanStart(inputEdit.text) >= 0) return
        val target = DirectDiff.flushable(current)
        val edit = DirectDiff.between(directSent, target)
        if (edit.isEmpty) {
            if (pendingDirectEnter && remote?.connected == true &&
                remote?.transfer?.state != "Đang phát phím") {
                pendingDirectEnter = false; inputEnter()
            }
            return
        }
        val service = remote
        if (service?.connected != true) return // typing already kicked reconnect
        val result = service.directEdit(edit.backspaces, edit.suffix)
        when {
            result.queued -> directSent = target
            result.message == "Đang gửi" -> {
                mainHandler.removeCallbacks(directRetry)
                mainHandler.postDelayed(directRetry, 150)
            }
            else -> {
                directBlockedFor = current
                Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateInputBar() {
        if (!::inputBar.isInitialized) return
        val visible = screen == Screen.MOUSE && when (settings.textInputBar) {
            TextInputBarMode.ALWAYS -> true
            TextInputBarMode.WHEN_KEYBOARD_ACTIVE -> imeVisible || inputArmed
            TextInputBarMode.NEVER -> false
        }
        inputBar.visibility = if (visible) View.VISIBLE else View.GONE
    }

    // ---- Navigation drawer ----
    private fun buildDrawer() {
        drawerScrim = View(this).apply {
            setBackgroundColor(0x66000000)
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
        }
        root.addView(drawerScrim, FrameLayout.LayoutParams(-1, -1))
        val width = minOf(dp(320), (resources.displayMetrics.widthPixels * 0.85).toInt())
        drawerPanel = column().apply {
            setBackgroundColor(palette.background)
            elevation = dp(8).toFloat()
            visibility = View.GONE
        }
        val scroll = ScrollView(this)
        val content = column().apply { setPadding(dp(16), dp(16), dp(16), dp(24)) }
        scroll.addView(content)
        drawerPanel.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        root.addView(drawerPanel, FrameLayout.LayoutParams(width, -1, Gravity.START))

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "BlueRemote"; textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(iconButton(R.drawable.ic_fullscreen, "Full screen") {
            setFullscreen(!fullscreenActive)
            closeDrawer()
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        content.addView(header)
        content.addView(divider())

        content.addView(sectionLabel(this, palette, "Controls"))
        drawerEntry(content, Screen.MOUSE, R.drawable.ic_mouse_outline, "Mouse / Keyboard")
        drawerEntry(content, Screen.MULTIMEDIA, R.drawable.ic_multimedia, "Multimedia")
        drawerEntry(content, Screen.PC, R.drawable.ic_keyboard, "PC keyboard")
        drawerEntry(content, Screen.NUMPAD, R.drawable.ic_numpad, "Numpad")
        drawerEntry(content, Screen.PRESENTER, R.drawable.ic_presenter, "Presenter")
        content.addView(divider())
        content.addView(sectionLabel(this, palette, "Configuration"))
        drawerEntry(content, Screen.DEVICES, R.drawable.ic_devices, "Bluetooth devices")
        content.addView(divider())
        // Former hamburger-menu actions stay reachable here.
        content.addView(sectionLabel(this, palette, "Session"))
        drawerEntry(content, Screen.TEXT, R.drawable.ic_keyboard, "Text keyboard")
        drag = MaterialSwitch(this).apply {
            text = "Hold to drag"; setTextColor(palette.text)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnCheckedChangeListener { _, checked ->
                remote?.hold(checked)
                touchpad.doubleTapDrag = !checked && !settings.penMode
            }
        }
        content.addView(drag)
        drawerAction(content, "Middle click") { clickAction(4) }
        drawerAction(content, "Scroll up") { remote?.scroll(3) ?: notConnected() }
        drawerAction(content, "Scroll down") { remote?.scroll(-3) ?: notConnected() }
        drawerAction(content, "Stop session") { stopSession() }
        drawerAction(content, "Restart session") { restartSession() }
        drawerAction(content, "Settings") { openSettings() }
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(palette.surface)
        layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(12); bottomMargin = dp(4)
        }
    }

    private fun drawerEntry(parent: LinearLayout, target: Screen, icon: Int, title: String) {
        val entry = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            contentDescription = title
            setOnClickListener {
                haptic(settings.touchVibrations)
                closeDrawer()
                if (Build.VERSION.SDK_INT >= 28) showScreen(target)
            }
        }
        entry.addView(ImageView(this).apply {
            setImageResource(icon); setColorFilter(palette.text); contentDescription = null
        }, LinearLayout.LayoutParams(dp(26), dp(26)))
        entry.addView(TextView(this).apply {
            text = title; textSize = 17f; setTextColor(palette.text)
            setPadding(dp(18), 0, 0, 0)
        })
        drawerEntries[target] = entry
        parent.addView(entry)
        refreshDrawerSelection()
    }

    private fun drawerAction(parent: LinearLayout, title: String, run: () -> Unit) {
        parent.addView(TextView(this).apply {
            text = title; textSize = 17f; setTextColor(palette.text)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            contentDescription = title
            setOnClickListener { closeDrawer(); run() }
        })
    }

    private fun refreshDrawerSelection() {
        drawerEntries.forEach { (target, entry) ->
            entry.background = if (target == screen) cardBackground(palette.selected, 28) else null
        }
    }

    private fun openDrawer() {
        if (drawerOpen) return
        drawerOpen = true
        drawerScrim.visibility = View.VISIBLE
        drawerPanel.visibility = View.VISIBLE
        drawerPanel.translationX = -drawerPanel.width.coerceAtLeast(dp(320)).toFloat()
        drawerPanel.animate().translationX(0f).setDuration(220).start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) return
        drawerOpen = false
        drawerScrim.visibility = View.GONE
        drawerPanel.animate().translationX(-drawerPanel.width.toFloat()).setDuration(200)
            .withEndAction { if (!drawerOpen) drawerPanel.visibility = View.GONE }.start()
    }

    override fun onBackPressed() {
        when {
            drawerOpen -> closeDrawer()
            inputArmed && settings.mainInputMode == MainInputMode.COMPOSE -> {
                setInputMode(MainInputMode.DIRECT)
            }
            inputArmed -> {
                inputArmed = false
                hideKeyboard()
                updateInputBar()
            }
            screen == Screen.SETUP && setupMode != SetupMode.OPTIONS -> {
                setupMode = SetupMode.OPTIONS; refreshSetup()
            }
            screen != Screen.MOUSE && Build.VERSION.SDK_INT >= 28 -> showScreen(Screen.MOUSE)
            else -> super.onBackPressed()
        }
    }

    private fun showScreen(target: Screen) {
        screen = target
        screenTitle.text = target.title
        val onControls = target == Screen.MOUSE || target == Screen.TEXT
        controls.visibility = if (onControls) View.VISIBLE else View.GONE
        if (onControls) {
            if (wide) {
                controls.orientation = LinearLayout.HORIZONTAL
                mousePane.layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                mousePane.visibility = View.VISIBLE
                keyboardScroll.layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                keyboardScroll.visibility = View.VISIBLE
            } else {
                controls.orientation = LinearLayout.VERTICAL
                mousePane.layoutParams = LinearLayout.LayoutParams(-1, -1)
                keyboardScroll.layoutParams = LinearLayout.LayoutParams(-1, -1)
                mousePane.visibility = if (target == Screen.TEXT) View.GONE else View.VISIBLE
                keyboardScroll.visibility = if (target == Screen.TEXT) View.VISIBLE else View.GONE
            }
        }
        pcScroll.visibility = if (target == Screen.PC) View.VISIBLE else View.GONE
        multimediaView.visibility = if (target == Screen.MULTIMEDIA) View.VISIBLE else View.GONE
        numpadView.visibility = if (target == Screen.NUMPAD) View.VISIBLE else View.GONE
        presenterView.visibility = if (target == Screen.PRESENTER) View.VISIBLE else View.GONE
        devicesFrame.visibility = if (target == Screen.DEVICES) View.VISIBLE else View.GONE
        setupScroll.visibility = if (target == Screen.SETUP) View.VISIBLE else View.GONE
        // Connection screens get a back arrow + help icon like the reference.
        val connectionScreen = target == Screen.DEVICES || target == Screen.SETUP
        topLeftButton.setImageResource(if (connectionScreen) R.drawable.ic_back else R.drawable.ic_menu)
        topLeftButton.contentDescription = if (connectionScreen) "Back" else "Menu"
        helpButton.visibility = if (connectionScreen) View.VISIBLE else View.GONE
        if (target == Screen.TEXT) keyboard.setConnected(remote?.connected == true)
        if (target == Screen.DEVICES) refreshDevices()
        if (target == Screen.SETUP) refreshSetup() else stopDiscovery()
        if (target != Screen.TEXT && !inputArmed) hideKeyboard()
        applyKeepScreenOn()
        refreshDrawerSelection()
        updateInputBar()
        renderStatus(remote?.status ?: "Chưa kết nối")
    }

    private fun keyboardIcon() {
        if (Build.VERSION.SDK_INT < 28) return
        when {
            screen == Screen.TEXT -> showScreen(Screen.MOUSE)
            // Main screen: toggle the Direct/Compose bar + system keyboard
            // in place, touchpad shrinks, control rows stay. "Never" keeps
            // the bar hidden and opens the full text panel instead; "Always"
            // keeps the bar and only toggles the IME.
            screen == Screen.MOUSE && settings.textInputBar != TextInputBarMode.NEVER -> {
                inputArmed = !inputArmed
                if (inputArmed) setInputMode(MainInputMode.DIRECT)
                updateInputBar()
                if (inputArmed) {
                    inputEdit.requestFocus()
                    getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        .showSoftInput(inputEdit, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                } else hideKeyboard()
            }
            else -> showScreen(Screen.TEXT)
        }
    }

    private fun hideKeyboard() {
        if (!::layout.isInitialized) return
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(layout.windowToken, 0)
    }

    private fun notConnected() { kickReconnect() }

    private fun keyAction(code: Int, modifiers: Int = 0) {
        if (remote?.connected == true) remote?.key(code, modifiers) else kickReconnect()
    }

    private fun consumerAction(usage: Int) {
        if (remote?.connected == true) remote?.consumerKey(usage) else kickReconnect()
    }

    private fun clickAction(mask: Int) {
        if (remote?.connected == true) remote?.click(mask) else kickReconnect()
    }

    private fun topLeftAction() {
        when {
            screen == Screen.SETUP && setupMode != SetupMode.OPTIONS -> {
                setupMode = SetupMode.OPTIONS; refreshSetup()
            }
            screen == Screen.DEVICES || screen == Screen.SETUP -> showScreen(Screen.MOUSE)
            else -> openDrawer()
        }
    }

    private fun showConnectionHelp() {
        MaterialAlertDialogBuilder(this).setTitle("How to connect")
            .setMessage(
                "To control a device, select an existing Bluetooth device or add a new one.\n\n" +
                    "• Search device: turn on Bluetooth on the remote device and make sure " +
                    "it is discoverable before starting the search.\n" +
                    "• Turn on discoverability: start the connection from the remote device " +
                    "by selecting this phone in its Bluetooth settings.\n" +
                    "• Hidden device: enter the Bluetooth MAC address directly, for example " +
                    "a Chromecast with Google TV."
            )
            .setPositiveButton("Đóng", null).show()
    }

    /** Quick-switch dropdown under the title: known devices, then setup. */
    private fun deviceMenu() {
        if (Build.VERSION.SDK_INT < 28) return
        val service = remote
        val bonded = when {
            service != null -> service.devices()
            hasPermissions() -> getSystemService(BluetoothManager::class.java).adapter
                ?.bondedDevices?.toList().orEmpty().sortedBy { it.name ?: it.address }
            else -> emptyList()
        }
        val hostAddress = service?.hostAddress
        val labels = bonded.map { device ->
            val name = device.name ?: device.address
            when (device.address) {
                hostAddress -> "$name connected"
                service?.pendingAddress -> "$name connecting"
                else -> name
            }
        } + listOf("+ Setup remote device") +
            (if (service?.connected == true) listOf("Ngắt kết nối", "Dừng phiên") else emptyList())
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                // Current device is bold; the setup row sits below a divider line.
                val isCurrent = position < bonded.size && bonded[position].address == hostAddress
                view.typeface = if (isCurrent) android.graphics.Typeface.DEFAULT_BOLD
                    else android.graphics.Typeface.DEFAULT
                view.setTextColor(palette.text)
                return view
            }
        }
        MaterialAlertDialogBuilder(this).setTitle("Remote device")
            .setAdapter(adapter) { _, index ->
                when {
                    index < bonded.size -> onDeviceTapped(bonded[index])
                    labels[index] == "+ Setup remote device" -> {
                        setupMode = SetupMode.OPTIONS; showScreen(Screen.SETUP)
                    }
                    labels[index] == "Ngắt kết nối" -> userDisconnect()
                    else -> stopSession()
                }
            }.setNegativeButton("Đóng", null).show()
    }

    private fun userDisconnect() {
        // Explicit disconnect suppresses auto-reconnect until Connect/touch.
        userDisconnected = true
        cancelReconnect()
        remote?.disconnect()
        renderStatus(remote?.status ?: "Đã ngắt kết nối")
    }

    private fun connectAction() {
        if (Build.VERSION.SDK_INT < 28) return
        if (remote?.connected == true) userDisconnect() else kickReconnect(restart = true)
    }

    // ---- Auto-reconnect ----
    /**
     * Touching a control (or Connect) while disconnected reloads the
     * connection immediately; failures retry with backoff and only the
     * final failure shows the pink banner.
     */
    private fun kickReconnect(restart: Boolean = false) {
        if (Build.VERSION.SDK_INT < 28 || remote?.connected == true) return
        userDisconnected = false
        remote?.allowAutoReconnect()
        val target = reconnectTarget ?: desiredDeviceAddress
            ?: getSharedPreferences("ui", MODE_PRIVATE).getString("lastDeviceAddress", null)
        if (target == null) {
            // Nothing to reconnect to yet: let the user pick a device.
            if (screen == Screen.MOUSE) showScreen(Screen.DEVICES)
            return
        }
        reconnectTarget = target
        when {
            restart || reconnectPhase == ReconnectPhase.IDLE ||
                reconnectPhase == ReconnectPhase.EXHAUSTED -> {
                reconnectAttempt = 0
                reconnectPhase = ReconnectPhase.WAITING
                scheduleReconnect()
            }
            reconnectPhase == ReconnectPhase.WAITING -> {
                // Touch during the backoff wait attempts right now.
                scheduleReconnect()
            }
            else -> Unit // An attempt is already in flight; never storm.
        }
        renderStatus(remote?.status ?: "Đang thay đổi kết nối…")
    }

    private fun attemptReconnect() {
        if (remote?.connected == true || userDisconnected) {
            reconnectPhase = ReconnectPhase.IDLE
            return
        }
        val target = reconnectTarget ?: return
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        if (adapter?.isEnabled != true) {
            // Bluetooth off: stop the loop; Connect will ask to enable it.
            reconnectPhase = ReconnectPhase.IDLE
            userDisconnected = true
            renderStatus("Bluetooth chưa bật. Bấm Connect để bật Bluetooth rồi thử lại.")
            return
        }
        val service = remote
        if (service == null || !service.isRegistered) {
            // Session/HID still coming up; renderStatus re-kicks when ready.
            reconnectPhase = ReconnectPhase.WAITING
            if (service == null) startSession()
            return
        }
        if (service.pendingAddress != null) {
            reconnectPhase = ReconnectPhase.ATTEMPTING
            return
        }
        val device = service.devices().firstOrNull { it.address == target }
            ?: runCatching { adapter.getRemoteDevice(target) }.getOrNull()
        if (device == null) {
            reconnectPhase = ReconnectPhase.EXHAUSTED
            renderStatus("Không kết nối được thiết bị đã chọn")
            return
        }
        reconnectAttempt++
        reconnectPhase = ReconnectPhase.ATTEMPTING
        connectTo(device)
        // Synchronous refusal (pending never set) counts as a failed attempt.
        if (remote?.pendingAddress == null && remote?.connected != true) onReconnectAttemptFailed()
    }

    private fun onReconnectAttemptFailed() {
        if (userDisconnected || remote?.connected == true) {
            reconnectPhase = ReconnectPhase.IDLE
            return
        }
        val delay = ReconnectPolicy.delayFor(reconnectAttempt)
        if (delay == null) {
            reconnectPhase = ReconnectPhase.EXHAUSTED
        } else {
            reconnectPhase = ReconnectPhase.WAITING
            scheduleReconnect(delay)
        }
        renderStatus(remote?.status ?: "Không kết nối được thiết bị đã chọn")
    }

    private fun cancelReconnect() {
        mainHandler.removeCallbacks(reconnectRunnable)
        reconnectScheduled = false
        reconnectPhase = ReconnectPhase.IDLE
        reconnectAttempt = 0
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
        // A device tapped on the connection screen connects once HID registers.
        val desired = desiredDeviceAddress
        if (desired != null && service != null && service.isRegistered && !connected &&
            service.pendingAddress == null
        ) {
            desiredDeviceAddress = null
            service.devices().firstOrNull { it.address == desired }?.let { connectTo(it) }
        }
        // Notification Disconnect/Close wins over auto-reconnect, even if
        // this activity was recreated after the tap.
        if (service?.suppressAutoReconnect == true) {
            userDisconnected = true
            if (reconnectPhase == ReconnectPhase.WAITING ||
                reconnectPhase == ReconnectPhase.ATTEMPTING) cancelReconnect()
        }
        // Auto-reconnect bookkeeping driven by real connection events.
        if (connected) {
            cancelReconnect()
            mainHandler.post { flushDirect() }
            if (service?.suppressAutoReconnect != true) userDisconnected = false
            reconnectTarget = service?.hostAddress ?: reconnectTarget
        } else if (reconnectPhase == ReconnectPhase.ATTEMPTING &&
            service?.pendingAddress == null &&
            (message.startsWith("Không kết nối được") || message.startsWith("Đã ngắt kết nối") ||
                message.startsWith("Không bắt đầu được") || message.startsWith("Lỗi gửi HID"))
        ) {
            onReconnectAttemptFailed()
            return // onReconnectAttemptFailed re-renders with the new phase.
        } else if (reconnectPhase == ReconnectPhase.WAITING && service?.isRegistered == true &&
            service.pendingAddress == null && !userDisconnected && !reconnectScheduled
        ) {
            // HID finished registering while we waited: attempt now.
            scheduleReconnect()
        } else if (reconnectPhase == ReconnectPhase.IDLE && !userDisconnected &&
            service?.isRegistered == true && service.pendingAddress == null &&
            getSharedPreferences("ui", MODE_PRIVATE).getString("lastDeviceAddress", null) != null
        ) {
            // Session is up and a known device exists: reconnect on our own.
            kickReconnect()
            return
        }
        val pending = service?.pendingName
        val retrying = reconnectPhase == ReconnectPhase.WAITING ||
            reconnectPhase == ReconnectPhase.ATTEMPTING
        val lastName = getSharedPreferences("ui", MODE_PRIVATE).getString("lastDeviceName", null)
        val name = service?.hostName ?: pending ?: lastName ?: "Select device"
        val state = when {
            connected -> "connected"
            pending != null || retrying -> "connecting"
            else -> "disconnected"
        }
        deviceSubtitle.text = "$name $state ▾"
        connectProgress.visibility =
            if (!connected && (pending != null || retrying)) View.VISIBLE else View.GONE
        hintCard.visibility =
            if (screen == Screen.MOUSE && (connected || pending != null || retrying))
                View.VISIBLE else View.GONE
        banner.visibility = if (connected || pending != null || retrying) View.GONE else View.VISIBLE
        if (banner.visibility == View.VISIBLE) {
            val ready = reconnectPhase != ReconnectPhase.EXHAUSTED &&
                (service == null || service.isRegistered)
            bannerTitle.text = if (ready) "Ready to connect" else "Bluetooth connection failed"
            bannerText.text = when {
                ready && lastName == null -> "Choose the remote device to control."
                ready -> message
                else -> "Make sure Bluetooth is enabled on the remote device."
            }
            bannerConnect.text = "Connect"
            bannerConnect.isEnabled = true
            // Recovery stays visible in the failed state, not buried in Settings.
            bannerRestart.visibility =
                if (service != null || bound || RemoteService.running) View.VISIBLE else View.GONE
        }
        touchpad.inputEnabled = connected
        laserPad.inputEnabled = connected
        if (::wheel.isInitialized) wheel.isEnabled = connected
        if (::drag.isInitialized) drag.isEnabled = connected
        keyboard.setConnected(connected)
        pcPanel.setConnected(connected)
        multimediaHint?.text = when {
            !connected -> "Chưa kết nối — kết nối thiết bị để dùng phím media."
            service?.consumerReady == true -> "Đã kết nối — phím media sẵn sàng."
            else -> "Phím media cần profile Chuột + bàn phím (Settings → Controls → HID profile) " +
                "và report protocol trên máy đích."
        }
        if (screen == Screen.DEVICES) refreshDevices()
        updateAirMouse()
        scheduleJiggler()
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
        if (request == 4) {
            if (hasScanPermission()) startDiscovery()
            if (screen == Screen.SETUP) refreshSetup()
            return
        }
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

    private fun connectTo(device: BluetoothDevice) {
        reconnectTarget = device.address
        getSharedPreferences("ui", MODE_PRIVATE).edit()
            .putString("lastDeviceName", device.name ?: device.address)
            .putString("lastDeviceAddress", device.address).apply()
        remote?.connect(device)
        renderStatus(remote?.status ?: "Đang thay đổi kết nối…")
    }

    // ---- New connection / setup remote device screens ----
    private fun bondedDevices(): List<BluetoothDevice> {
        val service = remote
        return when {
            service != null -> service.devices()
            hasPermissions() -> getSystemService(BluetoothManager::class.java).adapter
                ?.bondedDevices?.toList().orEmpty().sortedBy { it.name ?: it.address }
            else -> emptyList()
        }
    }

    private fun majorClass(device: BluetoothDevice): Int =
        runCatching { device.bluetoothClass?.majorDeviceClass ?: 0 }.getOrDefault(0)

    /** Classified device row: blue circle for likely hosts, pink for peripherals. */
    private fun classifiedRow(device: BluetoothDevice, stateSuffix: String?): View {
        val major = majorClass(device)
        val possible = DeviceClassifier.possible(major)
        val name = device.name ?: device.address
        val status = DeviceClassifier.statusLabel(major) +
            (stateSuffix?.let { " · $it" } ?: "")
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBackground(palette.surface)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            contentDescription = "$name, $status"
            setOnClickListener { onDeviceTapped(device) }
        }
        val icon = when (DeviceClassifier.kind(major)) {
            DeviceKind.PHONE -> R.drawable.ic_phone
            DeviceKind.COMPUTER -> R.drawable.ic_laptop
            DeviceKind.AUDIO -> R.drawable.ic_headphones
            DeviceKind.PERIPHERAL -> R.drawable.ic_mouse_outline
            DeviceKind.UNKNOWN -> R.drawable.ic_devices
        }
        row.addView(ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (possible) 0xFF3578A6.toInt() else 0xFFD81B60.toInt())
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            contentDescription = null
        }, LinearLayout.LayoutParams(dp(52), dp(52)))
        val texts = column().apply { setPadding(dp(14), 0, 0, 0) }
        texts.addView(TextView(this).apply {
            text = name; textSize = 17f; setTextColor(palette.text)
        })
        texts.addView(TextView(this).apply {
            text = status; textSize = 13f; setTextColor(palette.muted)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        return row
    }

    private fun refreshDevices() {
        val list = devicesList ?: return
        if (screen != Screen.DEVICES && list.childCount > 0) return
        list.removeAllViews()
        list.setPadding(dp(4), dp(8), dp(4), dp(96))
        val service = remote
        list.addView(TextView(this).apply {
            text = "To control a device, select an existing Bluetooth device or add a new one."
            textSize = 15f; setTextColor(palette.text)
            background = cardBackground(palette.surface)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        })
        // Likely hosts first, peripherals after; alphabetical inside each group.
        val bonded = bondedDevices().sortedWith(
            compareByDescending<BluetoothDevice> { DeviceClassifier.possible(majorClass(it)) }
                .thenBy { it.name ?: it.address }
        )
        if (bonded.isEmpty()) {
            list.addView(label(
                "Chưa có thiết bị đã ghép đôi. Bấm + New device để thêm thiết bị.",
                color = palette.muted
            ))
        }
        bonded.forEach { device ->
            val state = when (device.address) {
                service?.hostAddress -> "connected"
                service?.pendingAddress -> "connecting"
                else -> null
            }
            list.addView(classifiedRow(device, state),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        list.addView(sectionLabel(this, palette, "Session"))
        list.addView(spaced(action("Disconnect", true, palette.accent) { userDisconnect() }))
        list.addView(spaced(action("Stop session", true, palette.accent) { stopSession() }))
        list.addView(spaced(action("Restart session", true, palette.accent) { restartSession() }))
        list.addView(spaced(action("Bluetooth settings", true, palette.accent) {
            startActivity(Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS))
        }))
    }

    private fun setupCard(title: String, subtitle: String, button: String, run: () -> Unit): View {
        val card = column().apply {
            background = cardBackground(palette.surface)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        card.addView(TextView(this).apply {
            text = title; textSize = 17f; setTextColor(palette.text)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            text = subtitle; textSize = 14f; setTextColor(palette.muted)
            setPadding(0, dp(6), 0, dp(10))
        })
        card.addView(action(button, textColor = palette.onAccent) { run() })
        return card
    }

    private fun refreshSetup() {
        val list = setupList ?: return
        list.removeAllViews()
        list.setPadding(dp(4), dp(8), dp(4), dp(24))
        when (setupMode) {
            SetupMode.OPTIONS -> {
                searchAutoStarted = false
                list.addView(setupCard(
                    "Connect to another device",
                    "Turn on Bluetooth on the remote device and make sure it is " +
                        "discoverable before starting the search.",
                    "Search device"
                ) { setupMode = SetupMode.SEARCH; refreshSetup() })
                list.addView(spaced(setupCard(
                    "Connect from another device",
                    "Turn on discoverability on this device to start a connection " +
                        "from the remote device.",
                    "Turn on discoverability"
                ) { discoverable() }))
                list.addView(spaced(setupCard(
                    "Connect to a hidden device",
                    "Enter the Bluetooth MAC address of a hidden device, for example " +
                        "a Chromecast with Google TV.",
                    "Enter MAC address"
                ) { setupMode = SetupMode.HIDDEN; refreshSetup() }))
            }
            SetupMode.SEARCH -> {
                list.addView(label(
                    if (discoveryRunning) "Searching for devices…"
                    else "Search finished. Tap a device to pair and connect.",
                    color = palette.muted
                ))
                list.addView(spaced(action("Search again", true, palette.accent) {
                    foundDevices.clear(); startDiscovery(); refreshSetup()
                }))
                val found = foundDevices.values.sortedWith(
                    compareByDescending<BluetoothDevice> { DeviceClassifier.possible(majorClass(it)) }
                        .thenBy { it.name ?: it.address }
                )
                if (found.isEmpty()) {
                    list.addView(label("Chưa tìm thấy thiết bị nào.", color = palette.muted))
                }
                found.forEach { device ->
                    val state = if (device.bondState == BluetoothDevice.BOND_BONDED) "paired" else null
                    list.addView(classifiedRow(device, state),
                        LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
                }
                if (!searchAutoStarted) {
                    searchAutoStarted = true
                    startDiscovery()
                }
            }
            SetupMode.HIDDEN -> {
                list.addView(label(
                    "Bluetooth MAC address (xx:xx:xx:xx:xx:xx)", color = palette.muted
                ))
                val boxes = LinearLayout(this).apply { gravity = Gravity.CENTER }
                for (index in 0 until 12) {
                    if (index > 0 && index % 2 == 0) {
                        boxes.addView(TextView(this).apply {
                            text = ":"; textSize = 20f; setTextColor(palette.muted)
                        })
                    }
                    boxes.addView(TextView(this).apply {
                        text = macEntry.digits.getOrNull(index)?.toString() ?: "·"
                        textSize = 20f; gravity = Gravity.CENTER
                        setTextColor(palette.text)
                        background = cardBackground(palette.surface, 8)
                        setPadding(0, dp(10), 0, dp(10))
                    }, LinearLayout.LayoutParams(0, -2, 1f).apply {
                        leftMargin = dp(2); rightMargin = dp(2)
                    })
                }
                list.addView(boxes)
                val keys = listOf(
                    listOf("A", "B", "C", "D", "E", "F"),
                    listOf("1", "2", "3", "4", "5", "6"),
                    listOf("7", "8", "9", "Clear", "0", "Back")
                )
                keys.forEach { rowKeys ->
                    list.addView(spaced(row(rowKeys.map { key ->
                        pill(key, palette.accent, "MAC key $key", 56) {
                            when (key) {
                                "Clear" -> macEntry.clear()
                                "Back" -> macEntry.back()
                                else -> macEntry.add(key[0])
                            }
                            refreshSetup()
                        }
                    }, 56)))
                }
                val connect = action("Connect", textColor = palette.onAccent) {
                    val address = macEntry.address() ?: return@action
                    val adapter = getSystemService(BluetoothManager::class.java).adapter
                    val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull()
                    if (device == null) {
                        Toast.makeText(this, "Địa chỉ MAC không hợp lệ", Toast.LENGTH_SHORT).show()
                    } else onDeviceTapped(device)
                }
                connect.isEnabled = macEntry.complete
                list.addView(spaced(connect))
            }
        }
    }

    // ---- Discovery + pairing ----
    private val discoveryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? =
                        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(
                            BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java
                        ) else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    if (device != null && foundDevices.put(device.address, device) == null &&
                        screen == Screen.SETUP && setupMode == SetupMode.SEARCH
                    ) refreshSetup()
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    discoveryRunning = false
                    if (screen == Screen.SETUP && setupMode == SetupMode.SEARCH) refreshSetup()
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device: BluetoothDevice? =
                        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(
                            BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java
                        ) else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    if (device != null && device.address == desiredBondAddress &&
                        device.bondState == BluetoothDevice.BOND_BONDED
                    ) {
                        desiredBondAddress = null
                        connectPickedDevice(device)
                    }
                }
            }
        }
    }
    private var discoveryReceiverRegistered = false

    private fun registerDiscoveryReceiver() {
        if (discoveryReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        registerReceiver(discoveryReceiver, filter)
        discoveryReceiverRegistered = true
    }

    private fun hasScanPermission(): Boolean = when {
        Build.VERSION.SDK_INT >= 31 ->
            checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        else -> checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun startDiscovery() {
        if (discoveryRunning) return
        if (!hasPermissions()) { startSession(); return }
        if (!hasScanPermission()) {
            requestPermissions(
                arrayOf(
                    if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_SCAN
                    else Manifest.permission.ACCESS_FINE_LOCATION
                ), 4
            )
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java).adapter ?: return
        if (!adapter.isEnabled) {
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 3)
            return
        }
        registerDiscoveryReceiver()
        discoveryRunning = adapter.startDiscovery()
    }

    private fun stopDiscovery() {
        if (!discoveryRunning) return
        discoveryRunning = false
        runCatching {
            getSystemService(BluetoothManager::class.java).adapter?.cancelDiscovery()
        }
    }

    private fun onDeviceTapped(device: BluetoothDevice) {
        stopDiscovery()
        cancelReconnect()
        userDisconnected = false
        remote?.allowAutoReconnect()
        reconnectTarget = device.address
        when {
            remote?.hostAddress == device.address -> showScreen(Screen.MOUSE)
            device.bondState != BluetoothDevice.BOND_BONDED -> {
                // Pair first; the bond receiver connects once pairing succeeds.
                desiredBondAddress = device.address
                getSharedPreferences("ui", MODE_PRIVATE).edit()
                    .putString("lastDeviceName", device.name ?: device.address)
                    .putString("lastDeviceAddress", device.address).apply()
                if (!runCatching { device.createBond() }.getOrDefault(false)) {
                    desiredBondAddress = null
                    Toast.makeText(
                        this, "Không bắt đầu được ghép đôi. Thử ghép đôi trong Cài đặt Bluetooth.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(this, "Đang ghép đôi…", Toast.LENGTH_SHORT).show()
                    if (remote == null) startSession()
                }
            }
            else -> connectPickedDevice(device)
        }
    }

    private fun connectPickedDevice(device: BluetoothDevice) {
        val service = remote
        when {
            service?.pendingAddress != null && service.pendingAddress != device.address ->
                Toast.makeText(this, "Đang kết nối thiết bị khác; chờ hoặc dừng phiên.", Toast.LENGTH_SHORT).show()
            service == null || !service.isRegistered -> {
                // Start the session first; renderStatus connects once HID registers.
                desiredDeviceAddress = device.address
                startSession()
            }
            service.connected && service.hostAddress != device.address -> switchHost(device)
            service.connected -> showScreen(Screen.MOUSE)
            else -> {
                connectTo(device)
                showScreen(Screen.MOUSE)
            }
        }
    }

    /** Switch host respecting the session guard: disconnect first, connect when free. */
    private fun switchHost(device: BluetoothDevice) {
        cancelReconnect()
        remote?.disconnect()
        var attempts = 0
        val poll = object : Runnable {
            override fun run() {
                attempts++
                val service = remote ?: return
                when {
                    !service.connected && service.pendingAddress == null -> {
                        connectTo(device)
                        showScreen(Screen.MOUSE)
                    }
                    attempts < 25 -> mainHandler.postDelayed(this, 200)
                    else -> Toast.makeText(
                        this@MainActivity,
                        "Chưa ngắt được máy hiện tại; thử lại sau.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
        mainHandler.postDelayed(poll, 200)
    }

    // ---- Display application ----
    private fun applyOrientation() {
        requestedOrientation = when (settings.orientation) {
            ScreenOrientation.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ScreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            ScreenOrientation.REVERSE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            ScreenOrientation.REVERSE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        }
    }

    private fun applyLockScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(settings.showOverLockScreen)
        } else if (settings.showOverLockScreen) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    private fun applyKeepScreenOn() {
        // Presenter always keeps the screen on while presenting.
        if (settings.keepScreenOn || screen == Screen.PRESENTER) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun applyFullscreen() {
        if (!::layout.isInitialized) return
        val controller = WindowCompat.getInsetsController(window, layout)
        if (fullscreenActive) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun setFullscreen(active: Boolean) {
        fullscreenActive = active
        settings.startFullscreen = active
        applyFullscreen()
    }

    private fun applySettingsToViews() {
        touchpad.sensitivity = settings.pointerSpeed
        touchpad.scrollSensitivity = settings.scrollSpeed
        touchpad.clicksEnabled = settings.touchpadClicks
        touchpad.penMode = settings.penMode
        touchpad.momentumEnabled = settings.scrollMomentum
        touchpad.haptics = settings.touchVibrations
        touchpad.doubleTapDrag = !(::drag.isInitialized && drag.isChecked) && !settings.penMode
        touchpad.setPadColor(palette.touchpad, palette.touchpadBorder)
        laserPad.sensitivity = settings.pointerSpeed
        laserPad.scrollSensitivity = settings.scrollSpeed
        laserPad.clicksEnabled = true
        laserPad.penMode = false
        laserPad.momentumEnabled = settings.scrollMomentum
        laserPad.haptics = settings.touchVibrations
        laserPad.setPadColor(palette.touchpad, palette.touchpadBorder)
        keyboard.setTelex(settings.telex)
        pcPanel.setTelex(settings.telex)
        buildMousePane()
        updateInputBar()
        applyKeepScreenOn()
        applyLockScreen()
        updateAirMouse()
        scheduleJiggler()
    }

    // ---- Volume-button mapping (foreground only, default passes through) ----
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val action = volumeActionFor(keyCode) ?: return super.onKeyDown(keyCode, event)
        if (foreground) {
            when (action) {
                VolumeAction.VOL_UP -> consumerAction(HidReports.CONSUMER_VOLUME_UP)
                VolumeAction.VOL_DOWN -> consumerAction(HidReports.CONSUMER_VOLUME_DOWN)
                VolumeAction.PAGE_UP -> keyAction(75)
                VolumeAction.PAGE_DOWN -> keyAction(78)
                VolumeAction.MOUSE_LEFT -> if (event.repeatCount == 0) clickAction(1)
                VolumeAction.MOUSE_RIGHT -> if (event.repeatCount == 0) clickAction(2)
                VolumeAction.SYSTEM -> Unit
            }
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (volumeActionFor(keyCode) == null) return super.onKeyUp(keyCode, event)
        return true
    }

    private fun volumeActionFor(keyCode: Int): VolumeAction? = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP ->
            VolumeMapping.actionFor(true, settings.volumeUpAction, settings.volumeDownAction)
        KeyEvent.KEYCODE_VOLUME_DOWN ->
            VolumeMapping.actionFor(false, settings.volumeUpAction, settings.volumeDownAction)
        else -> null
    }

    // ---- Settings bottom sheet ----
    private fun openSettings(tab: Int = 0) {
        settingsTab = tab
        if (Build.VERSION.SDK_INT < 28) {
            val panel = column().apply { setPadding(dp(24), dp(16), dp(24), dp(16)) }
            panel.addView(label(versionLabel(), color = palette.text))
            lateinit var dialog: androidx.appcompat.app.AlertDialog
            panel.addView(action("Kiểm tra cập nhật", true, palette.accent) {
                dialog.dismiss(); checkUpdate(manual = true)
            })
            dialog = MaterialAlertDialogBuilder(this).setTitle("Cài đặt")
                .setView(ScrollView(this).apply { addView(panel) })
                .setPositiveButton("Đóng", null).show()
            return
        }
        val sheet = BottomSheetDialog(this)
        settingsSheet = sheet
        val container = column().apply {
            setBackgroundColor(palette.background)
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }
        container.addView(View(this).apply {
            background = cardBackground(palette.muted, 3)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(8)
            }
        })
        val tabs = TabLayout(this).apply {
            setBackgroundColor(palette.background)
            setTabTextColors(palette.muted, palette.accent)
            setSelectedTabIndicatorColor(palette.accent)
            listOf("Controls", "Mouse", "Keyboard", "Display").forEach {
                addTab(newTab().setText(it))
            }
        }
        container.addView(tabs)
        val tabContent = column()
        val scroll = ScrollView(this).apply { addView(tabContent) }
        container.addView(scroll, LinearLayout.LayoutParams(
            -1, (resources.displayMetrics.heightPixels * 0.78).toInt()
        ))
        fun buildTab(index: Int) {
            settingsTab = index
            tabContent.removeAllViews()
            when (index) {
                0 -> controlsTab(tabContent) { buildTab(0) }
                1 -> mouseTab(tabContent) { buildTab(1) }
                2 -> keyboardTab(tabContent) { buildTab(2) }
                else -> displayTab(tabContent) { buildTab(3) }
            }
        }
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = buildTab(tab.position)
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
        sheet.setContentView(container)
        sheet.setOnDismissListener { if (settingsSheet === sheet) settingsSheet = null }
        sheet.show()
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        if (tab in 0..3 && tab != 0) tabs.getTabAt(tab)?.select() else buildTab(0)
    }

    private fun versionLabel(): String {
        val info = packageManager.getPackageInfo(packageName, 0)
        val build = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode
            else @Suppress("DEPRECATION") info.versionCode.toLong()
        return "BlueRemote ${info.versionName} (build $build)"
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val card = column().apply {
            background = cardBackground(palette.surface)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        parent.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        return card
    }

    private fun switchRow(
        parent: LinearLayout, title: String, checked: Boolean, onChange: (Boolean) -> Unit
    ): MaterialSwitch {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply {
            text = title; textSize = 16f; setTextColor(palette.text)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val switch = MaterialSwitch(this).apply {
            contentDescription = title
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        row.addView(switch)
        card(parent).addView(row)
        return switch
    }

    private fun sliderRow(
        parent: LinearLayout, title: String, value: Float, from: Float, to: Float,
        format: (Float) -> String, onChange: (Float) -> Unit
    ) {
        val card = card(parent)
        val label = TextView(this).apply {
            text = "$title: ${format(value)}"; textSize = 16f; setTextColor(palette.text)
        }
        card.addView(label)
        card.addView(Slider(this).apply {
            valueFrom = from; valueTo = to; stepSize = 0.25f
            this.value = value.coerceIn(from, to)
            contentDescription = title
            addOnChangeListener { _, newValue, _ ->
                label.text = "$title: ${format(newValue)}"
                onChange(newValue)
            }
        })
    }

    private fun choiceRow(
        parent: LinearLayout, title: String, current: String,
        options: List<String>, onPick: (Int) -> Unit
    ) {
        val card = card(parent)
        card.addView(TextView(this).apply {
            text = title; textSize = 16f; setTextColor(palette.text)
        })
        card.addView(TextView(this).apply {
            text = current; textSize = 14f; setTextColor(palette.muted)
        })
        card.contentDescription = title
        card.setOnClickListener {
            MaterialAlertDialogBuilder(this).setTitle(title)
                .setSingleChoiceItems(options.toTypedArray(), options.indexOf(current)) { dialog, index ->
                    dialog.dismiss()
                    onPick(index)
                }
                .setNegativeButton("Đóng", null).show()
        }
    }

    private fun segmentedRow(
        parent: LinearLayout, title: String, options: List<String>, selected: Int,
        onPick: (Int) -> Unit
    ) {
        val card = card(parent)
        card.addView(TextView(this).apply {
            text = title; textSize = 16f; setTextColor(palette.text)
        })
        val group = com.google.android.material.button.MaterialButtonToggleGroup(this).apply {
            isSingleSelection = true; isSelectionRequired = true
        }
        options.forEachIndexed { index, option ->
            val button = action(option, true, palette.accent) {}.apply {
                id = View.generateViewId()
                backgroundTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.selected, palette.surface)
                )
                setTextColor(ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.text, palette.accent)
                ))
                setOnClickListener { onPick(index) }
            }
            group.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
            if (index == selected) group.check(button.id)
        }
        card.addView(group)
    }

    private fun controlsTab(parent: LinearLayout, rebuild: () -> Unit) {
        switchRow(parent, "Show media control buttons", settings.showMediaButtons) {
            settings.showMediaButtons = it; buildMousePane()
        }
        switchRow(parent, "Show shortcuts", settings.showShortcuts) {
            settings.showShortcuts = it; buildMousePane()
        }
        switchRow(parent, "Show Android navigation buttons", settings.showNavButtons) {
            settings.showNavButtons = it; buildMousePane()
        }
        parent.addView(sectionLabel(this, palette, "BlueRemote"))
        val infoCard = card(parent)
        infoCard.addView(TextView(this).apply {
            text = versionLabel(); textSize = 16f; setTextColor(palette.text)
        })
        infoCard.addView(action("Kiểm tra cập nhật", true, palette.accent) {
            settingsSheet?.dismiss(); checkUpdate(manual = true)
        })
        switchRow(parent, "Slow send (60 ms/report)", slowSend()) { enabled ->
            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("slowSend", enabled).apply()
            remote?.keyInterval = if (enabled) 60 else 30
        }
        val profiles = HidReports.Profile.values()
        val currentProfile = getSharedPreferences("debug", MODE_PRIVATE)
            .getString("profile", "COMBINED") ?: "COMBINED"
        choiceRow(
            parent, "HID profile",
            profiles.firstOrNull { it.name == currentProfile }?.label ?: currentProfile,
            profiles.map { it.label }
        ) { index ->
            stopSession()
            getSharedPreferences("debug", MODE_PRIVATE).edit()
                .putString("profile", profiles[index].name).apply()
            renderStatus("Đã chọn ${profiles[index].label}. Quên ghép đôi cả hai máy, bấm Connect rồi ghép lại.")
            rebuild()
        }
        switchRow(parent, "Debug log", debug.enabled) { enabled ->
            debug.enabled = enabled; remote?.debugSnapshot()
        }
        val debugCard = card(parent)
        debugCard.addView(TextView(this).apply {
            text = "Bật debug, thử kết nối/vuốt/gõ, sau đó Xuất log. Chọn hoặc tạo thư mục " +
                "BlueRemote trong Bộ nhớ trong. Log không chứa nội dung văn bản/phím gõ."
            textSize = 14f; setTextColor(palette.muted)
        })
        debugCard.addView(action("Choose BlueRemote folder", true, palette.accent) {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                ), 40
            )
        })
        debugCard.addView(action("Export log", true, palette.accent) {
            Toast.makeText(this, debug.export(), Toast.LENGTH_LONG).show()
        })
        debugCard.addView(action("Stop Bluetooth session", true, palette.accent) { stopSession() })
    }

    private fun slowSend() = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("slowSend", false)

    private fun mouseTab(parent: LinearLayout, rebuild: () -> Unit) {
        val hasGyro = gyroscope != null
        val airSwitch = switchRow(parent, "Use Air Mouse", settings.airMouse && hasGyro) { enabled ->
            if (enabled && !hasGyro) {
                Toast.makeText(this, "Thiết bị này không có con quay hồi chuyển (gyroscope).", Toast.LENGTH_LONG).show()
                rebuild()
            } else {
                settings.airMouse = enabled
                updateAirMouse()
            }
        }
        if (!hasGyro) {
            airSwitch.isEnabled = false
            parent.addView(label("No gyroscope on this device — Air Mouse unavailable.", color = palette.muted))
        }
        sliderRow(parent, "Air mouse sensitivity", settings.airMouseSensitivity, 0.25f, 3f,
            { "${it}×" }) { settings.airMouseSensitivity = it }
        parent.addView(sectionLabel(this, palette, "Touch pad"))
        switchRow(parent, "Touch pad mouse clicks", settings.touchpadClicks) {
            settings.touchpadClicks = it; applySettingsToViews()
        }
        segmentedRow(
            parent, "Display mouse buttons",
            ButtonsPosition.values().map { it.label }, settings.mouseButtonsPosition.ordinal
        ) { index ->
            settings.mouseButtonsPosition = ButtonsPosition.values()[index]
            buildMousePane()
        }
        // Multi-select click pads: Left / Middle / Right.
        val buttonsCard = card(parent)
        buttonsCard.addView(TextView(this).apply {
            text = "Mouse buttons"; textSize = 16f; setTextColor(palette.text)
        })
        val group = com.google.android.material.button.MaterialButtonToggleGroup(this).apply {
            isSingleSelection = false
        }
        listOf("Left" to 1, "Middle" to 4, "Right" to 2).forEach { (title, bit) ->
            val button = action(title, true, palette.accent) {}.apply {
                id = View.generateViewId()
                backgroundTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.selected, palette.surface)
                )
                setTextColor(ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(palette.text, palette.accent)
                ))
                setOnClickListener {
                    settings.mouseButtonsMask =
                        if (isChecked) settings.mouseButtonsMask or bit
                        else settings.mouseButtonsMask and bit.inv()
                    buildMousePane()
                }
            }
            group.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
            if (settings.mouseButtonsMask and bit != 0) group.check(button.id)
        }
        buttonsCard.addView(group)
        sliderRow(parent, "Pointer speed", settings.pointerSpeed, 0.25f, 2f, { "${it}×" }) {
            settings.pointerSpeed = it; applySettingsToViews()
        }
        segmentedRow(
            parent, "Scroll bar",
            ScrollBarPosition.values().map { it.label }, settings.scrollBarPosition.ordinal
        ) { index ->
            settings.scrollBarPosition = ScrollBarPosition.values()[index]
            buildMousePane()
        }
        sliderRow(parent, "Scroll speed", settings.scrollSpeed, 0.25f, 2f, { "${it}×" }) {
            settings.scrollSpeed = it; applySettingsToViews()
        }
        switchRow(parent, "Invert scroll direction", settings.invertScroll) {
            settings.invertScroll = it
        }
        switchRow(parent, "Scroll momentum", settings.scrollMomentum) {
            settings.scrollMomentum = it; applySettingsToViews()
        }
        choiceRow(
            parent, "Move mouse periodically (Mouse Jiggler)",
            settings.jiggler.label, JigglerMode.values().map { it.label }
        ) { index ->
            settings.jiggler = JigglerMode.values()[index]
            scheduleJiggler()
            rebuild()
        }
        switchRow(parent, "Pen drawing mode", settings.penMode) {
            settings.penMode = it; applySettingsToViews()
        }
    }

    private fun keyboardTab(parent: LinearLayout, rebuild: () -> Unit) {
        choiceRow(
            parent, "Keyboard language", settings.keyboardLanguage.label,
            KeyboardLanguage.values().map { it.label }
        ) { index ->
            settings.keyboardLanguage = KeyboardLanguage.values()[index]
            keyboard.setTelex(settings.telex)
            pcPanel.setTelex(settings.telex)
            rebuild()
        }
        choiceRow(
            parent, "Show text input bar", settings.textInputBar.label,
            TextInputBarMode.values().map { it.label }
        ) { index ->
            settings.textInputBar = TextInputBarMode.values()[index]
            if (settings.textInputBar == TextInputBarMode.NEVER) inputArmed = false
            updateInputBar()
            rebuild()
        }
        choiceRow(
            parent, "Volume up button",
            VolumeMapping.label(settings.volumeUpAction),
            VolumeAction.values().map { VolumeMapping.label(it) }
        ) { index ->
            settings.volumeUpAction = VolumeAction.values()[index]
            rebuild()
        }
        choiceRow(
            parent, "Volume down button",
            VolumeMapping.label(settings.volumeDownAction),
            VolumeAction.values().map { VolumeMapping.label(it) }
        ) { index ->
            settings.volumeDownAction = VolumeAction.values()[index]
            rebuild()
        }
    }

    private fun displayTab(parent: LinearLayout, rebuild: () -> Unit) {
        if (settings.tronStyle) {
            parent.addView(label(
                "Tron style is on: it overrides Theme color and Design until turned off.",
                color = palette.muted
            ))
        }
        choiceRow(
            parent, "Theme color", settings.themeColor.label,
            ThemeColor.values().map { it.label }
        ) { index ->
            settings.themeColor = ThemeColor.values()[index]
            recreateForDisplay()
        }
        choiceRow(
            parent, "Design", settings.design.label,
            Design.values().map { it.label }
        ) { index ->
            settings.design = Design.values()[index]
            recreateForDisplay()
        }
        switchRow(parent, "Tron style", settings.tronStyle) {
            settings.tronStyle = it
            recreateForDisplay()
        }
        switchRow(parent, "Start in full screen mode", settings.startFullscreen) {
            setFullscreen(it)
        }
        choiceRow(
            parent, "Screen orientation", settings.orientation.label,
            ScreenOrientation.values().map { it.label }
        ) { index ->
            val previous = settings.orientation
            settings.orientation = ScreenOrientation.values()[index]
            if (settings.orientation != previous) {
                // Rotation recreates the activity; reopen Display tab afterwards.
                getSharedPreferences("ui", MODE_PRIVATE).edit()
                    .putInt("pendingSettingsTab", 3).apply()
                settingsSheet?.dismiss()
                applyOrientation()
            } else rebuild()
        }
        switchRow(parent, "Keep screen on", settings.keepScreenOn) {
            settings.keepScreenOn = it; applyKeepScreenOn()
        }
        switchRow(parent, "Show app over lock screen", settings.showOverLockScreen) {
            settings.showOverLockScreen = it; applyLockScreen()
        }
        switchRow(parent, "Touch vibrations", settings.touchVibrations) {
            settings.touchVibrations = it; applySettingsToViews()
        }
    }

    /** Theme/design changes rebuild the activity so every view recolours consistently. */
    private fun recreateForDisplay() {
        getSharedPreferences("ui", MODE_PRIVATE).edit()
            .putInt("pendingSettingsTab", 3).apply()
        settingsSheet?.dismiss()
        recreate()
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
        desiredDeviceAddress = null
        userDisconnected = true
        cancelReconnect()
        stopDiscovery()
        remote?.release(); remote?.onStatus = null; remote?.onRelease = null; remote?.onTransfer = null
        remote?.onUserDisconnect = null; remote?.onCloseApp = null
        if (bound) { unbindService(connection); bound = false }
        remote = null; stopService(Intent(this, RemoteService::class.java)); renderStatus("Phiên đã dừng")
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        updateAirMouse()
        scheduleJiggler()
        if (awaitingInstallPermission && packageManager.canRequestPackageInstalls()) {
            awaitingInstallPermission = false
            pendingInstallFile()?.let { installNow(it) }
        }
    }

    override fun onPause() {
        foreground = false
        updateAirMouse()
        scheduleJiggler()
        if (::touchpad.isInitialized) touchpad.stopMomentum()
        if (::laserPad.isInitialized) laserPad.stopMomentum()
        remote?.release()
        super.onPause()
    }

    override fun onDestroy() {
        stopDiscovery()
        if (discoveryReceiverRegistered) {
            runCatching { unregisterReceiver(discoveryReceiver) }
            discoveryReceiverRegistered = false
        }
        progressHandler.removeCallbacksAndMessages(null)
        mainHandler.removeCallbacksAndMessages(null)
        settingsSheet?.dismiss(); settingsSheet = null
        updateDialog?.dismiss(); updateDialog = null
        remote?.onStatus = null; remote?.onRelease = null; remote?.onTransfer = null
        remote?.onUserDisconnect = null; remote?.onCloseApp = null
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
