# 线条小狗 · 双角色版（Maltese & Retriever）

<p align="center">
  <img src="docs/icon.png" width="128" alt="线条小狗图标" />
</p>

一款原生 Android 桌面宠物：马尔济斯与小金毛常驻桌面，支持 9 种动作、随身变身，以及接入任意 OpenAI 兼容大模型来聊天。

- 语言 / 架构：Kotlin · Coroutines · Flow · MVVM
- 主界面：Jetpack Compose（Material 3）
- 悬浮窗：原生 `WindowManager` + `ForegroundService`（适配 Android 14+ `specialUse`）
- 动画：纯 `Canvas` 绘制，**形象直接使用原图抠出的透明底 PNG**（`assets/img/puppy_*.png`），逐像素不加改动；动画相位仍全程序化，零第三方图形库
- 依赖：OkHttp（SSE 流式）、DataStore Preferences

![v1.3.2 双角色](docs/preview-rig.png)

> 形象即用户提供的两张原始手绘贴纸图，仅抠掉灰白棋盘格背景后直接在
> Canvas 上绘制，**造型零改动**。动画（呼吸 / 9 态变换 / 粒子 / 拖拽 /
> 翻转 / 变身）仍由 `LinePuppyView` 原有引擎驱动。骨骼与比例参考
> [docs/RIG_SPEC.md](docs/RIG_SPEC.md)。

## 功能

### 桌宠

| 动作 | 触发 |
| --- | --- |
| 单击 | 本地卖萌 / 招牌动作 + 角色专属短句 |
| 双击 | 弹出悬浮聊天输入框 |
| 2 秒内 5 连击 | 晕乎乎 3 秒 |
| 长按 | 环形菜单：聊天 / 切换伙伴 / 喂食 / 摸摸头 / 睡觉 |
| 拖拽超过 10dp | 悬空晃腿，松手吸附屏幕边缘 |
| 空闲 30 秒 | 自主待机 / 漫步 / 睡觉（深夜更容易睡） |

- **手绘涂鸦贴纸风**：开放式断线粗描边、平涂无渐变、头顶两只小圆耳、张嘴吐红舌、侧面短弯钩尾；小白纯白举黄花，小金毛奶油色 `#E8C89A` + 珊瑚粉项圈、双手举双粉心
- 9 态动画：待机、漫步、开心、进食、睡觉、被拎起、说话、晕乎乎、招牌动作
- 双角色共享骨骼层级与动作库（`C_Root / C_Pelvis / C_Head / L_Ear_01 …`），详见 [docs/RIG_SPEC.md](docs/RIG_SPEC.md)
- 360ms 云朵烟雾变身 + 弹性登场
- 电量 < 20%、连续亮屏 45 分钟主动气泡

### v1.2 形象重设计

按三视图定稿重画双角色与全部 9 态动作：

| 部位 | 旧版 v1.1.0 | v1.2 |
| --- | --- | --- |
| 头部 | 小白云朵波浪剪影 | 两只均为光滑圆头 |
| 耳朵 | 小白短耳并入剪影、不能摆动 | 两只独立垂耳，均可摆动 |
| 体色 | `#DEB682` / 暗部 `#C99E67` | 奶油金 `#E5C298` |
| 腿 | 4 条胶囊腿 | 2 条粗短腿 + U 形缺口 + 黑色脚底 |
| 尾巴 | 云朵尾 / 钝头短棒尾 | 统一圆球尾 |
| 面部 | 粉色腮红 | 干净无腮红 |
| 招牌动作 | 头顶举小粉心 / 吐舌 | **小白双手抱珊瑚红大爱心** / **小金毛单手举粉玫瑰** |
| 图标 | 旧剪影 + 腮红 | 双狗头像同步重画 |

> 这是 **2D 重绘，不是 3D 模型**：当前 App 没有 3D 运行时，装不了
> glTF/FBX；三视图只作为造型标准（正/侧/背分别约束剪影、进深与脚底）。
> 若要真 3D 版，需另做模型与引擎，不与本 Canvas 渲染混用。

### v1.3 SVG 几何真源

形象静态轮廓改为以 SVG 为唯一来源，动画引擎完全不动：

| 环节 | 实现 |
| --- | --- |
| 几何真源 | `app/src/main/assets/svg/puppy_rig.svg`（带 `id` 的轮廓 path） |
| 运行时解析 | `SvgPathParser`（精简 SVG 命令解析器）→ `SvgPathLoader`（按 id 提供 `Path`） |
| 渲染 | `PuppyRigRenderer` 从 `SvgPathLoader` 取 `Path`；`LinePuppyView` 的 tick / 变换 / 粒子零改动 |
| 视觉 QA | `tools/preview_rig.py` 读同一份 SVG 渲染，预览与真机同源 |

