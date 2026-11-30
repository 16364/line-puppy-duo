# 线条小狗 · v1.3.1 共享骨骼与视觉规范

> 造型依据：用户提供的两张手绘贴纸参考图（小白举黄花 / 小金毛举双粉心）。
> 这是**手绘涂鸦风**：开放式断线粗描边、平涂无渐变、头顶两只小圆耳、
> 张嘴吐红舌；默认姿势就举着招牌道具。
>
> **边界说明**：本 App 是 **2D Canvas 应用，没有 3D 运行时**，无法加载
> glTF/FBX。参考图只作为**造型标准**：定主剪影、五官与道具坐标。所有姿态
> 共用同一套骨骼枢轴，保证 9 态动画仍是同一只狗。真 3D 版须另起工程。

两只角色共用 `model/PuppyRig.kt` 的比例/色板/骨骼与
`ui/overlay/PuppyRigRenderer.kt` 的绘制实现；`ui/overlay/LinePuppyView.kt`
只负责 9 态动画相位、整体变换与粒子，不含任何几何或颜色常量。
视觉 QA 镜像：`tools/preview_rig.py` → `docs/preview-rig.png`。

## 1. 通用比例（140×140 画布，地面 y≈126–129）

| 项目 | 数值 |
| --- | --- |
| 设计空间 | 140×140，头身一体壳体约 y=20–129 |
| 头宽 : 体宽 | 约 66 : 68（圆胖、头身几乎等宽） |
| 五官区 | 面部中央，眼 y≈55、鼻 y≈57、张嘴 y≈61–73 |
| 眼距 / 眼径 | 12.7 / 4.8（豆豆眼） |
| 耳朵 | 头顶两只**小圆耳**（约耳高 22），随 `earSpring` 轻摆 |
| 四肢 | 两条短脚并入壳体，中间 U 形缺口；手臂举道具 |
| 尾巴 | 侧面短手绘弯钩（小白在左、小金毛在右），随尾骨摆动 |
| 描边 | 手绘粗线 ≈3.0 design units，开放式（头顶故意留缺口），全 `ROUND` |
| 着色 | **平涂无渐变**（贴纸参考是 unlit flat colour），无高光、无金属度 |

**单一连续壳体**：头、身体、两条脚与 U 形缺口是**一条 Path**，但刻意保持
**开放**（起点 70,25 / 终点 64,26）：填充时自动闭合成实心，描边时头顶留下
一道小缺口，模拟手绘断线感。

## 2. 双角色差异

| 角色 | 色值 | 耳朵 | 尾巴 | 配饰 / 招牌 |
| --- | --- | --- | --- | --- |
| `MALTESE` 小白 | 纯白 `#FFFFFF` | 头顶两只小圆耳 | 左侧短弯钩 | 右前爪举一朵黄色五瓣花 `#F2D65C` |
| `GOLDEN_RETRIEVER` 小金毛 | 奶油色 `#E8C89A`（1.06x） | 头顶两只小圆耳 | 右侧短弯钩 | 珊瑚粉项圈 `#E86E7A` + 双手各举一颗粉爱心 `#F4A9AE` |

两者都是张嘴吐舌（舌 `#C84B4B`）、豆豆眼、无腮红。招牌道具是**默认姿势的
一部分**，每帧都绘制（不再只在 `SIGNATURE` 态出现）；`SIGNATURE` 态额外给
道具一个轻微脉冲缩放，让 9 态动画仍有区分。

### 2.1 SVG 几何真源（v1.3.1，共 19 条 path）

静态轮廓的唯一来源是 `app/src/main/assets/svg/puppy_rig.svg`，坐标即上文
140×140 设计空间：

| id | 含义 |
| --- | --- |
| `body` | 头 + 身 + 两脚 + U 缺口的单一开放壳体（头顶留缺口） |
| `ear_left` / `ear_right` | 头顶两只小圆耳（共用） |
| `tail_left` / `tail_right` | 侧面短弯钩尾（小白左 / 小金毛右） |
| `nose` / `mouth` / `tongue` | 黑鼻、张开嘴、红舌 |
| `collar` | 珊瑚粉项圈带（仅小金毛绘制） |
| `arm_flower` / `flower_stem` / `flower_leaf_left` / `flower_leaf_right` / `flower_bloom` / `flower_center` | 小白举花：举臂、茎、双叶、五瓣花、花心 |
| `arm_heart_left` / `arm_heart_right` / `heart_left` / `heart_right` | 小金毛举双心：双臂与两颗爱心 |

