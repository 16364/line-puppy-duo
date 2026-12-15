package com.linepuppy.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.linepuppy.app.MainActivity
import com.linepuppy.app.R
import com.linepuppy.app.data.AppSettings
import com.linepuppy.app.data.ChatHistoryStore
import com.linepuppy.app.data.SettingsDataStore
import com.linepuppy.app.data.network.ChatErrorKind
import com.linepuppy.app.data.network.ChatStreamEvent
import com.linepuppy.app.data.repository.ChatRepository
import com.linepuppy.app.data.repository.PhraseCategory
import com.linepuppy.app.data.repository.PhraseRepository
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.OverlayGeometry
import com.linepuppy.app.overlay.OverlayPermission
import com.linepuppy.app.overlay.PetOverlayRuntime
import com.linepuppy.app.overlay.PetTouchController
import com.linepuppy.app.overlay.TapStateMachine
import com.linepuppy.app.ui.overlay.FloatingChatInputWindow
import com.linepuppy.app.ui.overlay.LinePuppyView
import com.linepuppy.app.ui.overlay.RadialMenuOverlay
import com.linepuppy.app.ui.overlay.SpeechBubbleView
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Final Phase 3 overlay service:
 * - window + drag + walking
 * - local tap/switch/sleep interactions with zero-token phrases
 * - SSE chat, typewriter speech bubble, focus-safe input window
 * - edge-aware radial menu, battery/sedentary proactive bubbles
 */
class PetOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var petView: View? = null
    private var petVisual: LinePuppyView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var touchController: PetTouchController? = null
    private var scheduler: AutonomousBehaviorScheduler? = null
    private var walkJob: Job? = null
    private var isAdded = false
    private var foregroundReady = false
    private var characterRequestVersion = 0
    private var currentCharacter = PuppyCharacter.MALTESE
    private var deferredCharacter: PuppyCharacter? = null

    private var lastInteractionMs = 0L
    private var walkDirection = 1
    private var lastDragX = 0
    private var lastDragY = 0

    private val tapStateMachine = TapStateMachine()
    private var pendingSingleTap: Runnable? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * A desktop pet must never take the whole app down. `SupervisorJob` only
     * isolates sibling coroutines from each other, it does not swallow
     * exceptions: an uncaught failure inside `serviceScope` would otherwise
     * reach the default uncaught-exception handler and kill the process.
     */
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, throwable ->
                Log.e(TAG, "uncaught exception in overlay service scope", throwable)
                stopSelf()
            },
    )
    private val settingsState = MutableStateFlow(AppSettings())

    private lateinit var settingsDataStore: SettingsDataStore
    private lateinit var phraseRepository: PhraseRepository
    private lateinit var chatRepository: ChatRepository
    private var deviceStateMonitor: DeviceStateMonitor? = null
    private var deviceMonitorStarted = false
    private var lastLowBatteryReminderMs = 0L

    private var bubbleView: SpeechBubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleVisible = false
    private var bubbleAttached = false
    private var bubbleHideRunnable: Runnable? = null
    private var bubbleGeneration = 0
    private var bubblePositionScheduled = false
    private var hasGreetedOnce = false
    private var chatDraft = ""
    private var chatJob: Job? = null
    private var chatRequestId = 0
    private var inputWindow: FloatingChatInputWindow? = null
    private var radialMenu: RadialMenuOverlay? = null
    private var isCollapsed = false
    private var reminderJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        settingsDataStore = SettingsDataStore(this)
        phraseRepository = PhraseRepository(this)
        chatRepository = ChatRepository(
            settings = settingsState,
            batteryLevelProvider = ::readBatteryLevel,
            historyStore = ChatHistoryStore(this),
        )
        serviceScope.launch {
            settingsDataStore.settings.collect { settings ->
                settingsState.value = settings
                applySettings(settings)
            }
        }
        // v1.5.2: restore persisted chat memory for the overlay's AI requests.
        serviceScope.launch(Dispatchers.IO) { chatRepository.restoreHistory() }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, buildNotification())
            }
            foregroundReady = true
        } catch (_: IllegalStateException) {
            stopSelf()
        }

        serviceScope.launch(Dispatchers.IO) {
            phraseRepository.preload()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregroundReady) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!OverlayPermission.isGranted(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_PREVIEW) {
            if (isAdded) {
                intent.getStringExtra(EXTRA_PREVIEW_STATE)
                    ?.let { runCatching { PuppyState.valueOf(it) }.getOrNull() }
                    ?.let(::previewStateInternal)
            }
            return START_STICKY
        }

        when (intent?.action) {
            ACTION_CLEAR_HISTORY -> {
                serviceScope.launch(Dispatchers.IO) { chatRepository.clearHistory() }
                return START_STICKY
            }
            ACTION_TOGGLE_COLLAPSE -> {
                if (isAdded) toggleCollapse()
                return START_STICKY
            }
            ACTION_REMINDER -> {
                triggerAiReminder()
                return START_STICKY
            }
        }

        val requested = intent
            ?.getStringExtra(EXTRA_CHARACTER)
            ?.let { PuppyCharacter.fromStored(it) }

        if (requested != null) {
            lastInteractionMs = SystemClock.uptimeMillis()
            characterRequestVersion++
            if (isAdded) applyCharacter(requested) else addPetWindow(requested)
        } else if (!isAdded) {
            val version = characterRequestVersion
            serviceScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    settingsDataStore.settings.first().selectedCharacter
                }
                if (version != characterRequestVersion) return@launch
                if (!isAdded) addPetWindow(saved) else applyCharacter(saved)
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        chatJob?.cancel()
        chatJob = null
        scheduler?.stop()
        scheduler = null
        reminderJob?.cancel()
        reminderJob = null
        walkJob?.cancel()
        walkJob = null
        deviceStateMonitor?.stop()
        deviceStateMonitor = null
        deviceMonitorStarted = false
        radialMenu?.dismiss()
        radialMenu = null
        inputWindow?.dismiss()
        inputWindow = null
        removeBubbleWindow()
        serviceScope.cancel()

        val view = petView
        if (view != null && isAdded) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
        touchController?.release()
        petVisual?.release()
        touchController = null
        petVisual = null
        petView = null
        windowParams = null
        isAdded = false
        PetOverlayRuntime.markRunning(false)
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun addPetWindow(character: PuppyCharacter) {
        if (isAdded || !OverlayPermission.isGranted(this)) return

        currentCharacter = character
        val settings = settingsState.value
        val scaledDp = (PET_SIZE_DP * settings.petScale).roundToInt().coerceIn(70, 210)
        val sizePx = dp(scaledDp)
        val view = LinePuppyView(
            this,
            character,
            use3DArtwork = settings.use3DArtwork,
        )
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(160)
            alpha = settings.petAlpha
            title = "LinePuppyOverlay"
        }

        view.onStateChanged = { newState ->
            if (newState == PuppyState.WALK) startWalking() else stopWalking()
            if (newState == PuppyState.SIGNATURE) {
                deferredCharacter?.let { next ->
                    deferredCharacter = null
                    switchTo(next, persist = false)
                }
            }
        }

        val controller = PetTouchController(
            context = this,
            params = params,
            callbacks = object : PetTouchController.Callbacks {
                override fun onTap(view: View) = handleTapSequence()

                override fun onLongPress(view: View) = showRadialMenu()

                override fun onDragStart() = handleDragStart(view, params)

                override fun onDragMove() = handleDragMove(view, params)

                override fun onDragEnd() = handleDragEnd(view)
            },
        )
        controller.attach(view)
        touchController = controller

        try {
            windowManager.addView(view, params)
            petView = view
            petVisual = view
            windowParams = params
            isAdded = true
            lastInteractionMs = SystemClock.uptimeMillis()
            PetOverlayRuntime.markRunning(true)
            startScheduler(view)
            startDeviceMonitor()
            scheduleGreeting()
        } catch (_: WindowManager.BadTokenException) {
            view.release()
            stopSelf()
        } catch (_: SecurityException) {
            view.release()
            stopSelf()
        }
    }

    // ---------------------------------------------------------------
    // Tap sequence: single tap = local action; double = chat; 5 taps = dizzy
    // ---------------------------------------------------------------

    /**
     * One explicit tap state machine instead of two counters sharing an array:
     * - second tap within DOUBLE_TAP_GAP_MS -> open chat immediately
     * - 5 taps within 2s -> dizzy
     * - otherwise a delayed single tap shows the local phrase
     */
    private fun handleTapSequence() {
        val view = petVisual ?: return
        if (isCollapsed) {
            toggleCollapse()
            return
        }
        if (view.isSwitching) return
        if (view.currentState == PuppyState.DIZZY) return

        val now = SystemClock.uptimeMillis()
        lastInteractionMs = now
        stopWalking()

        when (tapStateMachine.onTap(now)) {
            TapStateMachine.Event.Dizzy -> {
                // The burst threshold was reached: cancel any pending single
                // tap and play the dizzy reaction.
                pendingSingleTap?.let(mainHandler::removeCallbacks)
                pendingSingleTap = null
                view.playState(PuppyState.DIZZY, 3000L)
                return
            }

            TapStateMachine.Event.Pending -> {
                // Hold the action until the tap stream goes quiet, so that a
                // double tap and an N-tap burst can be told apart.
                pendingSingleTap?.let(mainHandler::removeCallbacks)
                val action = Runnable {
                    pendingSingleTap = null
                    when (tapStateMachine.onSettle(SystemClock.uptimeMillis())) {
                        TapStateMachine.Event.DoubleTap -> openChatInput()
                        TapStateMachine.Event.SingleTap -> {
                            if (!isAdded) return@Runnable
                            view.playTapReaction()
                            showLocalPhrase(PhraseCategory.HEAD_PAT)
                        }

                        else -> Unit
                    }
                }
                pendingSingleTap = action
                mainHandler.postDelayed(action, TAP_SETTLE_MS)
            }

            else -> Unit
        }
    }

    /** Drop any in-flight tap so a pending reaction cannot fire later. */
    private fun cancelPendingTaps() {
        pendingSingleTap?.let(mainHandler::removeCallbacks)
        pendingSingleTap = null
        tapStateMachine.reset()
    }

    // ---------------------------------------------------------------
    // Radial menu and local interactions
    // ---------------------------------------------------------------

    private fun showRadialMenu() {
        val view = petVisual ?: return
        if (view.isSwitching) return
        lastInteractionMs = SystemClock.uptimeMillis()
        cancelPendingTaps()
        stopWalking()
        interruptChat()
        hideBubble(false)
        val params = windowParams ?: return
        val menu = radialMenu ?: RadialMenuOverlay(this, ::handleMenuAction).also {
            radialMenu = it
        }
        menu.show(
            anchorX = params.x + params.width / 2f,
            anchorY = params.y + params.height / 2f,
            character = currentCharacter,
        )
    }

    private fun handleMenuAction(action: RadialMenuOverlay.Action) {
        lastInteractionMs = SystemClock.uptimeMillis()
        stopWalking()
        hideBubble(false)
        val view = petVisual ?: return
        when (action) {
            RadialMenuOverlay.Action.CHAT -> openChatInput()
            RadialMenuOverlay.Action.SWITCH_PARTNER -> switchPartner()
            RadialMenuOverlay.Action.FEED -> {
                interruptChat()
                view.playState(PuppyState.EAT)
                showBubble(feedPhrase(), streaming = false)
            }
            RadialMenuOverlay.Action.PAT -> {
                interruptChat()
                view.playSignature()
                showLocalPhrase(PhraseCategory.HEAD_PAT)
            }
            RadialMenuOverlay.Action.SLEEP -> {
                interruptChat()
                if (view.currentState == PuppyState.SLEEP) {
                    view.playState(PuppyState.IDLE, 0L)
                } else {
                    view.playState(PuppyState.SLEEP, 0L)
                }
            }
            RadialMenuOverlay.Action.COLLAPSE -> toggleCollapse()
        }
    }

    private fun switchPartner() {
        switchTo(currentCharacter.other())
    }

    private fun switchTo(character: PuppyCharacter, persist: Boolean = true) {
        if (character == currentCharacter) return
        if (persist) {
            serviceScope.launch { settingsDataStore.setCharacter(character) }
        }
        val view = petVisual ?: run {
            currentCharacter = character
            return
        }
        if (view.isSwitching) {
            deferredCharacter = character
            return
        }
        interruptChat()
        stopWalking()
        hideBubble(false)
        currentCharacter = character
        view.switchCharacter(character)
        mainHandler.postDelayed({
            if (isAdded && currentCharacter == character && inputWindow?.isShowing != true) {
                showLocalPhrase(PhraseCategory.SWITCH_IN)
            }
        }, 380L)
    }

    private fun feedPhrase(): String = if (currentCharacter == PuppyCharacter.MALTESE) {
        "骨头！本小狗开动啦♡"
    } else {
        "嘿嘿，是骨头！谢谢主人~"
    }

    private fun toastFromService(message: String) {
        runCatching {
            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(intent) }
    }

    // ---------------------------------------------------------------
    // Drag / walking
    // ---------------------------------------------------------------

    private fun handleDragStart(view: View, params: WindowManager.LayoutParams) {
        lastInteractionMs = SystemClock.uptimeMillis()
        cancelPendingTaps()
        stopWalking()
        lastDragX = params.x
        lastDragY = params.y
        petVisual?.clearDrag()
        petVisual?.playState(PuppyState.DRAGGED, 0L)
    }

    private fun handleDragMove(view: View, params: WindowManager.LayoutParams) {
        val dx = params.x - lastDragX
        val dy = params.y - lastDragY
        lastDragX = params.x
        lastDragY = params.y
        petVisual?.setDragVector(dx.toFloat(), dy.toFloat())
        safelyUpdateWindow()
    }

    private fun handleDragEnd(view: View) {
        lastInteractionMs = SystemClock.uptimeMillis()
        petVisual?.clearDrag()
        petVisual?.playState(PuppyState.IDLE, 0L)
        snapToNearestEdge()
    }

    private fun applyCharacter(character: PuppyCharacter) {
        switchTo(character, persist = false)
    }

    private fun applySettings(settings: AppSettings) {
        applyReminderSettings(settings)
        if (!isAdded) return
        val view = petVisual ?: return
        val params = windowParams ?: return

        // Apply the 3D / 2D switch even while collapsed, so expanding the tab
        // later never shows a stale look.
        view.setUse3DArtwork(settings.use3DArtwork)

        // While collapsed, keep the small side-tab size regardless of scale.
        if (isCollapsed) return

        val scaledDp = (PET_SIZE_DP * settings.petScale).roundToInt().coerceIn(70, 210)
        val targetPx = dp(scaledDp)
        var windowChanged = false
        if (params.width != targetPx || params.height != targetPx) {
            params.width = targetPx
            params.height = targetPx
            val screenWidth = resources.displayMetrics.widthPixels
            val screenHeight = resources.displayMetrics.heightPixels
            params.x = params.x.coerceIn(0, (screenWidth - targetPx).coerceAtLeast(0))
            params.y = params.y.coerceIn(0, (screenHeight - targetPx).coerceAtLeast(0))
            windowChanged = true
        }
        if (params.alpha != settings.petAlpha) {
            params.alpha = settings.petAlpha
            windowChanged = true
        }
        if (windowChanged) safelyUpdateWindow()

        if (currentCharacter != settings.selectedCharacter) {
            // switchTo handles an in-flight Poof by queueing the next character.
            switchTo(settings.selectedCharacter, persist = false)
        }
        if (!settings.autonomousWalkEnabled && view.currentState == PuppyState.WALK) {
            stopWalking()
            view.playState(PuppyState.IDLE, 0L)
        }
    }

    // ---------------------------------------------------------------
    // v1.5.2: periodic AI-generated reminder (bubble + system notification)
    // ---------------------------------------------------------------

    private var lastReminderEnabled = false
    private var lastReminderInterval = -1

    private fun applyReminderSettings(settings: AppSettings) {
        // Only reschedule when the reminder config actually changed, so
        // unrelated settings edits don't keep resetting the countdown.
        if (settings.reminderEnabled == lastReminderEnabled &&
            settings.reminderIntervalMinutes == lastReminderInterval
        ) return
        lastReminderEnabled = settings.reminderEnabled
        lastReminderInterval = settings.reminderIntervalMinutes
        reminderJob?.cancel()
        reminderJob = null
        if (!settings.reminderEnabled) return
        val intervalMs = settings.reminderIntervalMinutes.coerceIn(5, 240) * 60_000L
        reminderJob = serviceScope.launch {
            delay(intervalMs)
            while (isActive) {
                triggerAiReminder()
                delay(intervalMs)
            }
        }
    }

    private fun triggerAiReminder() {
        if (!isAdded || isCollapsed) return
        val character = currentCharacter
        serviceScope.launch {
            // Ask the model for one short in-character reminder line; fall back
            // to the bundled phrase library when no key/network is available.
            val line = runCatching { generateAiReminder(character) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: phraseRepository.randomPhrase(character, PhraseCategory.SEDENTARY)
            if (!isAdded || isCollapsed) return@launch
            petVisual?.playState(PuppyState.WAVE, 2400L)
            showBubble(cleanActionTag(line), streaming = false)
            postReminderNotification(cleanActionTag(line))
        }
    }

    /** Single-shot (non-streamed) AI reminder line, no chat history mutation. */
    private suspend fun generateAiReminder(character: PuppyCharacter): String {
        val config = settingsState.value.toApiConfig()
        if (!config.isConfigured) return ""
        val prompt = when (character) {
            PuppyCharacter.MALTESE ->
                "用马尔济斯小狗的口吻，用一句不超过25个汉字的话提醒主人起来活动、喝水或休息。只输出这句话，不要动作标签。"
            PuppyCharacter.GOLDEN_RETRIEVER ->
                "用小金毛小狗的口吻，用一句不超过25个汉字的话提醒主人起来活动、喝水或休息。只输出这句话，不要动作标签。"
        }
        val messages = listOf(
            com.linepuppy.app.data.model.ChatMessage(
                com.linepuppy.app.data.model.ChatRole.SYSTEM,
                prompt,
            ),
            com.linepuppy.app.data.model.ChatMessage(
                com.linepuppy.app.data.model.ChatRole.USER,
                "现在说",
            ),
        )
        val reply = StringBuilder()
        chatRepository.streamOnce(config, messages).collect { text -> reply.append(text) }
        return reply.toString().trim()
    }

    private fun cleanActionTag(text: String): String =
        text.replace(Regex("^\\[[A-Z]+\\]\\s*"), "").trim().ifEmpty { "汪呜！该休息一下啦~" }

    private fun postReminderNotification(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        createReminderChannel()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            REQUEST_REMINDER,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, REMINDER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_puppy)
            .setContentTitle(getString(R.string.reminder_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(REMINDER_NOTIFICATION_ID, notification)
        }
    }

    private fun createReminderChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            REMINDER_CHANNEL_ID,
            getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(R.string.reminder_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    private fun previewStateInternal(state: PuppyState) {
        val view = petVisual ?: return
        lastInteractionMs = SystemClock.uptimeMillis()
        cancelPendingTaps()
        stopWalking()
        interruptChat()
        hideBubble(false)
        when (state) {
            PuppyState.SIGNATURE -> view.playSignature()
            PuppyState.DRAGGED -> view.playState(state, 1500L)
            PuppyState.TALKING -> view.playState(state, 2600L)
            PuppyState.SLEEP -> view.playState(state, 4000L)
            PuppyState.WALK -> view.playState(state, 6000L)
            else -> view.playState(state)
        }
    }

    private fun startWalking() {
        val view = petVisual ?: return
        val params = windowParams ?: return
        walkJob?.cancel()
        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels
        walkDirection = if (params.x + params.width / 2 < screenWidth / 2) 1 else -1
        view.setFacingLeft(walkDirection < 0)
        walkJob = serviceScope.launch {
            // One step per frame at the walk tick rate. The step is scaled up
            // to match: a 16ms tick moved less than a pixel, which cost a
            // WindowManager binder transaction for no visible gain.
            val step = (WALK_STEP_DP * metrics.density).roundToInt()
                .coerceAtLeast(1)
            while (isActive && view.currentState == PuppyState.WALK) {
                val maxX = (metrics.widthPixels - params.width).coerceAtLeast(0)
                if (maxX <= 0) {
                    delay(500L)
                    continue
                }
                var nextX = params.x + walkDirection * step
                if (nextX <= 0) {
                    nextX = 0
                    walkDirection = 1
                    view.setFacingLeft(false)
                } else if (nextX >= maxX) {
                    nextX = maxX
                    walkDirection = -1
                    view.setFacingLeft(true)
                }
                params.x = nextX
                safelyUpdateWindow()
                delay(WALK_FRAME_DELAY_MS)
            }
        }
    }

    private fun stopWalking() {
        walkJob?.cancel()
        walkJob = null
    }

    // ---------------------------------------------------------------
    // Speech bubble
    // ---------------------------------------------------------------

    private fun scheduleGreeting() {
        mainHandler.postDelayed({
            if (isAdded && bubbleView == null && inputWindow?.isShowing != true &&
                chatJob?.isActive != true
            ) {
                if (!hasGreetedOnce) {
                    // The chat is opened by a double tap, and nothing in the
                    // app said so. The very first bubble is the one place
                    // the user is guaranteed to read, so it explains the
                    // gesture instead of a random greeting.
                    hasGreetedOnce = true
                    showBubble(FIRST_GREETING_HINT, streaming = false)
                } else {
                    showLocalPhrase(PhraseCategory.GREETING)
                }
            }
        }, GREETING_DELAY_MS)
    }

    private fun showLocalPhrase(category: PhraseCategory) {
        if (!isAdded) return
        if (inputWindow?.isShowing == true) return
        if (chatJob?.isActive == true) return
        val phrase = phraseRepository.randomPhrase(currentCharacter, category)
        showBubble(phrase, streaming = false)
    }

    private fun showBubble(text: String, streaming: Boolean) {
        val view = ensureBubbleView() ?: return
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        bubbleHideRunnable = null
        bubbleGeneration++
        view.animate().cancel()
        view.alpha = 1f
        if (!bubbleAttached) {
            if (!addBubbleWindow(view)) return
        }
        bubbleVisible = true
        view.showText(text, streaming)
        updateBubblePosition()
    }

    private fun ensureBubbleView(): SpeechBubbleView? {
        bubbleView?.let { return it }
        val view = SpeechBubbleView(this)
        view.onBubbleClick = {
            interruptChat()
            // Tapping the bubble used to only dismiss it. When the reply was
            // an error ("you have not configured the API yet") the user was
            // left with no way to reach the settings page, so the bubble now
            // opens the app instead of vanishing silently.
            hideBubble(true)
            openSettings()
        }
        view.onContentSizeChanged = { updateBubblePosition() }
        view.onStreamingComplete = {
            scheduleBubbleHide()
        }
        bubbleView = view
        return view
    }

    private fun addBubbleWindow(view: SpeechBubbleView): Boolean {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            title = "LinePuppyBubble"
        }
        return try {
            windowManager.addView(view, params)
            bubbleParams = params
            bubbleAttached = true
            bubbleVisible = true
            true
        } catch (_: WindowManager.BadTokenException) {
            view.release()
            bubbleView = null
            false
        } catch (_: SecurityException) {
            view.release()
            bubbleView = null
            false
        }
    }

    /**
     * Reposition the bubble, coalesced to at most one update per frame.
     *
     * Repositioning means a full measure of the bubble view (text layout
     * included) plus a WindowManager transaction. During streaming that used
     * to happen up to 88 times per second -- the 26ms typewriter tick *and*
     * every SSE delta each triggered it -- which made the bubble jitter and
     * the whole UI stutter. Now the requests collapse into one per frame.
     */
    private fun updateBubblePosition() {
        if (bubblePositionScheduled) return
        bubblePositionScheduled = true
        mainHandler.postDelayed({
            bubblePositionScheduled = false
            applyBubblePosition()
        }, BUBBLE_POSITION_THROTTLE_MS)
    }

    private fun applyBubblePosition() {
        if (!bubbleVisible) return
        val bubble = bubbleView ?: return
        val params = bubbleParams ?: return
        val petParams = windowParams ?: return

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val statusBar = statusBarHeightPx()
        val navBar = navigationBarHeightPx()
        val maxWidth = min(dp(BUBBLE_MAX_WIDTH_DP), screenWidth - dp(24))
        bubble.measureBubble(maxWidth)
        var bubbleWidth = bubble.bubbleWidth()
        if (bubbleWidth <= 0) bubbleWidth = dp(120)
        val bubbleHeight = bubble.measuredHeight.coerceAtLeast(dp(44))

        // Design-space head top is 34/140 and body bottom is 126/140; derive
        // them from the current window size so the bubble follows the scale
        // slider instead of using fixed 140dp offsets.
        val aboveY = petParams.y + petParams.width * 0.24f - bubbleHeight
        val belowY = petParams.y + petParams.width * 0.91f
        val showAbove = aboveY >= statusBar + dp(8)

        bubble.setTailAtTop(!showAbove)
        var y = if (showAbove) aboveY else belowY
        val minY = (statusBar + dp(8)).toFloat()
        val maxY = max(minY, (screenHeight - navBar - bubbleHeight - dp(8)).toFloat())
        y = y.coerceIn(minY, maxY)

        val minX = dp(12).toFloat()
        val maxX = max(minX, (screenWidth - bubbleWidth - dp(12)).toFloat())
        val petCenterX = petParams.x + petParams.width / 2f
        val x = (petCenterX - bubbleWidth / 2f).coerceIn(minX, maxX)
        bubble.setTailCenterX(petCenterX - x)

        params.x = x.roundToInt()
        params.y = y.roundToInt()
        params.width = WindowManager.LayoutParams.WRAP_CONTENT
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        runCatching { windowManager.updateViewLayout(bubble, params) }
    }

    private fun scheduleBubbleHide() {
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            petVisual?.stopTalking()
            hideBubble(true)
        }
        bubbleHideRunnable = runnable
        mainHandler.postDelayed(runnable, BUBBLE_HOLD_MS)
    }

    private fun hideBubble(animate: Boolean) {
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        bubbleHideRunnable = null
        if (!bubbleVisible) return
        bubbleVisible = false
        petVisual?.stopTalking()
        val view = bubbleView ?: return
        val token = ++bubbleGeneration
        if (animate) {
            view.animate()
                .alpha(0f)
                .setDuration(BUBBLE_FADE_MS)
                .withEndAction {
                    if (token == bubbleGeneration) removeBubbleWindow()
                }
                .start()
        } else {
            removeBubbleWindow()
        }
    }

    private fun removeBubbleWindow() {
        bubbleVisible = false
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        bubbleHideRunnable = null
        val view = bubbleView ?: return
        view.animate().cancel()
        runCatching { windowManager.removeViewImmediate(view) }
        view.release()
        bubbleView = null
        bubbleParams = null
        bubbleAttached = false
    }

    // ---------------------------------------------------------------
    // Chat input + SSE
    // ---------------------------------------------------------------

    private fun openChatInput() {
        if (inputWindow?.isShowing == true) return
        cancelPendingTaps()
        radialMenu?.dismiss()
        hideBubble(false)
        stopWalking()
        interruptChat()
        val window = FloatingChatInputWindow(
            context = this,
            character = currentCharacter,
            onSend = { text -> sendChat(text) },
            onDismiss = { inputWindow = null },
            initialText = chatDraft,
        )
        inputWindow = window
        window.show()
    }

    private fun sendChat(text: String) {
        val view = petVisual ?: return
        val character = currentCharacter
        val clean = text.trim()
        if (clean.isEmpty()) return

        // Keep the message as a draft. If the request fails, the input window
        // is gone by then, so without this the user would have to retype
        // everything from scratch.
        chatDraft = clean

        interruptChat()
        chatRequestId++
        val requestId = chatRequestId
        stopWalking()
        view.startTalking()
        showBubble("…", streaming = true)

        val fullText = StringBuilder()
        chatJob = serviceScope.launch {
            try {
                chatRepository.send(clean, character).collect { event ->
                    if (requestId != chatRequestId) return@collect
                    when (event) {
                        is ChatStreamEvent.Tag -> view.playState(event.state)
                        is ChatStreamEvent.Delta -> {
                            fullText.append(event.text)
                            bubbleView?.showText(fullText.toString(), true)
                            updateBubblePosition()
                        }
                        is ChatStreamEvent.Done -> {
                            // The round succeeded, so the draft is no longer
                            // needed.
                            chatDraft = ""
                            bubbleView?.finishStreaming()
                        }
                        is ChatStreamEvent.Error -> {
                            val message = event.message ?: chatRepository.friendlyError(
                                character = character,
                                kind = event.kind,
                                detail = event.detail,
                            )
                            bubbleView?.showText(message, isStreaming = false)
                            updateBubblePosition()
                            view.playState(PuppyState.HAPPY, 2200L)
                        }
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Throwable) {
                if (requestId == chatRequestId) {
                    val message = chatRepository.friendlyError(
                        character = character,
                        kind = ChatErrorKind.NETWORK,
                    )
                    bubbleView?.showText(message, isStreaming = false)
                    updateBubblePosition()
                    view.playState(PuppyState.HAPPY, 2200L)
                }
            } finally {
                if (requestId == chatRequestId) {
                    bubbleView?.finishStreaming()
                }
            }
        }
    }

    private fun interruptChat() {
        chatJob?.cancel()
        chatJob = null
        chatRequestId++
        petVisual?.stopTalking()
    }

    // ---------------------------------------------------------------
    // Scheduler / device state
    // ---------------------------------------------------------------

    private fun startScheduler(view: LinePuppyView) {
        scheduler?.stop()
        val newScheduler = AutonomousBehaviorScheduler(
            scope = serviceScope,
            isUserIdle = {
                SystemClock.uptimeMillis() - lastInteractionMs >= IDLE_THRESHOLD_MS
            },
            canAutoChange = {
                view.currentState != PuppyState.DRAGGED &&
                    view.currentState != PuppyState.TALKING &&
                    !view.isSwitching &&
                    chatJob?.isActive != true
            },
            onStateSelected = { state ->
                if (!view.isSwitching && chatJob?.isActive != true) {
                    val chosen = if (
                        state == PuppyState.WALK &&
                        !settingsState.value.autonomousWalkEnabled
                    ) {
                        PuppyState.IDLE
                    } else {
                        state
                    }
                    view.playState(chosen)
                }
            },
            batteryLevelProvider = ::readBatteryLevel,
        )
        newScheduler.onAutonomousBubbleEvent = { event ->
            if (event == AutonomousBehaviorScheduler.EVENT_LOW_BATTERY) {
                handleLowBattery()
            }
        }
        newScheduler.start()
        scheduler = newScheduler
    }

    private fun startDeviceMonitor() {
        if (deviceMonitorStarted) return
        deviceMonitorStarted = true
        val monitor = DeviceStateMonitor(
            context = this,
            scope = serviceScope,
            onLowBattery = ::handleLowBattery,
            onSedentaryReminder = ::handleSedentary,
        )
        monitor.start()
        deviceStateMonitor = monitor
    }

    private fun handleLowBattery() {
        if (!isAdded) return
        if (inputWindow?.isShowing == true) return
        if (chatJob?.isActive == true) return
        val now = SystemClock.uptimeMillis()
        // DeviceStateMonitor and the autonomous scheduler can both notice the
        // same battery episode; keep one bubble per five minutes.
        if (now - lastLowBatteryReminderMs < LOW_BATTERY_REMINDER_GAP_MS) return
        lastLowBatteryReminderMs = now
        showLocalPhrase(PhraseCategory.LOW_BATTERY)
    }

    private fun handleSedentary() {
        if (!isAdded) return
        if (inputWindow?.isShowing == true) return
        if (chatJob?.isActive == true) return
        showLocalPhrase(PhraseCategory.SEDENTARY)
    }

    private fun readBatteryLevel(): Int {
        val manager = getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (level in 0..100) level else 100
    }

    // ---------------------------------------------------------------
    // Window helpers / notification
    // ---------------------------------------------------------------

    private fun snapToNearestEdge() {
        val params = windowParams ?: return
        params.x = OverlayGeometry.snapXToNearestEdge(
            windowX = params.x,
            petWidth = params.width,
            screenWidth = resources.displayMetrics.widthPixels,
        )
        safelyUpdateWindow()
    }

    // ---------------------------------------------------------------
    // v1.5.2: collapse the pet into a small side tab, like a mini window.
    // ---------------------------------------------------------------

    private fun toggleCollapse() {
        val params = windowParams ?: return
        val view = petVisual ?: return
        isCollapsed = !isCollapsed
        cancelPendingTaps()
        hideBubble(false)
        stopWalking()
        val density = resources.displayMetrics.density
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        if (isCollapsed) {
            collapsedSizePx = (COLLAPSED_SIZE_DP * density).roundToInt()
            collapsedX = params.x
            collapsedY = params.y
            // Decide the side from the *current* size, before the window is
            // shrunk to the tab size. Using the already-shrunk width would
            // shift the decision boundary and make the pet jump to the
            // opposite edge.
            val onLeft = params.x + params.width / 2 < screenWidth / 2
            params.width = collapsedSizePx
            params.height = collapsedSizePx
            // Park it flush against the nearest vertical edge, mid-screen.
            params.x = if (onLeft) 0 else (screenWidth - collapsedSizePx).coerceAtLeast(0)
            params.y = (screenHeight / 2 - collapsedSizePx / 2).coerceAtLeast(0)
        } else {
            val settings = settingsState.value
            val restored = (PET_SIZE_DP * settings.petScale).roundToInt().coerceIn(70, 210)
            val targetPx = (restored * density).roundToInt()
            params.width = targetPx
            params.height = targetPx
            params.x = collapsedX.coerceIn(0, (screenWidth - targetPx).coerceAtLeast(0))
            params.y = collapsedY.coerceIn(0, (screenHeight - targetPx).coerceAtLeast(0))
        }
        view.setCollapsed(isCollapsed)
        view.playState(PuppyState.IDLE, 0L)
        safelyUpdateWindow()
        toastFromService(if (isCollapsed) "已收起到侧边，轻触展开" else "已展开")
    }

    private var collapsedSizePx = 0
    private var collapsedX = 0
    private var collapsedY = 0

    private fun safelyUpdateWindow() {
        val view = petView ?: return
        val params = windowParams ?: return
        if (!isAdded) return
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // View was removed while an input event was in flight.
        } catch (_: WindowManager.BadTokenException) {
            // The overlay permission was revoked (or the window was destroyed)
            // while an input event or a settings update was in flight.
            // BadTokenException extends RuntimeException, so without this branch
            // it would escape into the service scope and kill the app.
            Log.w(TAG, "overlay token revoked, stopping overlay service")
            stopSelf()
            return
        }
        if (bubbleVisible) updateBubblePosition()
    }

    private fun statusBarHeightPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun navigationBarHeightPx(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(48)
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, PetOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_puppy)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.stop_pet), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.overlay_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.overlay_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "PetOverlayService"
        private const val NOTIFICATION_CHANNEL_ID = "line_puppy_overlay"
        private const val NOTIFICATION_ID = 17001
        private const val REQUEST_STOP = 17002
        private const val ACTION_STOP = "com.linepuppy.app.action.STOP_OVERLAY"
        private const val ACTION_SET_CHARACTER = "com.linepuppy.app.action.SET_CHARACTER"
        private const val ACTION_PREVIEW = "com.linepuppy.app.action.PREVIEW_STATE"
        private const val ACTION_CLEAR_HISTORY = "com.linepuppy.app.action.CLEAR_HISTORY"
        private const val ACTION_TOGGLE_COLLAPSE = "com.linepuppy.app.action.TOGGLE_COLLAPSE"
        private const val ACTION_REMINDER = "com.linepuppy.app.action.REMINDER"
        private const val EXTRA_CHARACTER = "extra_character"
        private const val EXTRA_PREVIEW_STATE = "extra_preview_state"
        private const val PET_SIZE_DP = 140
        private const val COLLAPSED_SIZE_DP = 64
        private const val REMINDER_CHANNEL_ID = "line_puppy_reminder"
        private const val REMINDER_NOTIFICATION_ID = 17003
        private const val REQUEST_REMINDER = 17004
        private const val FRAME_DELAY_MS = 16L
        private const val WALK_FRAME_DELAY_MS = 50L
        private const val WALK_STEP_DP = 1.2f
        private const val TAP_SETTLE_MS = 260L
        private const val IDLE_THRESHOLD_MS = 30_000L
        private const val BUBBLE_MAX_WIDTH_DP = 210
        private const val BUBBLE_POSITION_THROTTLE_MS = 16L
        private const val BUBBLE_HOLD_MS = 5000L
        private const val BUBBLE_FADE_MS = 180L
        private const val GREETING_DELAY_MS = 1200L
        private const val FIRST_GREETING_HINT = "双击我，和我说说话～"
        private const val LOW_BATTERY_REMINDER_GAP_MS = 5L * 60L * 1000L

        fun start(context: Context, character: PuppyCharacter) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context).putExtra(EXTRA_CHARACTER, character.name),
            )
        }

        fun updateCharacter(context: Context, character: PuppyCharacter) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context)
                    .setAction(ACTION_SET_CHARACTER)
                    .putExtra(EXTRA_CHARACTER, character.name),
            )
        }

        fun previewState(context: Context, state: PuppyState) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context)
                    .setAction(ACTION_PREVIEW)
                    .putExtra(EXTRA_PREVIEW_STATE, state.name),
            )
        }

        fun clearChatHistory(context: Context) {
            if (!OverlayPermission.isGranted(context)) return
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    buildIntent(context).setAction(ACTION_CLEAR_HISTORY),
                )
            }
        }

        fun toggleCollapse(context: Context) {
            if (!OverlayPermission.isGranted(context)) return
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    buildIntent(context).setAction(ACTION_TOGGLE_COLLAPSE),
                )
            }
        }

        fun triggerReminderNow(context: Context) {
            if (!OverlayPermission.isGranted(context)) return
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    buildIntent(context).setAction(ACTION_REMINDER),
                )
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PetOverlayService::class.java))
        }

        private fun buildIntent(context: Context): Intent =
            Intent(context, PetOverlayService::class.java)
    }
}