> 换源后视觉零变化。眼睛、食盆、眩晕螺旋这类**随动画状态变化的图元**仍由
> 代码程序化绘制，故不在 SVG 内。改形象只需编辑 SVG 的 `d`，App 与预览同时
> 更新，无需触碰动画代码。

### v1.3.1 手绘贴纸形象重画

按两张手绘参考图**逐点描摹**重画 SVG 真源（14 条轮廓）：造型从闭合软胶
换成**歪扭不对称的手绘线 + 平涂 + 粗描边**；两只狗各有独立的身体轮廓
（`body_maltese` / `body_retriever`），头顶小圆耳并入身体、侧面短弯钩尾；
嘴换成倒三角鼻 + 张嘴吐红舌。招牌道具随姿势常驻：

| 角色 | 招牌 | 说明 |
| --- | --- | --- |
| 小白 | 右前爪举黄色五瓣花 | `flower` + `flower_stem` + `leaf_*` + `flower_center` |
| 小金毛 | 双手各举一颗粉爱心 | `heart_left` / `heart_right`，粉色项圈持续绘制 |

色板同步更新：小金毛 `#E8C89A`、粉项圈 `#E86E7A`、粉心 `#F4A9AE`、
黄花 `#F2D65C`、红舌 `#C84B4B`。图标（含单色主题图标）、角色标语、
`RIG_SPEC` 与全部单测断言一并同步；动画引擎仍零改动。

### v1.3.2 原图抠图直用（当前版本）

放弃 SVG 描摹，改为**直接使用用户原始参考图，形象逐像素不改动**：

| 环节 | 实现 |
| --- | --- |
| 原图 | `tools/raw/` 保留用户上传的两张 282×282 手绘贴纸图 |
| 抠图 | 墨线闭运算围成屏障 → 从边缘灌掉灰白棋盘格背景，白色身体完整保留 |
| 成品 | `assets/img/puppy_maltese.png`、`assets/img/puppy_retriever.png`（透明底） |
| 渲染 | `PuppyBitmapRenderer` 把原图等比缩放贴到 140 设计空间底部；`draw()` 签名与旧版一致 |
| 动画 | `LinePuppyView` 的 tick / 9 态变换 / 粒子 / 拖拽 / 翻转 / 变身**一行未改** |

> 原图自带表情、项圈、黄花、粉心、红舌，因此渲染层不再叠加任何程序化五官，
> 避免改变形象；只有 EAT 状态的饭碗作为场景道具保留。SVG 真源与解析代码
> 作为历史实现保留，不再参与绘制。

### v1.5.0 更多动画 + 正式签名 + 新图标

| 项目 | 变更 |
| --- | --- |
| 动画 | 9 态 → **13 态**，新增 `JUMP` 蹦跳 / `SPIN` 转身 / `WAVE` 打招呼 / `LAUGH` 大笑；单击随机触发，LLM 也可通过 `[JUMP][SPIN][WAVE][LAUGH]` 标签调用 |
| 实现方式 | 全部通过整体变换 + 星星粒子驱动，抠图原图逐像素不改动；新增四角星粒子 |
| 签名 | 弃用 debug 包，Release 改用 `app/release.jks` 正式签名的 `*-release.apk` |
| 图标 | 启动图标由矢量双头改为**抠图小白原图**，含各密度 mipmap + 自适应前景 + 单色层 |
| 版本 | `versionName=1.5.0`、`versionCode=15` |

> 升级安装若提示签名冲突，先卸载旧版。设置页「动作预览」新增第二行四个按钮，
> 可直接预览新动画。

### v1.5.4 介绍界面重做（当前版本）

| 项目 | 变更 |
| --- | --- |
| 角色卡 | 补上人设：性格标签 chips、一句话性格、招牌动作、喜好与说话语气（原先只有名字和一句标签） |
| 关于页 | 新增「关于」Tab：App 介绍与版本号、两位角色的完整介绍、能做的事、隐私说明、角色形象版权（moonlab_studio）、MIT 许可与源码链接 |
| 文案 | 新增文案全部收进 `strings.xml`，`PuppyCharacter` 增加对应的 `@StringRes` 引用 |

### v1.5.3 稳定性与安全加固

