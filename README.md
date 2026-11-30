# 线条小狗 · 双角色版（Maltese & Retriever）

Kotlin + Jetpack Compose + WindowManager 桌面宠物，完整版 `1.0.1`。

## 功能

### 桌宠
- 140dp 纯 Canvas 双角色：云朵马尔济斯、红项圈长垂耳小金毛
- 9 态动画、呼吸/眨眼/耳朵弹簧、爱心/音符/Zzz/星光粒子
- 360ms Poof 变身 + 招牌动作
- 自主 IDLE/WALK/SLEEP，深夜睡眠权重 70%
- 单击本地互动、双击聊天、2 秒 5 连击晕乎乎、长按环形菜单、拖拽吸附

### 对话
- OpenAI 兼容 SSE，自动补 `/chat/completions`
- 首部标签缓冲（最多 16 字符），支持 `[HAPPY]` 等 6 种动画标签
- 双角色独立人设与最近 6 轮上下文
- 拟人化网络/API 报错
- 手绘自适应气泡：上下翻转、左右钳制、跟随移动、打字机、5 秒淡出
- 焦点安全的悬浮输入框
- 电量 <20% 与连续亮屏 45 分钟主动气泡

### 控制面板
- 顶部状态卡片 + 一键开关 + 权限徽章
- 双角色舞台卡片
- 大小 50%–150%、透明度 30%–100%、自主漫步开关
- 3×3 动作预览网格
- API 配置页：Base URL、API Key、Model、双角色 System Prompt、保存、测试连接
- 所有配置通过 Preferences DataStore 持久化，并与悬浮服务双向实时同步

## 验证

- `assembleDebug` 成功（AGP 8.7.3 / Gradle 8.9 / JDK 17 / compileSdk 35）
- `testDebugUnitTest` 26/26 通过
- `lintDebug` 0 error
- APK：`app/build/outputs/apk/debug/app-debug.apk`

## API 配置

打开应用 → “API 配置”标签 → 填 Base URL / API Key / Model → 保存。
“测试连接”会用当前编辑中的参数发一条消息，并显示首字延迟、总耗时与回复。

> API Key 按本阶段规范存储在 Preferences DataStore；聊天请求只发送到你配置的模型服务。

## 手动验收

1. 安装并授权悬浮窗、通知，顶部 Switch 或底部按钮开启桌宠。
2. 双角色卡片切换；桌面 Poof 变身。
3. 拖动大小/透明度滑杆，悬浮桌宠实时变化。
4. 动作预览网格逐个点击，桌宠演示 9 种状态。
5. 关闭自主漫步后等待 30 秒，不再出现 WALK，但仍会 IDLE/SLEEP。
6. API 配置保存后测试连接；成功显示延迟与回复。
7. 双击桌宠输入消息，观察流式气泡与角色动画标签。
8. 长按菜单切换伙伴，主界面角色卡片同步。
