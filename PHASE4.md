# 第四阶段：主控制面板、DataStore 与双人设联调

## 配置模型

`data/SettingsDataStore.kt` 提供 `AppSettings` 与 `Flow<AppSettings>`：

- `selectedCharacter`：默认 `MALTESE`
- `petScale`：0.5–1.5，默认 1.0
- `petAlpha`：0.3–1.0，默认 1.0
- `autonomousWalkEnabled`：默认 true
- `baseUrl`：默认 `https://api.openai.com/v1`
- `apiKey`：默认空
- `modelName`：默认 `gpt-4o-mini`
- `malteseSystemPrompt` / `goldenRetrieverSystemPrompt`：默认来自 `DefaultPersonas.kt`

继续使用原 `pet_settings` DataStore 文件及旧键名（`character` / `size_scale` / `alpha` / `auto_walk`），所以前三阶段的用户设置会保留；新增 API 与人设键。

## 主控制面板

- 顶部状态卡片：运行状态、当前角色、悬浮窗/通知授权徽章、一键 Switch。
- 桌宠页：双角色舞台卡片、大小/透明度滑杆、自主漫步 Switch、3×3 动作预览网格、权限行、API 配置入口。
- API 页：Base URL、API Key（可显示/隐藏）、Model、双角色 System Prompt 编辑器、恢复默认、保存、测试连接。
- 底部固定“开启/收起桌宠”按钮，避免被内容挤出屏幕。

## 双向实时联动

- 主界面通过 `SettingsDataStore` 写入角色、尺寸、透明度、自主漫步、API、Prompt。
- `PetOverlayService` 订阅同一个 `Flow<AppSettings>`：
  - 角色变化 → `switchCharacter` Poof；
  - 尺寸 → 更新 WindowManager 宽高并钳制屏幕；
  - 透明度 → 更新 `LayoutParams.alpha`；
  - 自主漫步关闭 → 停止当前 WALK，并禁止调度器选择 WALK；
  - API/Prompt 变化 → ChatRepository 读取同一个 `StateFlow<AppSettings>`。
- 长按环形菜单切换伙伴也会写回 DataStore，主界面角色卡片实时更新。

## 动作预览

`PetOverlayService.previewState(context, state)` 通过 intent action 触达正在运行的服务：

- WALK 6 秒后回 IDLE；
- DRAGGED 1.5 秒；
- TALKING 2.6 秒；
- SLEEP 4 秒；
- 其余使用 `LinePuppyView` 默认状态时长；
- SIGNATURE 走 `playSignature()`。

## 测试连接

`MainViewModel.testConnection()` 使用当前编辑器里的未保存字段构建临时 `ChatRepository`：

- 记录首字延迟与总耗时；
- 成功显示模型回复；
- 缺少 Key、401/429、超时、网络错误均显示拟人化失败信息；
- 不会写入正式对话历史。

## 验证

- `assembleDebug` 成功，版本 `1.0.1` / `versionCode 7`
- `testDebugUnitTest` 26/26 通过
- `lintDebug` 0 error（仅依赖版本、系统 inset 资源查询等 warning）
- `rg TODO|FIXME` 无结果
