package com.linepuppy.app.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linepuppy.app.data.AppSettings
import com.linepuppy.app.data.ChatHistoryStore
import com.linepuppy.app.data.SettingsDataStore
import com.linepuppy.app.data.model.ChatMessage
import com.linepuppy.app.data.network.ChatErrorKind
import com.linepuppy.app.data.network.ChatStreamEvent
import com.linepuppy.app.data.repository.ChatRepository
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.OverlayPermission
import com.linepuppy.app.overlay.PetOverlayRuntime
import com.linepuppy.app.service.PetOverlayService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class PermissionUiState(
    val overlayGranted: Boolean,
    val notificationsGranted: Boolean,
)

sealed interface StartPetResult {
    data object Started : StartPetResult
    data object NeedsOverlayPermission : StartPetResult
    data class Failed(val reason: String) : StartPetResult
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(
        val firstTokenMs: Long,
        val totalMs: Long,
        val reply: String,
    ) : ConnectionTestState
    data class Failure(
        val message: String,
        val technical: String? = null,
    ) : ConnectionTestState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val settingsDataStore = SettingsDataStore(appContext)
    private val chatHistoryStore = ChatHistoryStore(appContext)

    private val _permissionState = MutableStateFlow(readPermissions())
    val permissionState: StateFlow<PermissionUiState> = _permissionState.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsDataStore.settings
        .onEach { _settingsLoaded.value = true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AppSettings(),
        )

    val isPetRunning: StateFlow<Boolean> = PetOverlayRuntime.isRunning

