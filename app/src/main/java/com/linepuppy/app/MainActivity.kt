package com.linepuppy.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linepuppy.app.data.AppSettings
import com.linepuppy.app.data.model.DEFAULT_GOLDEN_PROMPT
import com.linepuppy.app.data.model.DEFAULT_MALTESE_PROMPT
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.OverlayPermission
import com.linepuppy.app.ui.ConnectionTestState
import com.linepuppy.app.ui.MainViewModel
import com.linepuppy.app.ui.PermissionUiState
import com.linepuppy.app.ui.StartPetResult
import com.linepuppy.app.ui.overlay.LinePuppyView
import com.linepuppy.app.ui.overlay.PuppyArtworkCache
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshPermissions()
    }

    private val overlaySettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Decode the character artwork off the main thread so the first
        // preview card does not pay for it while the screen is opening.
        PuppyArtworkCache.preloadAsync(applicationContext)
        setContent {
            LinePuppyTheme {
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val permissions by viewModel.permissionState.collectAsStateWithLifecycle()
                val isRunning by viewModel.isPetRunning.collectAsStateWithLifecycle()
                val testState by viewModel.connectionTest.collectAsStateWithLifecycle()
                val chatHistory by viewModel.chatHistory.collectAsStateWithLifecycle()
                MainPanel(
                    settings = settings,
                    permissions = permissions,
                    isRunning = isRunning,
                    testState = testState,
                    onSelectCharacter = viewModel::selectCharacter,
                    onScale = viewModel::setPetScale,
                    onAlpha = viewModel::setPetAlpha,
                    onAutonomousWalk = viewModel::setAutonomousWalk,
                    onUse3DArtwork = viewModel::setUse3DArtwork,
                    chatHistory = chatHistory,
                    onMemoryEnabled = viewModel::setMemoryEnabled,
                    onReminderEnabled = viewModel::setReminderEnabled,
                    onReminderInterval = viewModel::setReminderInterval,
                    onTestReminder = {
                        if (!viewModel.isPetRunning.value) {
                            toast("请先开启桌宠")
                        } else {
                            viewModel.triggerReminderNow()
                            toast("提醒已发出")
                        }
                    },
                    onToggleCollapse = {
                        if (viewModel.toggleCollapse()) {
                            Unit
                        } else {
                            toast("请先开启桌宠")
                        }
                    },
                    onClearHistory = viewModel::clearChatHistory,
                    onPreview = { state ->
                        if (!viewModel.previewState(state)) {
                            toast("请先开启桌宠，再预览动作")
                        }
                    },
                    onSaveApi = { baseUrl, key, model, maltese, golden ->
                        viewModel.saveApiSettings(baseUrl, key, model, maltese, golden)
                        toast("API 配置已保存")
                    },
                    onTestApi = viewModel::testConnection,
                    onRequestOverlay = {
                        overlaySettingsLauncher.launch(OverlayPermission.settingsIntent(this))
                    },
                    onRequestNotification = ::requestNotificationPermission,
                    onPrimaryAction = {
                        when {
                            !permissions.overlayGranted -> {
                                overlaySettingsLauncher.launch(
                                    OverlayPermission.settingsIntent(this),
                                )
                            }
                            isRunning -> viewModel.stopPet()
                            else -> when (val result = viewModel.startPet()) {
                                StartPetResult.Started -> Unit
                                StartPetResult.NeedsOverlayPermission -> {
                                    overlaySettingsLauncher.launch(
                                        OverlayPermission.settingsIntent(this),
                                    )
                                }
                                is StartPetResult.Failed -> toast(result.reason)
                            }
                        }
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainPanel(
    settings: AppSettings,
    permissions: PermissionUiState,
    isRunning: Boolean,
    testState: ConnectionTestState,
    onSelectCharacter: (PuppyCharacter) -> Unit,
    onScale: (Float) -> Unit,
    onAlpha: (Float) -> Unit,
    onAutonomousWalk: (Boolean) -> Unit,
    onUse3DArtwork: (Boolean) -> Unit,
    chatHistory: List<com.linepuppy.app.data.model.ChatMessage>,
    onMemoryEnabled: (Boolean) -> Unit,
    onReminderEnabled: (Boolean) -> Unit,
    onReminderInterval: (Int) -> Unit,
    onTestReminder: () -> Unit,
    onToggleCollapse: () -> Unit,
    onClearHistory: () -> Unit,
    onPreview: (PuppyState) -> Unit,
    onSaveApi: (String, String, String, String, String) -> Unit,
    onTestApi: (String, String, String, String, String) -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotification: () -> Unit,
    onPrimaryAction: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var modelName by remember(settings.modelName) { mutableStateOf(settings.modelName) }
    var maltesePrompt by remember(settings.malteseSystemPrompt) {
        mutableStateOf(settings.malteseSystemPrompt)
    }
    var goldenPrompt by remember(settings.goldenRetrieverSystemPrompt) {
        mutableStateOf(settings.goldenRetrieverSystemPrompt)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("线条小狗") }) },
        bottomBar = {
            PetActionBar(
                character = settings.selectedCharacter,
                overlayGranted = permissions.overlayGranted,
                isRunning = isRunning,
                onClick = onPrimaryAction,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            RuntimeHeader(
                settings = settings,
                permissions = permissions,
                isRunning = isRunning,
                onToggle = onPrimaryAction,
            )
            TabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("桌宠") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("API 配置") },
                )
                Tab(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    text = { Text("关于") },
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                when (tab) {
                    0 -> PetTab(
                        settings = settings,
                        permissions = permissions,
                        isRunning = isRunning,
                        onSelectCharacter = onSelectCharacter,
                        onScale = onScale,
                        onAlpha = onAlpha,
                        onAutonomousWalk = onAutonomousWalk,
                        onUse3DArtwork = onUse3DArtwork,
                        chatHistory = chatHistory,
                        onMemoryEnabled = onMemoryEnabled,
                        onReminderEnabled = onReminderEnabled,
                        onReminderInterval = onReminderInterval,
                        onTestReminder = onTestReminder,
                        onToggleCollapse = onToggleCollapse,
                        onClearHistory = onClearHistory,
                        onPreview = onPreview,
                        onRequestOverlay = onRequestOverlay,
                        onRequestNotification = onRequestNotification,
                        onOpenApi = { tab = 1 },
                    )
                    1 -> ApiTab(
                        baseUrl = baseUrl,
                        apiKey = apiKey,
                        modelName = modelName,
                        maltesePrompt = maltesePrompt,
                        goldenPrompt = goldenPrompt,
                        testState = testState,
                        onBaseUrlChange = { baseUrl = it },
                        onApiKeyChange = { apiKey = it },
                        onModelChange = { modelName = it },
                        onMaltesePromptChange = { maltesePrompt = it },
                        onGoldenPromptChange = { goldenPrompt = it },
                        onResetPrompts = {
                            maltesePrompt = DEFAULT_MALTESE_PROMPT
                            goldenPrompt = DEFAULT_GOLDEN_PROMPT
                        },
                        onSave = {
                            onSaveApi(
                                baseUrl,
                                apiKey,
                                modelName,
                                maltesePrompt,
                                goldenPrompt,
                            )
                        },
                        onTest = {
                            onTestApi(
                                baseUrl,
                                apiKey,
                                modelName,
                                maltesePrompt,
                                goldenPrompt,
                            )
                        },
                    )

                    2 -> AboutTab(use3DArtwork = settings.use3DArtwork)
                }
            }
        }
    }
}

