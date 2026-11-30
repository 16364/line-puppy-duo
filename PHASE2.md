# 第二阶段：双角色 Canvas 动画引擎

## 文件职责

| 文件 | 职责 |
|---|---|
| `model/PuppyCharacter.kt` | 双角色枚举、持久化名、颜色/缩放基础配置 |
| `model/PuppyState.kt` | 9 种动作状态枚举 |
| `ui/overlay/LinePuppyView.kt` | 140dp Canvas 视图、双角色绘制、粒子、9 态动画、Poof 变身 |
| `service/AutonomousBehaviorScheduler.kt` | 30 秒无交互后的 8–15 秒随机调度、深夜睡眠权重、低电量回调 |
| `service/PetOverlayService.kt` | 前台服务、WindowManager、手势联动、漫步移动、变身入口 |

## 动画架构

- 一个 `ValueAnimator`（无限循环）驱动每帧 `tick()`，`invalidate()` 后由 `onDraw()` 纯渲染。
- `onDraw()` 不创建任何 `Paint`/`Path`/`RectF`；路径在 `init` 构建，粒子使用预分配数组。
- 设计画布固定 140×140，地面线 y=126；顶部 0–34 留给比心、爱心、Zzz、音符和星星。
- Maltese 云朵轮廓用 96 个调制半径采样点，再用 `quadTo` 过中点平滑；Golden 使用圆润椭圆 + 长垂耳。
- 所有状态叠加呼吸缩放与随机眨眼；睡眠时呼吸周期变慢。
- 耳朵使用阻尼弹簧 `earSpring` 跟随目标角度，产生惯性摆动。

## 状态触发

| 触发 | 状态 |
|---|---|
| 初始 | `IDLE` |
| 单击 | `HAPPY` / `SIGNATURE` 随机（Maltese 偏比心，Golden 偏摇尾） |
| 2 秒内 ≥5 次点击 | `DIZZY` 3 秒 |
| 长按 550ms | 切换角色并触发 Poof，随后 `SIGNATURE` |
| 拖动 >10dp | `DRAGGED`，松手回 `IDLE` 并吸附侧边 |
| 自主调度 | `IDLE` / `WALK` / `SLEEP` |
| 未来第三阶段 | `TALKING`（`startTalking()` / `stopTalking()` 已预留） |
| 未来动作预览 | `EAT`（`playState(EAT)`） |

## Poof 变身

- `switchCharacter(new)` 立即启动 360ms 过渡。
- 0–180ms：9 团白色烟雾从中心扩散，旧角色仍可见。
- 180ms：`currentCharacter` 切换，烟雾仍覆盖。
- 180–360ms：新角色以 `OvershootInterpolator` 弹性放大，烟雾淡出。
- 360ms：自动进入 `SIGNATURE` 招牌动作。

## 自主调度

- `PetOverlayService` 维护 `lastInteractionMs`；超过 30 秒才允许自主切换。
- 调度器每 8–15 秒检查一次；当前处于 `DRAGGED` / `TALKING` 或变身中时跳过。
- 23:00–06:00：`SLEEP` 权重 70%，`IDLE` 20%，`WALK` 10%；白天 40/40/20。
- 低电量 <20% 通过 `onAutonomousBubbleEvent("LOW_BATTERY")` 通知；第三阶段替换为头顶气泡，本阶段用 Toast 验证。

## 构建验证

- `assembleDebug` 成功，版本 `0.3.0-phase2` / `versionCode 4`
- `testDebugUnitTest` 11/11 通过（5 几何 + 3 角色 + 3 调度决策）
- `lintDebug` 0 error，仅依赖版本提示
- 合并清单服务为 `.service.PetOverlayService`，`foregroundServiceType=specialUse`
