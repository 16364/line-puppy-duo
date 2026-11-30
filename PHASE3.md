# 第三阶段：流式对话、气泡与环形菜单

## 新增文件

| 文件 | 职责 |
|---|---|
| `assets/puppy_phrases.json` | 双角色 5 类本地短句 |
| `data/model/ApiConfig.kt` | API 配置与 `ApiConfigProvider` 占位接口 |
| `data/model/ChatMessage.kt` | Chat Completions 消息模型 |
| `data/network/OpenAiSseClient.kt` | OkHttp SSE + `[TAG]` 首部缓冲解析 |
| `data/repository/ChatRepository.kt` | 双人设、上下文、错误拟人化 |
| `data/repository/PhraseRepository.kt` | 本地词库加载与零网络响应 |
| `service/DeviceStateMonitor.kt` | 电量跌破 20% 与连续亮屏 45 分钟 |
| `ui/overlay/SpeechBubbleView.kt` | 手绘气泡、打字机、上下尾巴 |
| `ui/overlay/FloatingChatInputWindow.kt` | 焦点安全的输入浮窗 |
| `ui/overlay/RadialMenuOverlay.kt` | 边缘自适应 5 键环形菜单 |
| `service/PetOverlayService.kt` | 全部交互的最终编排 |

## SSE 与标签解析

- `POST {baseUrl}/chat/completions`，自动补 `/chat/completions`，兼容末尾斜杠。
- `stream: true`，逐行读取 `data:`，处理 `[DONE]`。
- `TagHeaderBuffer` 最多等待 16 个字符：
  - 首个非空字符为 `[` 时缓存，直到 `]`；
  - 标签映射到 `PuppyState` 后只发一次 `Tag`；
  - 标签后的正文去掉首个空白再下发；
  - 超过 16 字符仍未闭合或首字符不是 `[`，按普通正文处理并默认 `TALKING`。
- 上下文只保留最近 12 条消息（6 轮），切换角色不丢历史，但每次重建 System Prompt。

## 双人设

- 马尔济斯：率真、小傲娇、爱比心，常用「汪呜！」「哼哼~」「U・x・U」「♡」。
- 小金毛：温顺、憨厚、天然呆，常用「汪~」「嘿嘿」「贴贴~」「(・ω・)」「^ ^」。
- System Prompt 注入 `HH:mm` 与电量，并强制 15~45 个汉字、标签开头。
- API Key 未配置、401/429、超时、网络错误都映射为角色化短句，不把异常栈显示给用户。

## API 配置现状

`DefaultApiConfigProvider` 是第四阶段 DataStore 的占位实现，`apiKey` 默认为空。
因此当前版本双击聊天会显示“还没配置 API”的卖萌气泡。第四阶段会提供设置表单。
若要在第四阶段前自测真实 SSE，可临时在 `PetOverlayService` 中替换：

```kotlin
private val apiConfigProvider: ApiConfigProvider = InMemoryApiConfigProvider(
    ApiConfig(
        baseUrl = "https://api.deepseek.com/v1",
        apiKey = "sk-...",
        model = "deepseek-chat",
    )
)
```

## 气泡定位

- 默认在桌宠头顶上方；头顶空间不足（`petY - bubbleHeight < statusBar + 12dp`）翻到下方。
- 水平坐标钳制在 `[12dp, screenWidth - bubbleWidth - 12dp]`。
- 尾巴中心跟随桌宠中心，拖拽/漫步时通过 `safelyUpdateWindow()` 实时重排。
- 流式期间显示 `▍` 光标并持续撑高；完成或本地短句后停留 5 秒淡出；点击立即关闭。

## 焦点策略

- 桌宠窗口永久保持 `FLAG_NOT_FOCUSABLE`。
- 双击打开独立的 `FloatingChatInputWindow`：全屏遮罩 + 手绘输入卡，窗口可聚焦、`SOFT_INPUT_ADJUST_RESIZE`，`post` 后 `requestFocus` + `showSoftInput`。
- 发送或点击遮罩后立即 `removeViewImmediate`，焦点还给系统。

## 环形菜单

- 长按 550ms 弹出，5 个按钮：切换伙伴 / 喂食 / 摸摸头 / 睡觉唤醒 / 主设置。
- 菜单中心按 `orbit + buttonRadius + margin` 向屏幕内钳制，展开方向朝向屏幕中心，按钮再逐点钳制，避免出界。
- 切换伙伴触发 Poof，并在 380ms 后显示 `switch_in` 短句；喂食触发 `EAT`；摸摸触发 `SIGNATURE`。

## 设备状态

- `DeviceStateMonitor` 注册 `ACTION_BATTERY_CHANGED`、`ACTION_SCREEN_ON/OFF`。
- 首次跌破 20% 且未充电时提醒；充电或回到 20% 以上后重置。
- 连续亮屏每 45 分钟提醒一次，熄屏重置。
- 服务层对低电量提醒做 5 分钟去重，避免调度器与电量监听重复弹泡。

## 验证

- `assembleDebug` 成功，版本 `0.4.0-phase3` / `versionCode 5`
- `testDebugUnitTest` 22/22 通过（新增 7 个标签/端点测试 + 4 个 Prompt/报错测试）
- `lintDebug` 0 error，仅剩依赖版本、系统 inset 资源查询等 warning