    // v1.5.2: persisted chat records for the settings screen.
    val chatHistory: StateFlow<List<ChatMessage>> = chatHistoryStore.history.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList(),
    )

    private val _connectionTest = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    val connectionTest: StateFlow<ConnectionTestState> = _connectionTest.asStateFlow()

    /**
     * True once the persisted settings have actually been read. Before that
     * [settings] only holds the built-in defaults.
     */
    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

    fun refreshPermissions() {
        _permissionState.value = readPermissions()
    }

    fun selectCharacter(character: PuppyCharacter) {
        if (settings.value.selectedCharacter == character) return
        viewModelScope.launch {
            settingsDataStore.setCharacter(character)
            if (isPetRunning.value) {
                runCatching { PetOverlayService.updateCharacter(appContext, character) }
            }
        }
    }

    fun setPetScale(scale: Float) {
        viewModelScope.launch { settingsDataStore.setPetScale(scale) }
    }

    fun setPetAlpha(alpha: Float) {
        viewModelScope.launch { settingsDataStore.setPetAlpha(alpha) }
    }

    fun setAutonomousWalk(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setAutonomousWalkEnabled(enabled) }
    }

    // The overlay service observes DataStore, so the 3D / 2D switch reaches
    // the running pet without explicit IPC (same as memory / reminder).
    fun setUse3DArtwork(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setUse3DArtwork(enabled) }
    }

    // Settings flow in the service observes DataStore, so memory / reminder
    // changes take effect on the running pet without explicit IPC.
    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setMemoryEnabled(enabled) }
    }

    fun setReminderEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setReminderEnabled(enabled) }
    }

    fun setReminderInterval(minutes: Int) {
        viewModelScope.launch { settingsDataStore.setReminderInterval(minutes) }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            chatHistoryStore.clear()
            runCatching { PetOverlayService.clearChatHistory(appContext) }
        }
    }

    fun triggerReminderNow() {
        runCatching { PetOverlayService.triggerReminderNow(appContext) }
    }

    fun toggleCollapse(): Boolean {
        if (!isPetRunning.value) return false
        runCatching { PetOverlayService.toggleCollapse(appContext) }
        return true
    }

    fun saveApiSettings(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        maltesePrompt: String,
        goldenPrompt: String,
    ) {
        viewModelScope.launch {
            settingsDataStore.saveApiSettings(
                baseUrl = baseUrl,
                apiKey = apiKey,
                modelName = modelName,
                malteseSystemPrompt = maltesePrompt,
                goldenRetrieverSystemPrompt = goldenPrompt,
            )
        }
    }

    fun testConnection(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        maltesePrompt: String,
        goldenPrompt: String,
    ) {
        if (_connectionTest.value == ConnectionTestState.Testing) return
        val testSettings = settings.value.copy(
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            modelName = modelName.trim(),
            malteseSystemPrompt = maltesePrompt,
            goldenRetrieverSystemPrompt = goldenPrompt,
        )
        val character = testSettings.selectedCharacter
        _connectionTest.value = ConnectionTestState.Testing

        viewModelScope.launch {
            val repository = ChatRepository(
                settings = MutableStateFlow(testSettings),
                batteryLevelProvider = ::readBatteryLevel,
                timeProvider = {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                },
            )
            val start = SystemClock.elapsedRealtime()
            var firstTokenMs = 0L
            val reply = StringBuilder()
            var failure: String? = null
            var technical: String? = null
            var success = false

            try {
                withTimeout(TEST_TIMEOUT_MS) {
                    repository.send("在吗？用一句话回应我。", character).collect { event ->
                        when (event) {
                            is ChatStreamEvent.Tag -> Unit
                            is ChatStreamEvent.Delta -> {
                                if (firstTokenMs == 0L) {
                                    firstTokenMs = SystemClock.elapsedRealtime() - start
                                }
                                reply.append(event.text)
                            }
                            is ChatStreamEvent.Done -> success = true
                            is ChatStreamEvent.Error -> {
                                failure = event.message ?: repository.friendlyError(
                                    character,
                                    event.kind,
                                )
                                technical = event.detail.takeIf { it.isNotBlank() }
                                    ?: event.kind.name
                            }
                        }
                    }
                }
            } catch (exception: TimeoutCancellationException) {
                failure = "连接超时啦，主人检查一下网络或 Base URL。"
                technical = "TIMEOUT after ${TEST_TIMEOUT_MS}ms"
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Throwable) {
                failure = repository.friendlyError(character, ChatErrorKind.NETWORK)
                technical = "${exception.javaClass.simpleName}: ${exception.message.orEmpty()}"
            }

            val total = SystemClock.elapsedRealtime() - start
            _connectionTest.value = when {
                failure != null -> ConnectionTestState.Failure(
                    message = failure!!,
                    technical = technical,
                )
                success && reply.isNotBlank() -> ConnectionTestState.Success(
                    firstTokenMs = if (firstTokenMs > 0L) firstTokenMs else total,
                    totalMs = total,
                    reply = reply.toString(),
                )
                else -> ConnectionTestState.Failure(
                    message = repository.friendlyError(
                        character,
                        ChatErrorKind.EMPTY_RESPONSE,
                    ),
                    technical = "EMPTY_RESPONSE",
                )
            }
        }
    }

    fun previewState(state: PuppyState): Boolean {
        if (!isPetRunning.value) return false
        PetOverlayService.previewState(appContext, state)
        return true
    }

    fun resetConnectionTest() {
        _connectionTest.value = ConnectionTestState.Idle
    }

    fun startPet(): StartPetResult {
        if (!OverlayPermission.isGranted(appContext)) {
            refreshPermissions()
            return StartPetResult.NeedsOverlayPermission
        }
        // `settings` is seeded with the default character and only picks up
        // the persisted one after the DataStore read completes. Starting the
        // pet before that happened launched the wrong character, which is a
        // "my setting did not apply" bug that is very hard to reproduce.
        val selected = settings.value.selectedCharacter
        if (!settingsLoaded.value) {
            return StartPetResult.Failed("设置还在加载，请稍候再试一次。")
        }
        return try {
            PetOverlayService.start(appContext, selected)
            StartPetResult.Started
        } catch (exception: SecurityException) {
            StartPetResult.Failed("系统拒绝了悬浮窗服务：${exception.message.orEmpty()}")
        } catch (exception: IllegalStateException) {
            StartPetResult.Failed("当前无法启动前台服务，请回到应用后重试。")
        }
    }

    fun stopPet() {
        PetOverlayService.stop(appContext)
    }

    private fun readBatteryLevel(): Int {
        val manager = appContext.getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (level in 0..100) level else 100
    }

    private fun readPermissions(): PermissionUiState = PermissionUiState(
        overlayGranted = OverlayPermission.isGranted(appContext),
        notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED,
    )

    private companion object {
        const val TEST_TIMEOUT_MS = 30_000L
    }
}
