package com.oprecorder.app.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.oprecorder.app.MainActivity
import com.oprecorder.app.data.SettingsRepository
import com.oprecorder.app.model.RecordingConfig
import com.oprecorder.app.model.RecordingPhase
import com.oprecorder.app.model.RecordingSessionBus
import com.oprecorder.app.service.ScreenRecordingService
import com.oprecorder.app.util.MediaStoreHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private lateinit var settingsRepo: SettingsRepository
    private var touchSlopPx = 12

    private var bubbleContainer: LinearLayout? = null
    private var mainCircleBtn: FrameLayout? = null
    private var mainCircleLabel: TextView? = null
    private var expandedMenu: LinearLayout? = null
    private var menuDurationText: TextView? = null
    private var pauseResumeBtn: TextView? = null
    private var windowParams: WindowManager.LayoutParams? = null

    private var brushCanvasView: BrushDrawingView? = null
    private var brushToolbarView: View? = null

    private var isMenuExpanded = false
    private var isBrushOpen = false
    private var isRecordingNow = false
    private var isPausedNow = false
    private var latestConfig = RecordingConfig()

    // Smoothly reduces opacity after 2 seconds of inactivity without hiding the button
    private val autoDimRunnable = Runnable {
        val targetAlpha = minOf(latestConfig.floatingOpacity, IDLE_DIM_OPACITY).coerceAtLeast(0.28f)
        bubbleContainer?.animate()?.alpha(targetAlpha)?.setDuration(240L)?.start()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        settingsRepo = SettingsRepository(this)
        touchSlopPx = ViewConfiguration.get(this).scaledTouchSlop.coerceAtLeast(dp(8))
        observeState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_HIDE -> { closeBrushOverlay(); removeBubble(); stopSelf() }
            ACTION_OPEN_BRUSH -> { ensureBubble(); restoreFullOpacityAndScheduleDim(); openBrushOverlay() }
            ACTION_RESET_POSITION -> {
                windowParams?.let { p ->
                    p.x = dp(16); p.y = dp(220)
                    bubbleContainer?.let { runCatching { windowManager.updateViewLayout(it, p) } }
                }
                restoreFullOpacityAndScheduleDim()
            }
            else -> { ensureBubble(); restoreFullOpacityAndScheduleDim() }
        }
        return START_NOT_STICKY
    }

    private fun restoreFullOpacityAndScheduleDim() {
        mainHandler.removeCallbacks(autoDimRunnable)
        bubbleContainer?.animate()?.alpha(latestConfig.floatingOpacity.coerceIn(0.35f, 1.0f))?.setDuration(120L)?.start()
        if (!isMenuExpanded) {
            mainHandler.postDelayed(autoDimRunnable, IDLE_DIM_DELAY_MS)
        }
    }

    private fun observeState() {
        scope.launch {
            settingsRepo.configFlow.collectLatest { cfg ->
                latestConfig = cfg
                applyBubbleAppearance(cfg)
            }
        }
        scope.launch {
            RecordingSessionBus.phase.collect { phase ->
                when (phase) {
                    is RecordingPhase.Recording -> {
                        isRecordingNow = true
                        isPausedNow = phase.isPaused
                        val dur = MediaStoreHelper.formatDuration(phase.elapsedSeconds)
                        mainCircleLabel?.text = if (phase.isPaused) "II" else dur
                        menuDurationText?.text = if (phase.isPaused) "$dur (Paused)" else dur
                        pauseResumeBtn?.text = if (phase.isPaused) "Resume" else "Pause"
                    }
                    is RecordingPhase.Countdown -> {
                        isRecordingNow = false
                        mainCircleLabel?.text = "${phase.secondsRemaining}s"
                        menuDurationText?.text = "Starting…"
                    }
                    else -> {
                        isRecordingNow = false
                        isPausedNow = false
                        mainCircleLabel?.text = "REC"
                        menuDurationText?.text = "00:00"
                        pauseResumeBtn?.text = "Pause"
                    }
                }
            }
        }
    }

    private fun applyBubbleAppearance(cfg: RecordingConfig) {
        val btn = mainCircleBtn ?: return
        val px = dp(cfg.floatingSizeDp)
        btn.layoutParams = LinearLayout.LayoutParams(px, px)
        bubbleContainer?.alpha = cfg.floatingOpacity.coerceIn(0.35f, 1.0f)
        bubbleContainer?.requestLayout()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun ensureBubble() {
        if (bubbleContainer != null) return

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = latestConfig.floatingOpacity.coerceIn(0.35f, 1.0f)
        }

        val sizePx = dp(latestConfig.floatingSizeDp)
        val circleLabel = TextView(this).apply {
            text = "REC"
            setTextColor(Color.parseColor("#F4F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
        }
        mainCircleLabel = circleLabel

        val circle = FrameLayout(this).apply {
            background = roundedBg(Color.parseColor("#EBE11D48"), dp(40), Color.parseColor("#FFFFFF"), dp(1))
            addView(circleLabel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        mainCircleBtn = circle

        // Expanded compact menu with Duration, Pause/Resume, Stop, Brush, Screenshot
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(10), dp(6), dp(8), dp(6))
            background = roundedBg(Color.parseColor("#F2121216"), dp(18), Color.parseColor("#2E2E38"), dp(1))
        }

        val durText = TextView(this).apply {
            text = "00:00"
            setTextColor(Color.parseColor("#F4F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            fontFeatureSettings = "tnum"
            setPadding(0, 0, dp(8), 0)
        }
        menuDurationText = durText

        val pauseBtn = makeChipButton("Pause", Color.parseColor("#26262E")) {
            if (!isRecordingNow) return@makeChipButton
            val act = if (isPausedNow) ScreenRecordingService.ACTION_RESUME else ScreenRecordingService.ACTION_PAUSE
            startService(Intent(this, ScreenRecordingService::class.java).apply { action = act })
            restoreFullOpacityAndScheduleDim()
        }
        pauseResumeBtn = pauseBtn

        val stopBtn = makeChipButton("Stop", Color.parseColor("#E11D48")) {
            if (isRecordingNow) startService(ScreenRecordingService.buildStopIntent(this))
            else startActivity(Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_TRIGGER_START, true)
            })
            toggleMenu(false)
        }

        val brushBtn = makeChipButton("Brush", Color.parseColor("#26262E")) {
            if (isBrushOpen) closeBrushOverlay() else openBrushOverlay()
            toggleMenu(false)
        }

        val shotBtn = makeChipButton("Shot", Color.parseColor("#26262E")) {
            startService(Intent(this, ScreenRecordingService::class.java).apply { action = ScreenRecordingService.ACTION_SCREENSHOT })
            toggleMenu(false)
        }

        menu.addView(durText)
        menu.addView(pauseBtn, spacedParams(0, 4))
        menu.addView(stopBtn, spacedParams(0, 4))
        menu.addView(brushBtn, spacedParams(0, 4))
        menu.addView(shotBtn)
        expandedMenu = menu

        root.addView(circle, LinearLayout.LayoutParams(sizePx, sizePx))
        root.addView(menu, spacedParams(6, 0))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = latestConfig.floatingPosX.coerceAtLeast(0)
            y = latestConfig.floatingPosY.coerceAtLeast(0)
        }

        var startX = 0; var startY = 0
        var downRawX = 0f; var downRawY = 0f
        var dragging = false

        circle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    restoreFullOpacityAndScheduleDim()
                    startX = params.x; startY = params.y
                    downRawX = event.rawX; downRawY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    // Prevent slight finger jitter from being treated as a drag OR accidental move as a tap
                    if (!dragging && (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = (startX + dx).toInt().coerceAtLeast(0)
                        params.y = (startY + dy).toInt().coerceAtLeast(0)
                        windowManager.updateViewLayout(root, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val sx = params.x; val sy = params.y
                        scope.launch(Dispatchers.IO) { settingsRepo.saveFloatingPosition(sx, sy) }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        toggleMenu(!isMenuExpanded)
                    }
                    restoreFullOpacityAndScheduleDim()
                    true
                }
                else -> false
            }
        }

        windowManager.addView(root, params)
        bubbleContainer = root
        windowParams = params
    }

    private fun toggleMenu(expand: Boolean) {
        isMenuExpanded = expand
        expandedMenu?.visibility = if (expand) View.VISIBLE else View.GONE
        restoreFullOpacityAndScheduleDim()
    }

    private fun openBrushOverlay() {
        if (isBrushOpen) return
        isBrushOpen = true
        val canvas = BrushDrawingView(this).apply {
            strokeColor = latestConfig.defaultBrushColor
            strokeWidthPx = latestConfig.defaultBrushSizePx
        }
        windowManager.addView(
            canvas,
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
        )
        brushCanvasView = canvas

        val bar = buildBrushToolbar(canvas)
        windowManager.addView(
            bar,
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(40) }
        )
        brushToolbarView = bar
    }

    private fun buildBrushToolbar(canvas: BrushDrawingView): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundedBg(Color.parseColor("#F0121216"), dp(18), Color.parseColor("#26262E"), dp(1))
        }
        val colors = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(0xFFE11D48.toInt(), 0xFFFFFFFF.toInt(), 0xFFF59E0B.toInt(), 0xFF38BDF8.toInt(), 0xFF22C55E.toInt(), 0xFF111115.toInt()).forEachIndexed { i, c ->
            val v = View(this).apply {
                background = roundedBg(c, dp(12), Color.parseColor("#525260"), dp(1))
                setOnClickListener { canvas.strokeColor = c }
            }
            colors.addView(v, LinearLayout.LayoutParams(dp(26), dp(26)).apply { if (i < 5) rightMargin = dp(8) })
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        listOf("S" to 8f, "M" to 16f, "L" to 28f).forEach { (l, px) ->
            actions.addView(makeChipButton(l, Color.parseColor("#1E1E24")) { canvas.strokeWidthPx = px }, spacedParams(0, 5))
        }
        actions.addView(makeChipButton("Undo", Color.parseColor("#26262E")) { canvas.undo() }, spacedParams(4, 5))
        actions.addView(makeChipButton("Clear", Color.parseColor("#26262E")) { canvas.clearAll() }, spacedParams(0, 5))
        actions.addView(makeChipButton("Close", Color.parseColor("#E11D48")) { closeBrushOverlay() })
        wrapper.addView(colors); wrapper.addView(actions)
        return wrapper
    }

    private fun closeBrushOverlay() {
        isBrushOpen = false
        brushToolbarView?.let { runCatching { windowManager.removeView(it) } }; brushToolbarView = null
        brushCanvasView?.let { runCatching { windowManager.removeView(it) } }; brushCanvasView = null
    }

    private fun removeBubble() {
        mainHandler.removeCallbacks(autoDimRunnable)
        bubbleContainer?.let { runCatching { windowManager.removeView(it) } }
        bubbleContainer = null; mainCircleBtn = null; mainCircleLabel = null
        expandedMenu = null; menuDurationText = null; pauseResumeBtn = null; windowParams = null
    }

    private fun makeChipButton(label: String, bgColor: Int, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; setTextColor(Color.parseColor("#F4F4F6")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setPadding(dp(9), dp(6), dp(9), dp(6)); background = roundedBg(bgColor, dp(10), 0, 0)
        setOnClickListener { onClick() }
    }

    private fun roundedBg(fill: Int, radiusPx: Int, strokeColor: Int, strokePx: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill); cornerRadius = radiusPx.toFloat(); if (strokePx > 0) setStroke(strokePx, strokeColor)
    }

    private fun spacedParams(leftDp: Int, rightDp: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { leftMargin = dp(leftDp); rightMargin = dp(rightDp) }

    private fun dp(value: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    override fun onDestroy() {
        closeBrushOverlay(); removeBubble(); scope.cancel(); super.onDestroy()
    }

    companion object {
        private const val IDLE_DIM_DELAY_MS = 2000L
        private const val IDLE_DIM_OPACITY = 0.36f

        const val ACTION_SHOW = "com.oprecorder.app.overlay.SHOW"
        const val ACTION_HIDE = "com.oprecorder.app.overlay.HIDE"
        const val ACTION_OPEN_BRUSH = "com.oprecorder.app.overlay.OPEN_BRUSH"
        const val ACTION_RESET_POSITION = "com.oprecorder.app.overlay.RESET_POSITION"

        fun showIntent(context: Context) = Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_SHOW }
        fun hideIntent(context: Context) = Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_HIDE }
        fun openBrushIntent(context: Context) = Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_OPEN_BRUSH }
        fun resetPositionIntent(context: Context) = Intent(context, FloatingOverlayService::class.java).apply { action = ACTION_RESET_POSITION }
    }
}