| 项目 | 变更 |
| --- | --- |
| 崩溃修复 | 撤销悬浮窗权限时 `updateViewLayout` 抛出的 `BadTokenException` 会穿透到协程导致闪退，现已捕获；服务作用域补上异常兜底 |
| 聊天记录竞态 | 历史原先放在非线程安全的 `ArrayDeque` 里，后台恢复与主线程提交并发时可能损坏，改为 `MutableStateFlow` |
| 取消真正生效 | 之前「取消」只停 UI，HTTP 请求仍在跑，服务端继续生成并计费；现在取消瞬间即断开连接 |
| 传输安全 | 远程 `http://` 接口会在发请求前被拒绝，API Key 不会明文过网；本地 Ollama 仍可正常使用 |
| 密钥加密 | API Key 改用 Android Keystore 的 AES-GCM 密钥加密，单独存放，旧版明文自动迁移 |
| 备份规则 | 原规则指向工程并未使用的 `sharedpref` 域，备份实际为空（换机丢设置与聊天记录），已重写；密钥永不备份 |
| 连击修复 | 「5 连击晕乎乎」在真机上按不出来（双击窗口比判定延迟长），抽出 `TapStateMachine` 重写并补上单测 |
| 性能 | 帧循环改用 `Choreographer`，上限 60fps、空闲 30fps、不可见时停止；设置页预览卡不再另起满帧循环；位图进程级缓存、预缩放并开启过滤，高分屏不再锯齿；聊天气泡定位节流到每帧一次 |
| 打包体积 | 开启 R8 与资源收缩，Release APK 从 10.1 MB 降到 2.8 MB |
| 体验 | 新增「怎么玩」说明卡，首次气泡提示双击聊天，点气泡可直达设置页，失败消息保留可重试，模型快捷键同时切换 Base URL，修正键盘遮挡 |
| 构建 | 仓库内置完整 Gradle Wrapper，CI 改用 `./gradlew` 构建 |

### v1.5.2 大幅动画 + 记忆聊天 + 定时提醒 + 侧边小窗

| 项目 | 变更 |
| --- | --- |
| 动画幅度 | 呼吸、耳朵、尾巴、蹦跳/转身/打招呼/大笑、进食/睡觉/拖拽等全部整体变换幅度放大约 1.5~1.8 倍；抠图原图仍逐像素不改 |
| 聊天记录 | 每轮对话持久化到 DataStore（`ChatHistoryStore`，重启仍在），设置页可查看最近 20 条、一键清空 |
| 记忆模式 | 开关控制是否把历史对话带入 AI 请求；关闭即每轮独立（无记忆） |
| 模型选择 | API 配置页新增按服务商分组的常用模型快捷键（OpenAI / DeepSeek / Moonshot / 通义 / Ollama），点选即填入，仍可手改 |
| 定时提醒 | 可设 5~120 分钟间隔，到点由 AI 生成一句话（无 API 时回退内置短句），弹气泡 + 系统通知喊主人；设置页可「立即试一次」 |
| 侧边小窗 | 长按菜单新增「收起贴边」，桌宠缩为 64dp 贴边小标签，轻触或再次收起即可展开；设置页也有切换按钮 |

> 定时提醒需要通知权限（Android 13+）；提醒文案由所选模型生成，模型名/Base URL
> 需与服务商匹配。记忆与提醒开关通过 DataStore 实时同步到正在运行的桌宠。

### 对话

- OpenAI 兼容 `POST {baseUrl}/chat/completions`，`stream: true`
- 自动补全常见服务的 `/v1` 路径
- 流式首部标签缓冲：`[HAPPY] [TALKING] [EAT] [SLEEP] [DIZZY] [SIGNATURE]`，标签被拆分也能正确识别
- 双角色独立 System Prompt + 设备时间 / 电量注入 + 最近 6 轮上下文
- 手绘风气泡：上下自动翻转、左右边界钳制、随宠移动、打字机、5 秒淡出
- 焦点安全：桌宠窗口常驻 `FLAG_NOT_FOCUSABLE`，输入框单独窗口，关闭即释放焦点

### 控制面板

- 双角色舞台卡片 + 实时 Canvas 预览
- 大小 50%–150%、透明度 30%–100%、自主漫步开关（实时同步到悬浮窗）
- 9 格动作预览
- API 配置：Base URL / API Key / Model / 双角色人设编辑 / 保存 / 测试连接（显示首字与总延迟）
- 所有设置通过 DataStore 持久化

## 安装

从 [Releases](../../releases) 下载最新的 `LinePuppy-Duo-vX.Y.Z-release.apk` 安装。

首次启动需要授权：

1. **显示在其他应用上层**（悬浮窗）——必需
2. **通知权限**（Android 13+）——建议开启，用于前台服务通知

> v1.5.0 起 Release 为 **正式签名的 release 包**（`app/release.jks` 自签名密钥），
> 不再是 debug 签名。升级安装时若提示签名冲突，先卸载旧版再装。此密钥仅用于
> 个人学习 / 同人试用，正式上架请替换为你自己的 keystore。

## 构建

要求 JDK 17、Android SDK 35、Gradle 8.9。