@Composable
private fun RuntimeHeader(
    settings: AppSettings,
    permissions: PermissionUiState,
    isRunning: Boolean,
    onToggle: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF6E9)),
        shape = RoundedCornerShape(22.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isRunning) Color(0xFF43A047) else Color(0xFFBDBDBD)),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isRunning) "桌宠正在陪伴你" else "桌宠已收起",
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "当前出战：${characterLabel(settings.selectedCharacter)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                StatusChip(
                    text = if (permissions.overlayGranted) "悬浮窗✓" else "悬浮窗缺失",
                    good = permissions.overlayGranted,
                )
                Spacer(Modifier.height(4.dp))
                StatusChip(
                    text = if (permissions.notificationsGranted) "通知✓" else "通知未开",
                    good = permissions.notificationsGranted,
                )
                Spacer(Modifier.height(5.dp))
                Switch(
                    checked = isRunning,
                    onCheckedChange = { onToggle() },
                    enabled = permissions.overlayGranted,
                )
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, good: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (good) Color(0xFFE5F5E8) else Color(0xFFFFE6E6),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (good) Color(0xFF2E7D32) else Color(0xFFC62828),
        )
    }
}

@Composable
private fun PetActionBar(
    character: PuppyCharacter,
    overlayGranted: Boolean,
    isRunning: Boolean,
    onClick: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            if (!overlayGranted) {
                Text(
                    text = "先完成“显示在其他应用上层”授权，才能召唤桌宠。",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
            }
            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                onClick = onClick,
            ) {
                Text(
                    text = when {
                        !overlayGranted -> "前往授权悬浮窗"
                        // "收起" is also used for the edge-tab mode below, so
                        // the stop button says what it actually does.
                        isRunning -> "停止桌宠"
                        else -> "开启桌宠 · ${characterLabel(character)}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun PetTab(
    settings: AppSettings,
    permissions: PermissionUiState,
    isRunning: Boolean,
    onSelectCharacter: (PuppyCharacter) -> Unit,
    onScale: (Float) -> Unit,
    onAlpha: (Float) -> Unit,
    onAutonomousWalk: (Boolean) -> Unit,
    onUse3DArtwork: (Boolean) -> Unit,
    chatHistory: List<com.linepuppy.app.data.model.ChatMessage>,
    onMemoryEnabled: (Boolean) -> Unit,
    onReminderEnabled: (Boolean) -> Unit,
    onReminderInterval: (Int) -> Unit,
    onTestReminder: () -> Unit,
    onToggleCollapse: () -> Unit,
    onClearHistory: () -> Unit,
    onPreview: (PuppyState) -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotification: () -> Unit,
    onOpenApi: () -> Unit,
) {
    var scaleValue by remember(settings.petScale) {
        mutableFloatStateOf(settings.petScale)
    }
    var alphaValue by remember(settings.petAlpha) {
        mutableFloatStateOf(settings.petAlpha)
    }
    var intervalValue by remember(settings.reminderIntervalMinutes) {
        mutableFloatStateOf(settings.reminderIntervalMinutes.toFloat())
    }
    var showAllHistory by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // The chat entry point is a double tap on the pet, and nothing in the
        // app used to say so. Users configured everything and then had no
        // idea which gesture opens the chat.
        SectionTitle("怎么玩")
        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("桌面上的小狗支持这些操作：", style = MaterialTheme.typography.bodyMedium)
                GestureHint("单击", "小狗卖个萌")
                GestureHint("双击", "打开聊天框，和它说话")
                GestureHint("长按", "呼出环形菜单：聊天 / 换伙伴 / 喂食 / 摸摸头 / 睡觉")
                GestureHint("拖动", "换位置，松手后吸到屏幕边缘")
                GestureHint("快速连点 5 下", "小狗会晕乎乎")
                Text(
                    "提示：双击要快一点，两次点击间隔在 0.6 秒内才算双击。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SectionTitle("双角色舞台")
        PuppyCharacter.entries
            .sortedBy { if (it == settings.selectedCharacter) 0 else 1 }
            .forEach { character ->
                CharacterStageCard(
                    character = character,
                    selected = character == settings.selectedCharacter,
                    use3DArtwork = settings.use3DArtwork,
                    onSelect = { onSelectCharacter(character) },
                )
            }

        SectionTitle("外观与行为")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SliderRow(
                    title = "桌宠大小",
                    valueText = "${(scaleValue * 100).roundToInt()}%",
                ) {
                    Slider(
                        value = scaleValue,
                        onValueChange = {
                            scaleValue = it
                            onScale(it)
                        },
                        valueRange = 0.5f..1.5f,
                        steps = 19,
                    )
                }
                SliderRow(
                    title = "透明度",
                    valueText = "${(alphaValue * 100).roundToInt()}%",
                ) {
                    Slider(
                        value = alphaValue,
                        onValueChange = {
                            alphaValue = it
                            onAlpha(it)
                        },
                        valueRange = 0.3f..1.0f,
                        steps = 13,
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自主漫步", fontWeight = FontWeight.SemiBold)
                        Text(
                            "空闲 30 秒后，小狗会自己在桌面走走",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.autonomousWalkEnabled,
                        onCheckedChange = onAutonomousWalk,
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("使用 3D 小狗", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Unreal 渲染的 13 态 3D 动画，关闭后换回 2D 原画",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.use3DArtwork,
                        onCheckedChange = onUse3DArtwork,
                    )
                }
            }
        }

        SectionTitle("桌面小窗")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("贴边小窗", fontWeight = FontWeight.SemiBold)
                    Text(
                        "像小窗一样贴到侧边，轻触小狗即可展开（不会停止桌宠）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onToggleCollapse) {
                    Text("切换贴边")
                }
            }
        }

        SectionTitle("记忆与提醒")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("记忆模式", fontWeight = FontWeight.SemiBold)
                        Text(
                            "开启后小狗会记住最近的对话，聊天更连贯",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.memoryEnabled,
                        onCheckedChange = onMemoryEnabled,
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("定时提醒", fontWeight = FontWeight.SemiBold)
                        Text(
                            "到点小狗会弹气泡并发通知喊你（文案由 AI 生成）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.reminderEnabled,
                        onCheckedChange = onReminderEnabled,
                    )
                }
                if (settings.reminderEnabled) {
                    SliderRow(
                        title = "提醒间隔",
                        valueText = "${intervalValue.roundToInt()} 分钟",
                    ) {
                        Slider(
                            value = intervalValue,
                            onValueChange = {
                                intervalValue = it
                                onReminderInterval(it.roundToInt())
                            },
                            valueRange = 5f..120f,
                            steps = 22,
                        )
                    }
                    TextButton(onClick = onTestReminder) {
                        Text("立即试一次提醒")
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("聊天记录", fontWeight = FontWeight.SemiBold)
                        Text(
                            "已保存 ${chatHistory.size} 条对话（重启后仍在）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (confirmClearHistory) {
                        TextButton(onClick = {
                            confirmClearHistory = false
                            onClearHistory()
                        }) {
                            Text("确认清空？", color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        TextButton(onClick = { confirmClearHistory = true }) {
                            Text("清空")
                        }
                    }
                }
                if (chatHistory.isNotEmpty()) {
                    // The list used to live inside its own verticalScroll
                    // nested in the page's verticalScroll. The inner list
                    // swallowed the gesture, so the page felt frozen while
                    // the finger was over the history. The entries now flow
                    // with the rest of the page instead.
                    val visible = if (showAllHistory) {
                        chatHistory.takeLast(40)
                    } else {
                        chatHistory.takeLast(5)
                    }
                    visible.forEach { msg ->
                        val who = when (msg.role) {
                            com.linepuppy.app.data.model.ChatRole.USER -> "我"
                            com.linepuppy.app.data.model.ChatRole.ASSISTANT -> "小狗"
                            com.linepuppy.app.data.model.ChatRole.SYSTEM -> "系统"
                        }
                        Text(
                            "$who：${msg.content}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (chatHistory.size > 5) {
                        TextButton(onClick = { showAllHistory = !showAllHistory }) {
                            Text(
                                if (showAllHistory) {
                                    "收起记录"
                                } else {
                                    "展开全部 ${chatHistory.size} 条"
                                },
                            )
                        }
                    }
                }
            }
        }

        SectionTitle("动作预览")
        ActionPreviewCard(isRunning = isRunning, onPreview = onPreview)

        SectionTitle("权限与接口")
        PermissionRow(
            title = "显示在其他应用上层",
            description = "悬浮窗运行必需",
            granted = permissions.overlayGranted,
            actionLabel = "去授权",
            onAction = onRequestOverlay,
        )
        PermissionRow(
            title = "通知权限",
            description = "显示前台服务通知",
            granted = permissions.notificationsGranted,
            actionLabel = "允许",
            onAction = onRequestNotification,
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("API 配置", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (settings.apiKey.isBlank()) {
                            "还没填写 API Key，聊天会显示卖萌报错"
                        } else {
                            "已配置 · ${settings.modelName}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = onOpenApi) {
                    Text(if (settings.apiKey.isBlank()) "去配置" else "查看")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterStageCard(
    character: PuppyCharacter,
    selected: Boolean,
    use3DArtwork: Boolean,
    onSelect: () -> Unit,
) {
    val background = when (character) {
        PuppyCharacter.MALTESE -> Color(0xFFEAF1FF)
        PuppyCharacter.GOLDEN_RETRIEVER -> Color(0xFFFFF0D8)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AndroidView(
                    // `animated = false`: the preview card only needs a static
                    // portrait. Running the full animation engine here started
                    // a second and third infinite frame loop, so merely leaving
                    // the settings screen open burned CPU and battery.
                    factory = { context ->
                        LinePuppyView(
                            context,
                            character,
                            animated = false,
                            use3DArtwork = use3DArtwork,
                        )
                    },
                    update = { view ->
                        view.setCharacter(character)
                        view.setUse3DArtwork(use3DArtwork)
                    },
                    onRelease = { view -> view.release() },
                    modifier = Modifier.size(96.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = characterLabel(character),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = characterTagline(character),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5C5650),
                    )
                    Spacer(Modifier.height(8.dp))
                    // Personality keywords: the fastest way to tell the two
                    // dogs apart before switching.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        character.traitRes.forEach { trait ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = .75f),
                            ) {
                                Text(
                                    text = stringResource(trait),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            // The one line that actually introduces the character.
            Text(
                text = stringResource(character.personaRes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "当前出战",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else {
                    OutlinedButton(onClick = onSelect) {
                        Text("切换出战")
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = "点击后桌面上的小狗立即同步",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF7A736C),
                )
            }
        }
    }
}

/** One labelled line inside the character card. */
@Composable
private fun InfoRow(icon: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = icon,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.width(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF4A4540),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueText: String,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text(valueText, color = MaterialTheme.colorScheme.primary)
    }
    content()
}

@Composable
private fun ActionPreviewCard(
    isRunning: Boolean,
    onPreview: (PuppyState) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isRunning) {
                Text(
                    "开启桌宠后可让它在桌面上演示动作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PreviewRow(
                listOf(
                    PuppyState.IDLE to "待机",
                    PuppyState.WALK to "漫步",
                    PuppyState.HAPPY to "开心",
                ),
                isRunning,
                onPreview,
            )
            PreviewRow(
                listOf(
                    PuppyState.EAT to "吃饭",
                    PuppyState.SLEEP to "睡觉",
                    PuppyState.DRAGGED to "被拎起",
                ),
                isRunning,
                onPreview,
            )
            PreviewRow(
                listOf(
                    PuppyState.TALKING to "说话",
                    PuppyState.DIZZY to "晕晕",
                    PuppyState.SIGNATURE to "招牌",
                ),
                isRunning,
                onPreview,
            )
            PreviewRow(
                listOf(
                    PuppyState.JUMP to "蹦跳",
                    PuppyState.SPIN to "转身",
                    PuppyState.WAVE to "打招呼",
                    PuppyState.LAUGH to "大笑",
                ),
                isRunning,
                onPreview,
            )
        }
    }
}

@Composable
private fun PreviewRow(
    states: List<Pair<PuppyState, String>>,
    enabled: Boolean,
    onPreview: (PuppyState) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        states.forEach { (state, label) ->
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = enabled,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 4.dp,
                    vertical = 8.dp,
                ),
                onClick = { onPreview(state) },
            ) {
                Text(label, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (granted) {
                Color(0xFFE9F6EC)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (granted) {
                Text("✓ 已授权", color = Color(0xFF2E7D32), style = MaterialTheme.typography.labelMedium)
            } else {
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun ApiTab(
    baseUrl: String,
    apiKey: String,
    modelName: String,
    maltesePrompt: String,
    goldenPrompt: String,
    testState: ConnectionTestState,
    onBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onMaltesePromptChange: (String) -> Unit,
    onGoldenPromptChange: (String) -> Unit,
    onResetPrompts: () -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
) {
    var showKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // `imePadding` must come *before* `verticalScroll`: applied after
            // it, the inset is added inside the scrolling content and the
            // keyboard still covers the prompt fields.
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionTitle("接口参数")
        OutlinedTextField(
            value = baseUrl,
            onValueChange = onBaseUrlChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Base URL") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )
        Text(
            "OpenAI https://api.openai.com/v1 · DeepSeek https://api.deepseek.com/v1\n" +
                "Moonshot https://api.moonshot.cn/v1 · OpenRouter https://openrouter.ai/api/v1\n" +
                "Ollama http://电脑IP:11434/v1",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = onApiKeyChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API Key") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            visualTransformation = if (showKey) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "隐藏" else "显示")
                }
            },
        )
        OutlinedTextField(
            value = modelName,
            onValueChange = onModelChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model Name") },
            placeholder = { Text("gpt-4o-mini / deepseek-chat") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )
        // v1.5.2: one-tap model presets grouped by provider.
        Text(
            "常用模型（点击填入，会同时切换接口地址，可再手动修改）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MODEL_PRESETS.forEach { preset ->
            Text(preset.provider, style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                preset.models.forEach { model ->
                    FilterChip(
                        selected = modelName == model,
                        onClick = {
                            // Fill in the model *and* the matching base URL.
                            // Only setting the model left users with a DeepSeek
                            // key pointing at the OpenAI host, which fails
                            // with a confusing 404.
                            onModelChange(model)
                            onBaseUrlChange(preset.baseUrl)
                        },
                        label = { Text(model, fontSize = 11.sp) },
                    )
                }
            }
        }
        Text(
            "模型名必须和 Base URL 的服务商一致：deepseek-chat 不能配 OpenAI 地址，gpt-4o-mini 也不能配 DeepSeek。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle("双角色人设")
        Text(
            "支持 {time} 与 {battery} 占位符；留空保存时会恢复内置人设。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = maltesePrompt,
            onValueChange = onMaltesePromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("马尔济斯 System Prompt") },
            minLines = 5,
            maxLines = 10,
            textStyle = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            shape = RoundedCornerShape(16.dp),
        )
        OutlinedTextField(
            value = goldenPrompt,
            onValueChange = onGoldenPromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("小金毛 System Prompt") },
            minLines = 5,
            maxLines = 10,
            textStyle = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            shape = RoundedCornerShape(16.dp),
        )
        TextButton(onClick = onResetPrompts) {
            Text("恢复默认双人设")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = onSave,
            ) {
                Text("保存配置")
            }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = testState != ConnectionTestState.Testing,
                onClick = onTest,
            ) {
                Text(if (testState == ConnectionTestState.Testing) "测试中…" else "测试连接")
            }
        }

        ApiTestResult(testState)
        Text(
            "API Key 保存在本机 Preferences DataStore，不上传到除所选模型服务之外的地方。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ApiTestResult(state: ConnectionTestState) {
    when (state) {
        ConnectionTestState.Idle -> Unit
        ConnectionTestState.Testing -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("正在连接模型…", style = MaterialTheme.typography.bodySmall)
            }
        }
        is ConnectionTestState.Success -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE9F6EC)),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "连接成功 · 首字 ${state.firstTokenMs}ms · 总 ${state.totalMs}ms",
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(state.reply, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is ConnectionTestState.Failure -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // On the settings screen the technical reason comes first:
                    // the role-flavoured message is a nice touch, but it was
                    // the only headline and it hid the actual HTTP status.
                    if (!state.technical.isNullOrBlank()) {
                        SelectionContainer {
                            Text(
                                text = state.technical,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                    Text(
                        state.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        "常见原因：Base URL 未包含 /v1、模型名与服务商不匹配、或代理返回 400/404。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = .8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One row of the "how to play" card: the gesture and what it does. */
@Composable
private fun GestureHint(gesture: String, effect: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = gesture,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(96.dp),
        )
        Text(
            text = effect,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * The character name and tagline live in `strings.xml` and are referenced by
 * `PuppyCharacter`. The screen used to keep its own hard-coded copies, and
 * the two versions had drifted apart ("云朵白 · 傲娇小可爱" vs
 * "纯白 · 举黄花的小可爱").
 */
@Composable
private fun characterLabel(character: PuppyCharacter): String =
    stringResource(character.labelRes)

@Composable
private fun characterTagline(character: PuppyCharacter): String =
    stringResource(character.taglineRes)

/**
 * The introduction tab: what the app is, what the pet can do, and the
 * credits and privacy notes that used to live only in the README.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutTab(use3DArtwork: Boolean) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Hero: the app icon, the name and what it is.
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF1E3)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.about_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF4A4540),
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = .8f),
                ) {
                    Text(
                        text = "${stringResource(R.string.about_version)} ${BuildConfig.VERSION_NAME} " +
                            "(${BuildConfig.VERSION_CODE})",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // The two characters at a glance, with the details that make each
        // one a character rather than a picture.
        SectionTitle(stringResource(R.string.about_characters))
        PuppyCharacter.entries.forEach { character ->
            CharacterProfileCard(character, use3DArtwork)
        }

        // What the pet can do.
        SectionTitle(stringResource(R.string.about_abilities))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                listOf(
                    R.string.about_ability_1,
                    R.string.about_ability_2,
                    R.string.about_ability_3,
                    R.string.about_ability_4,
                    R.string.about_ability_5,
                ).forEach { ability ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.width(14.dp),
                        )
                        Text(
                            text = stringResource(ability),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF4A4540),
                        )
                    }
                }
            }
        }

        // Privacy, credits and the licence.
        AboutBlock(
            title = stringResource(R.string.about_privacy_title),
            body = stringResource(R.string.about_privacy),
        )
        AboutBlock(
            title = stringResource(R.string.about_credit_title),
            body = stringResource(R.string.about_credit),
        )
        AboutBlock(
            title = stringResource(R.string.about_license_title),
            body = stringResource(R.string.about_license),
        )

        OutlinedButton(
            onClick = { openSourceUrl(context) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.about_source))
        }

        Spacer(Modifier.height(8.dp))
    }
}

/**
 * The full introduction of one character: portrait, personality, signature
 * move, what it likes and how it talks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterProfileCard(character: PuppyCharacter, use3DArtwork: Boolean) {
    val background = when (character) {
        PuppyCharacter.MALTESE -> Color(0xFFEAF1FF)
        PuppyCharacter.GOLDEN_RETRIEVER -> Color(0xFFFFF0D8)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AndroidView(
                    factory = { context ->
                        LinePuppyView(
                            context,
                            character,
                            animated = false,
                            use3DArtwork = use3DArtwork,
                        )
                    },
                    update = { view ->
                        view.setCharacter(character)
                        view.setUse3DArtwork(use3DArtwork)
                    },
                    onRelease = { view -> view.release() },
                    modifier = Modifier.size(84.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = characterLabel(character),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = characterTagline(character),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5C5650),
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        character.traitRes.forEach { trait ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = .75f),
                            ) {
                                Text(
                                    text = stringResource(trait),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(character.personaRes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )

            InfoRow(icon = "★", text = stringResource(character.signatureRes))
            InfoRow(icon = "♥", text = stringResource(character.likeRes))
            InfoRow(icon = "♪", text = stringResource(character.voiceRes))
        }
    }
}

/** A titled paragraph, used for the privacy / credits / licence notes. */
@Composable
private fun AboutBlock(title: String, body: String) {    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF4A4540),
            )
        }
    }
}

private fun openSourceUrl(context: Context) {
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://github.com/16364/line-puppy-duo"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching {
        context.startActivity(intent)
    }
}
/**
 * v1.5.2: common model names by provider.
 *
 * Each preset carries the base URL it belongs to. Clicking a chip fills in
 * both, because a model name without the matching host is the single most
 * common misconfiguration (a DeepSeek key sent to the OpenAI endpoint).
 */
private data class ModelPreset(
    val provider: String,
    val baseUrl: String,
    val models: List<String>,
)

private val MODEL_PRESETS: List<ModelPreset> = listOf(
    ModelPreset(
        provider = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        models = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini"),
    ),
    ModelPreset(
        provider = "DeepSeek",
        baseUrl = "https://api.deepseek.com/v1",
        models = listOf("deepseek-chat", "deepseek-reasoner"),
    ),
    ModelPreset(
        provider = "Moonshot",
        baseUrl = "https://api.moonshot.cn/v1",
        models = listOf("moonshot-v1-8k", "kimi-latest"),
    ),
    ModelPreset(
        provider = "通义千问",
        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        models = listOf("qwen-plus", "qwen-turbo"),
    ),
    ModelPreset(
        provider = "Ollama（本机，无需 Key）",
        baseUrl = "http://127.0.0.1:11434/v1",
        models = listOf("llama3.2", "qwen2.5"),
    ),
)

private val LinePuppyColors = lightColorScheme(
    primary = Color(0xFF6750A4),
    secondary = Color(0xFFE85D5D),
    background = Color(0xFFFFFBF5),
    surface = Color(0xFFFFFBF5),
    primaryContainer = Color(0xFFEDE7F6),
    secondaryContainer = Color(0xFFFFE3EC),
)

@Composable
private fun LinePuppyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LinePuppyColors, content = content)
}