- 运行时：`SvgPathParser` 把 `d` 解析成 `Path`，`SvgPathLoader` 按 id 供给
  `PuppyRigRenderer`；解析支持 M/L/H/V/C/S/Q/T/Z 命令。
- 不在 SVG 内的图元：眼睛（随状态变形）、食盆、眩晕螺旋——随动画状态变化，
  继续在渲染器里程序化绘制。
- 改形象：编辑 SVG 的 `d` 即可，App 与 `tools/preview_rig.py` 预览同时更新；
  动画引擎（`LinePuppyView`）无需改动。

## 3. 色板

| 用途 | 色值 |
| --- | --- |
| 描边 / 眼睛 / 鼻头 | `#1E1E1E` |
| 马尔济斯（小白） | `#FFFFFF` |
| 小金毛 | `#E8C89A` |
| 项圈 | `#E86E7A` |
| 粉爱心（小金毛招牌） | `#F4A9AE` |
| 黄花（小白招牌） | 花瓣 `#F2D65C` / 花心 `#E0A93A` / 茎 `#6FA85F` / 叶 `#7DBE72` |
| 舌头 | `#C84B4B` |

## 4. 共享骨骼

```
C_Root
└── C_Pelvis
    ├── C_Spine
    │   └── C_Head
    │       ├── L_Ear_01 → L_Ear_02
    │       ├── R_Ear_01 → R_Ear_02
    │       ├── C_Face_Ctrl
    │       └── C_FX_HeadSocket
    ├── C_Collar
    ├── C_Tail_01 → C_Tail_02
    ├── L_Arm_01 → L_Arm_02
    ├── R_Arm_01 → R_Arm_02
    ├── L_Leg_01 → L_Leg_02
    └── R_Leg_01 → R_Leg_02
```

- 骨骼枚举与枢轴：`model/PuppyRig.kt`（v1.2 起耳根在头顶、腿减为两条）
- 渲染器：`ui/overlay/PuppyRigRenderer.kt`
- 表情：`EyeState` = `DOT / HAPPY / SURPRISED / SLEEP / DIZZY`；
  `MouthState` = `W / TALK / BLEP`；默认张嘴吐舌，`TALK` 时张合
- 特效挂点 `C_FX_HeadSocket` 对应粒子出生区域

## 5. 绘制顺序（决定层次）

1. 侧面手绘尾（下层，随尾骨摆动）
2. 两只头顶圆耳（下层，随 `earSpring` 摆动）
3. 单一壳体：填充 → 描边（头顶留断线缺口）
4. 项圈（仅小金毛，深色边 + 粉色两层）
5. 招牌道具（默认每帧绘制）：小白举黄花 / 小金毛举双粉心
6. 五官（豆豆眼、黑鼻、张嘴吐红舌；无腮红）
7. 进食碗（`EAT` 态）

## 6. 9 态动作适配

动画引擎（`LinePuppyView`）的相位/变换/粒子逻辑未改动，仍是下表表现；
视觉层换成手绘贴纸形象：

| 状态 | 表现 |
| --- | --- |
| `IDLE` 待机 | 呼吸起伏、耳轻摆、侧尾轻摆、随机眨眼 |
| `WALK` 漫步 | 整体左右摆 + 上下轻颠（短脚靠整体变换表达） |
| `HAPPY` 开心 | 弯眼、耳摆、尾摆、飘落角色色爱心 |
| `EAT` 进食 | 整体前倾 + 身前食碗、音符粒子 |
| `SLEEP` 睡觉 | 整体压扁、闭眼、Zzz 粒子、耳静止 |
| `DRAGGED` 被拎起 | 整体上移 + 按拖拽速度倾斜、惊讶眼 |
| `TALKING` 说话 | 张合嘴、轻微上下浮动、耳高频轻摆 |
| `DIZZY` 晕乎乎 | 螺旋眼、左右晃动 3 秒 |
| `SIGNATURE` 招牌 | 道具轻微脉冲缩放（小白黄花 / 小金毛双粉心），整体轻倾；飘落角色色粒子 |

粒子颜色取自 `PuppyPalette`：小白 `FLOWER` 黄系（爱心粒子用 `HEART`），
小金毛 `HEART` 粉系。

## 7. 图标

`res/drawable/ic_launcher_foreground.xml` 为双狗头像：小金毛在左
（奶油色 + 两小圆耳 + 粉项圈 + 吐舌）、小白在右（纯白 + 两小圆耳 + 吐舌），
均为圆头 + 手绘粗描边。`ic_launcher_monochrome.xml` 为同形状纯剪影（Android
13+ 主题图标）。背景沿用奶油色 + 浅桃圆。