```bash
# 在项目根目录创建本机专用 local.properties
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew :app:assembleRelease      # 正式签名包，输出到 app/build/outputs/apk/release/
./gradlew :app:testDebugUnitTest   # 单元测试
./gradlew :app:lintDebug
```

本仓库不含 `gradle-wrapper.jar`，若 `./gradlew` 提示缺失，执行一次：

```bash
gradle wrapper --gradle-version 8.9
```

或用 Android Studio 直接打开项目同步。

## 自动构建

仓库内置 GitHub Actions（`.github/workflows/android-ci.yml`）：

| 触发 | 行为 |
| --- | --- |
| push / PR 到 `main` | 单测 → Lint → 编译 APK → 上传 artifact（保留 30 天） |
| 推送 `v*` 标签 | 同上，并自动创建 Release、附加 APK、生成发布说明 |
| 手动 | Actions 页面点 `Run workflow` |

每次构建约 2 分钟。下载最新的 APK：进入 [Actions](../../actions) → 最近一次成功的 `Android CI` → 页面底部 **Artifacts**。

发布新版本：

```bash
# 先改 app/build.gradle.kts 里的 versionCode / versionName
git commit -am "release: v1.0.3"
git tag v1.0.3
git push origin main --tags
```

## 配置模型

进入应用 → **API 配置**：

| 服务商 | Base URL | Model 示例 |
| --- | --- | --- |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini` |
| DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` |
| Moonshot | `https://api.moonshot.cn/v1` | `moonshot-v1-8k` |
| OpenRouter | `https://openrouter.ai/api/v1` | `openai/gpt-4o-mini` |
| 本地 Ollama | `http://电脑IP:11434/v1` | `ollama list` 中的模型 |

**模型名必须与 Base URL 的服务商一致。** 测试连接失败时会显示真实 HTTP 状态与服务端返回，可长按复制。

> API Key 保存在本机 Preferences DataStore 中，发往你配置的模型服务；不会上传到其他地方。

## 目录结构

```
app/src/main/java/com/linepuppy/app/
├── MainActivity.kt                 # Compose 控制面板
├── ui/MainViewModel.kt             # 配置读写 / 连接测试 / 聊天记录 / 动作预览
├── ui/overlay/
│   ├── LinePuppyView.kt            # 双角色 Canvas + 13 态动画 + 粒子
│   ├── PuppyBitmapRenderer.kt      # ★ 直接绘制原图抠图 PNG（当前形象真源）
│   ├── PuppyRigRenderer.kt         # 旧 SVG 渲染器（历史实现，不再使用）
│   ├── SvgPathParser.kt            # 精简 SVG path → android.graphics.Path
│   ├── SvgPathLoader.kt            # 读 assets/svg 按 id 供给 Path
│   ├── SpeechBubbleView.kt         # 手绘气泡
│   ├── FloatingChatInputWindow.kt  # 焦点安全输入框
│   └── RadialMenuOverlay.kt        # 环形菜单
├── service/
│   ├── PetOverlayService.kt        # 前台服务 + 手势 + 对话编排
│   ├── AutonomousBehaviorScheduler.kt
│   └── DeviceStateMonitor.kt
├── data/
│   ├── SettingsDataStore.kt        # 设置（含记忆模式 / 定时提醒配置）
│   ├── ChatHistoryStore.kt         # ★ v1.5.2 聊天记录持久化（纯 Kotlin 编解码）
│   ├── model/{ApiConfig,ChatMessage,DefaultPersonas}.kt
│   ├── network/OpenAiSseClient.kt
│   └── repository/{ChatRepository,PhraseRepository}.kt
├── model/{PuppyCharacter,PuppyState,PuppyRig}.kt
└── overlay/                        # 窗口权限、几何、触摸控制

app/src/main/assets/
├── img/puppy_maltese.png           # ★ 小白：原图抠图透明底（当前形象）
├── img/puppy_retriever.png         # ★ 小金毛：原图抠图透明底（当前形象）
└── svg/puppy_rig.svg               # 旧 SVG 轮廓真源（历史实现）

app/src/main/res/mipmap-*/          # 启动图标：抠图小白（v1.5.0）
app/release.jks                     # 自签名 release 密钥（v1.5.0）
```

## 已知限制

- Release 包使用仓库内自签名密钥，非应用商店级正式签名（`app/release.jks` 按个人项目设定提交在仓库中，详见 `app/build.gradle.kts` 的说明）
- 密钥无法在换机后恢复：Keystore 密钥不随备份迁移，换手机需要重新填一次 API Key
- 只支持明文 HTTP 的本地 Ollama 地址；远程接口必须使用 `https://`

## 许可

MIT License，详见 [LICENSE](LICENSE)。角色形象源自 moonlab_studio 的「线条小狗」，本项目为个人学习 / 同人作品，商标与角色版权归原作者所有。
