<div align="center">

# 线条小狗 · 双角色版

<img src="docs/icon.png" width="110" alt="线条小狗图标" />

**一只住在手机桌面上的线条小狗** —— 马尔济斯与小金毛常驻桌面，与电脑版同款的 13 态 3D 动画（也可切回 2D 原画），
接入任意 OpenAI 兼容大模型就能陪你聊天。

[![Release](https://img.shields.io/github/v/release/16364/line-puppy-duo?label=Release&color=6750A4)](../../releases/latest)
[![CI](https://github.com/16364/line-puppy-duo/actions/workflows/android-ci.yml/badge.svg)](../../actions/workflows/android-ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](../../LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](../../)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-purple?logo=kotlin&logoColor=white)](../../)
[![API](https://img.shields.io/badge/API-26%20(min)-orange)](../../)

[下载 APK](../../releases/latest) · [使用说明](#安装) · [接入大模型](#配置模型) · [从源码构建](#从源码构建)

</div>

![双角色](docs/preview-rig.png)

---

## 这是什么

一款**原生 Android 桌面宠物**。两只狗住在你的桌面上，会呼吸、会眨眼、会自己散步、
会在你深夜还没睡的时候催你休息。接入一个大模型之后，它们就能真的听懂你说话。

- **原生实现** —— Kotlin · Coroutines · Flow · MVVM，零第三方图形库
- **主界面** —— Jetpack Compose（Material 3）
- **悬浮窗** —— 原生 `WindowManager` + `ForegroundService`（适配 Android 14+ `specialUse`）
- **3D 小狗** —— 与 Windows 版同款的 Unreal 渲染 13 态透明序列帧（`assets/3d/`，两只角色各 13 条）；「外观与行为」里的「使用 3D 小狗」默认开启，可一键切回 2D 原画
- **动画** —— 3D 序列帧 / 2D 原画双模式；2D 用纯 `Canvas` 绘制，形象直接使用原图抠出的透明底 PNG，逐像素不加改动，动画相位全程序化
- **依赖** —— 只有 OkHttp（SSE 流式）与 DataStore Preferences

## 桌宠能做什么

| 动作 | 触发 |
| --- | --- |
| 单击 | 本地卖萌 / 招牌动作 + 角色专属短句 |
| 双击 | 弹出悬浮聊天输入框 |
| 2 秒内 5 连击 | 晕乎乎 3 秒 |
| 长按 | 环形菜单：聊天 / 切换伙伴 / 喂食 / 摸摸头 / 睡觉 |
| 拖拽超过 10dp | 悬空晃腿，松手吸附屏幕边缘 |
| 空闲 30 秒 | 自主待机 / 漫步 / 睡觉（深夜更容易睡） |

- **13 态动画** —— 待机、漫步、开心、进食、睡觉、被拎起、说话、晕乎乎、招牌动作、蹦跳、转身、打招呼、大笑；3D 模式下播放真正的 3D 动作，2D 模式下由整体变换驱动
- **手绘涂鸦贴纸风** —— 开放式断线粗描边、平涂无渐变、头顶小圆耳、张嘴吐红舌；小白纯白举黄花，小金毛奶油色 `#E8C89A` + 珊瑚粉项圈
- **360ms 云朵烟雾变身** + 弹性登场
- **主动关心** —— 电量 < 20%、连续亮屏 45 分钟时主动冒泡
- **定时提醒** —— 按设定间隔生成一句关心话，弹气泡 + 系统通知

## 3D 小狗

手机版内置了与 Windows 版**完全同一套 3D 素材**：两只小狗在 Unreal 里绑好骨骼、做出 13 个状态的动作，
烘成透明底序列帧（每帧 192×192，横向排列，`sprites.json` 记录每条序列的帧数与循环时长）。

- 控制面板「桌宠 → 外观与行为」里有 **「使用 3D 小狗」** 开关，默认开启；切换立即生效并持久化，实时同步到桌面悬浮窗与控制面板的角色卡；
- 3D 模式下动作、呼吸都由序列帧本身承担，只保留切换角色时的 poof 缩放；影子与爱心 / 星星 / 音符 / Zzz 粒子仍由原引擎绘制；
- 序列帧与桌面版同为按需解码 + LRU 缓存（最多 4 条），切换状态时后台预热，减少主线程解码卡顿；
- 素材缺失或损坏时自动回退到 2D 原画，不会导致桌宠消失。

素材由 Windows 仓库的 `Unreal/Tools/rig` 流水线生成，复制到 `app/src/main/assets/3d/`。

## 两位小伙伴

| | 马尔济斯 | 小金毛 |
| --- | --- | --- |
| 性格 | 活泼 · 傲娇 · 爱撒娇 | 温柔 · 天然呆 · 暖男 |
| 一句话 | 率真活泼的小傲娇，最爱比心和粘着主人 | 温顺敦厚的大暖男，天然呆但包容力满分 |
| 招牌动作 | 双手抱起珊瑚红大爱心 | 单手举起粉玫瑰 |
| 说话语气 | 「汪呜！」「哼哼~」「比心！」 | 「汪~」「嘿嘿」「贴贴~」 |

两只狗共享同一套动作库，运行时可随时切换出战。

## 对话

- OpenAI 兼容 `POST {baseUrl}/chat/completions`，`stream: true`
- 自动补全常见服务的 `/v1` 路径
- 流式首部标签缓冲：`[HAPPY] [TALKING] [EAT] [SLEEP] [DIZZY] [SIGNATURE]` 等 10 种，标签被拆分也能正确识别
- 双角色独立 System Prompt + 设备时间 / 电量注入 + 最近 6 轮上下文
- 记忆模式可开关：关闭即每轮独立（无记忆）
- 手绘风气泡：上下自动翻转、左右边界钳制、随宠移动、打字机、5 秒淡出
- 焦点安全：桌宠窗口常驻 `FLAG_NOT_FOCUSABLE`，输入框单独窗口，关闭即释放焦点
- **聊天记录持久化** 到 DataStore，重启仍在，设置页可查看与清空

## 控制面板

- 双角色舞台卡片 + 实时 Canvas 预览
- 大小 50%–150%、透明度 30%–100%、自主漫步开关（实时同步到悬浮窗）
- 13 格动作预览
- API 配置：Base URL / API Key / Model / 双角色人设编辑 / 保存 / 测试连接（显示首字与总延迟）
- 「关于」页：App 介绍、角色档案、隐私说明、许可与源码链接
- 所有设置通过 DataStore 持久化

## 安装

从 [Releases](../../releases) 下载最新的 `LinePuppy-Duo-vX.Y.Z-release.apk` 安装。

首次启动需要授权：

1. **显示在其他应用上层**（悬浮窗）—— 必需
2. **通知权限**（Android 13+）—— 建议开启，用于前台服务通知

> v1.5.0 起 Release 为**正式签名的 release 包**（`app/release.jks` 自签名密钥），
> 不再是 debug 签名。升级安装时若提示签名冲突，先卸载旧版再装。此密钥仅用于
> 个人学习 / 同人试用，正式上架请替换为你自己的 keystore。

## 配置模型

进入应用 → **API 配置**：

| 服务商 | Base URL | Model 示例 |
| --- | --- | --- |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini` |
| DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` |
| Moonshot | `https://api.moonshot.cn/v1` | `moonshot-v1-8k` |
| OpenRouter | `https://openrouter.ai/api/v1` | `openai/gpt-4o-mini` |
| 本地 Ollama | `http://电脑IP:11434/v1` | `ollama list` 中的模型 |

**模型名必须与 Base URL 的服务商一致** —— 点选常用模型时会自动填好对应的地址。
测试连接失败时会显示真实 HTTP 状态与服务端返回，可长按复制。

> **API Key** 使用 Android Keystore 的 AES-GCM 密钥加密后存放在本机，不明文落盘，
> 也不会随备份迁移。远程接口必须使用 `https://`（明文 HTTP 会在发请求前被拒绝），
> 本地 Ollama 的 `http://` 地址不受影响。

## 从源码构建

要求 JDK 17、Android SDK 35、Gradle 8.9。

```bash
# 在项目根目录创建本机专用 local.properties
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew :app:assembleRelease      # 正式签名包，输出到 app/build/outputs/apk/release/
./gradlew :app:testDebugUnitTest   # 单元测试
./gradlew :app:lintDebug
```

仓库内置完整的 Gradle Wrapper，无需另行安装 Gradle。也可以用 Android Studio 直接打开项目同步。

### 自动构建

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

## 目录结构

```
app/src/main/java/com/linepuppy/app/
├── MainActivity.kt                 # Compose 控制面板
├── ui/MainViewModel.kt             # 配置读写 / 连接测试 / 聊天记录 / 动作预览
├── ui/overlay/
│   ├── LinePuppyView.kt            # 双角色 Canvas + 13 态动画 + 粒子
│   ├── PuppyBitmapRenderer.kt      # ★ 直接绘制原图抠图 PNG（当前形象真源）
│   ├── PuppyArtworkCache.kt        # 位图进程级缓存 + 预缩放 + 过滤采样
│   ├── PuppySpriteSet.kt           # ★ 3D 序列帧：清单解析 / 按需解码 / LRU 缓存
│   ├── PuppySpriteMath.kt          # 3D 取帧公式与设计空间落点（纯 Kotlin，可单测）
│   ├── SpeechBubbleView.kt         # 手绘气泡
│   ├── FloatingChatInputWindow.kt  # 焦点安全输入框
│   └── RadialMenuOverlay.kt        # 环形菜单
├── service/
│   ├── PetOverlayService.kt        # 前台服务 + 手势 + 对话编排
│   ├── AutonomousBehaviorScheduler.kt
│   └── DeviceStateMonitor.kt
├── data/
│   ├── SettingsDataStore.kt        # 设置（含记忆模式 / 定时提醒配置）
│   ├── ChatHistoryStore.kt         # ★ 聊天记录持久化（纯 Kotlin 编解码）
│   ├── model/{ApiConfig,ChatMessage,DefaultPersonas}.kt
│   ├── network/OpenAiSseClient.kt
│   └── repository/{ChatRepository,PhraseRepository}.kt
├── model/{PuppyCharacter,PuppyState,PuppyPalette}.kt
├── overlay/                        # 窗口权限、几何、触摸控制、点击状态机
└── secret/SecretBox.kt             # ★ Keystore AES-GCM 加密

app/src/main/assets/
├── 3d/                             # ★ 3D 序列帧：sprites.json + 26 条透明 PNG（与 Windows 版同源）
├── img/puppy_maltese.png           # 小白：原图抠图透明底（2D 原画）
├── img/puppy_retriever.png         # 小金毛：原图抠图透明底（2D 原画）
└── puppy_phrases.json              # 本地短语库

app/src/main/res/mipmap-*/          # 启动图标：抠图小白（v1.5.0）
app/release.jks                     # 自签名 release 密钥
```

## 已知限制

- Release 包使用仓库内自签名密钥，非应用商店级正式签名（`app/release.jks` 按个人项目设定提交在仓库中，详见 `app/build.gradle.kts` 的说明）
- 密钥无法在换机后恢复：Keystore 密钥不随备份迁移，换手机需要重新填一次 API Key
- 只支持明文 HTTP 的本地 Ollama 地址；远程接口必须使用 `https://`

## 版本历程

### v1.6.0 3D 小狗（当前版本）

| 项目 | 变更 |
| --- | --- |
| 3D 小狗 | 内置与 Windows 版**同一套** Unreal 渲染素材（`assets/3d/`，两只角色 × 13 态透明序列帧），13 个状态都是真正的 3D 动作 |
| 开关 | 控制面板「桌宠 → 外观与行为」新增「使用 3D 小狗」，默认开启，可一键切回 2D 原画；切换立即生效并持久化，实时同步到悬浮窗与角色卡 |
| 渲染 | 3D 模式下只保留切换角色时的 poof 缩放，2D 的呼吸缩放 / 状态整体变换 / 朝向翻转让位；影子与爱心、星星、音符、Zzz 粒子仍由原引擎绘制 |
| 性能 | 序列帧按需解码 + LRU 缓存（最多 4 条），切换状态时后台预热；3D 模式只在帧号前进时重绘，空闲不空转 |
| 兜底 | 素材缺失或损坏时自动回退 2D 原画，不会让桌宠消失 |
| 体积 | Release APK 从 2.8 MB 增加到约 17.3 MB（3D 素材占 14.4 MB） |
| 版本 | `versionName=1.6.0`、`versionCode=19` |

> 3D 整帧在 140 单位设计空间里宽 152 单位，最外侧约 4% 会被桌宠窗口裁掉
> （小金毛开心 / 晕晕时两侧爱心边缘会被切一点）——桌面版窗口与落点公式完全相同，
> 两端表现一致。

### v1.5.4 介绍界面重做

| 项目 | 变更 |
| --- | --- |
| 角色卡 | 补上人设：性格标签 chips、一句话性格、招牌动作、喜好与说话语气 |
| 关于页 | 新增「关于」Tab：App 介绍与版本号、两位角色的完整介绍、能做的事、隐私说明、角色形象版权、MIT 许可与源码链接 |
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

### v1.5.0 更多动画 + 正式签名 + 新图标

| 项目 | 变更 |
| --- | --- |
| 动画 | 9 态 → **13 态**，新增 `JUMP` 蹦跳 / `SPIN` 转身 / `WAVE` 打招呼 / `LAUGH` 大笑；单击随机触发，LLM 也可通过 `[JUMP][SPIN][WAVE][LAUGH]` 标签调用 |
| 实现方式 | 全部通过整体变换 + 星星粒子驱动，抠图原图逐像素不改动；新增四角星粒子 |
| 签名 | 弃用 debug 包，Release 改用 `app/release.jks` 正式签名的 `*-release.apk` |
| 图标 | 启动图标由矢量双头改为**抠图小白原图**，含各密度 mipmap + 自适应前景 + 单色层 |
| 版本 | `versionName=1.5.0`、`versionCode=15` |

### v1.3.2 原图抠图直用

放弃 SVG 描摹，改为**直接使用用户原始参考图，形象逐像素不改动**：

| 环节 | 实现 |
| --- | --- |
| 原图 | `tools/raw/` 保留用户上传的两张手绘贴纸图 |
| 抠图 | 墨线闭运算围成屏障 → 从边缘灌掉灰白棋盘格背景，白色身体完整保留 |
| 成品 | `assets/img/puppy_maltese.png`、`assets/img/puppy_retriever.png`（透明底） |
| 渲染 | `PuppyBitmapRenderer` 把原图等比缩放贴到 140 设计空间底部 |
| 动画 | `LinePuppyView` 的 tick / 变换 / 粒子 / 拖拽 / 翻转 / 变身**一行未改** |

> 原图自带表情、项圈、黄花、粉心、红舌，因此渲染层不再叠加任何程序化五官，
> 避免改变形象；只有 EAT 状态的饭碗作为场景道具保留。

### v1.3 / v1.3.1 SVG 几何真源 → 手绘贴纸重画（历史实现）

v1.3 曾把形象轮廓改为以 SVG 为唯一来源（`SvgPathParser` / `SvgPathLoader` /
`PuppyRigRenderer`），v1.3.1 按手绘参考图逐点描摹重画了 14 条轮廓。
该管线在 v1.3.2 之后已从代码中移除，当前形象真源是上文的抠图 PNG。

### v1.2 形象重设计

按三视图定稿重画双角色与全部动作：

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

> 这是 **2D 重绘，不是 3D 模型**：App 本身没有 3D 运行时，装不了
> glTF/FBX；三视图只作为造型标准（正/侧/背分别约束剪影、进深与脚底）。
> 真正的 3D 模型后来在 Windows 版的 Unreal 工程里完成，手机版通过同一套烘焙序列帧播放（见上文「3D 小狗」）。

## 许可

MIT License，详见 [LICENSE](LICENSE)。

角色形象源自 moonlab_studio 的「线条小狗」，本项目为个人学习 / 同人作品，
商标与角色版权归原作者所有。
