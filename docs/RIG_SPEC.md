# 线条小狗 · 美术与视觉规范

> 造型依据：用户提供的两张手绘贴纸参考图（小白举黄花 / 小金毛举双粉心）。
> 这是**手绘涂鸦风**：开放式断线粗描边、平涂无渐变、头顶两只小圆耳、
> 张嘴吐红舌；默认姿势就举着招牌道具。
>
> **边界说明**：本 App 是 **2D Canvas 应用，没有 3D 运行时**，无法加载
> glTF/FBX。参考图只作为**造型标准**：定主剪影、五官与道具坐标。真 3D 版
> 须另起工程，不与本 Canvas 渲染混用。

## 形象真源

当前形象**直接使用原图抠出的透明底 PNG**，逐像素不改动：

| 文件 | 内容 |
| --- | --- |
| `app/src/main/assets/img/puppy_maltese.png` | 马尔济斯（小白），252×258 |
| `app/src/main/assets/img/puppy_retriever.png` | 小金毛，257×228 |
| `app/src/main/assets/puppy_phrases.json` | 本地短语库（无 API 时的兜底台词） |

抠图流程见 `tools/cutout.py`：墨线闭运算围成屏障 → 从边缘灌掉灰白棋盘格背景，
白色身体完整保留。

渲染由 `ui/overlay/PuppyBitmapRenderer.kt` 负责，把 PNG 等比缩放贴到 140 设计
空间底部；`ui/overlay/PuppyArtworkCache.kt` 负责进程级缓存、预缩放到目标像素
并开启双线性过滤（避免高分屏锯齿）。`ui/overlay/LinePuppyView.kt` 只负责
13 态动画相位、整体变换与粒子，不含任何几何或颜色常量。

> 历史说明：v1.3 曾以 SVG 作为几何真源（`SvgPathParser` / `SvgPathLoader` /
> `PuppyRigRenderer`），v1.3.1 按参考图逐点描摹重画，v1.3.2 起改为直接使用抠图
> PNG。该 SVG 管线已从代码中移除。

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

## 2. 双角色差异

| 角色 | 色值 | 耳朵 | 尾巴 | 配饰 / 招牌 |
| --- | --- | --- | --- | --- |
| `MALTESE` 小白 | 纯白 `#FFFFFF` | 头顶两只小圆耳 | 左侧短弯钩 | 右前爪举一朵黄色五瓣花 `#F2D65C` |
| `GOLDEN_RETRIEVER` 小金毛 | 奶油色 `#E8C89A`（1.06x） | 头顶两只小圆耳 | 右侧短弯钩 | 珊瑚粉项圈 `#E86E7A` + 双手各举一颗粉爱心 `#F4A9AE` |

两者都是张嘴吐舌（舌 `#C84B4B`）、豆豆眼、无腮红。招牌道具是**默认姿势的
一部分**，每帧都在原图里；`SIGNATURE` 态额外给整体一个轻微脉冲缩放，让
13 态动画仍有区分。

## 3. 色板

色值常量定义在 `model/PuppyPalette.kt`（`PuppyPalette`）：

| 用途 | 色值 | 常量 |
| --- | --- | --- |
| 描边 / 眼睛 / 鼻头 | `#1E1E1E` | `OUTLINE` |
| 马尔济斯（小白） | `#FFFFFF` | `MALTESE` |
| 小金毛 | `#E8C89A` | `RETRIEVER` |
| 项圈 | `#E86E7A` | `COLLAR` |
| 粉爱心（小金毛招牌） | `#F4A9AE` | `HEART` / `ROSE` |
| 黄花（小白招牌） | 花瓣 `#F2D65C` / 花心 `#E0A93A` / 茎 `#6FA85F` / 叶 `#7DBE72` | `FLOWER` / `FLOWER_CENTER` / `STEM` / `LEAF` |
| 舌头 | `#C84B4B` | `TONGUE` |

## 4. 13 态动作适配

动画引擎（`LinePuppyView`）用整体变换 + 粒子表达所有姿态，抠图原图逐像素不改动：

| 状态 | 表现 |
| --- | --- |
| `IDLE` 待机 | 呼吸起伏、耳轻摆、侧尾轻摆、随机眨眼 |
| `WALK` 漫步 | 整体左右摆 + 上下轻颠 |
| `HAPPY` 开心 | 弯眼、耳摆、尾摆、飘落角色色爱心 |
| `EAT` 进食 | 整体前倾 + 身前食碗、音符粒子 |
| `SLEEP` 睡觉 | 整体压扁、闭眼、Zzz 粒子、耳静止 |
| `DRAGGED` 被拎起 | 整体上移 + 按拖拽速度倾斜、惊讶眼 |
| `TALKING` 说话 | 轻微上下浮动、耳高频轻摆 |
| `DIZZY` 晕乎乎 | 左右晃动 3 秒 |
| `SIGNATURE` 招牌 | 道具轻微脉冲缩放，整体轻倾；飘落角色色粒子 |
| `JUMP` 蹦跳 | 整体向上弹起并回落 |
| `SPIN` 转身 | 整体水平翻转 + 轻微缩放 |
| `WAVE` 打招呼 | 身体侧摆配合耳朵摆动 |
| `LAUGH` 大笑 | 身体大幅抖动 + 眼睛弯月 |

粒子颜色取自 `PuppyPalette`：小白 `FLOWER` 黄系（爱心粒子用 `HEART`），
小金毛 `HEART` 粉系。

## 5. 图标

启动图标为**抠图小白原图**：

| 文件 | 内容 |
| --- | --- |
| `res/drawable-nodpi/ic_launcher_foreground.png` | 抠图小白（自适应图标前景） |
| `res/drawable-nodpi/ic_launcher_monochrome.png` | 同形状纯剪影（Android 13+ 主题图标） |
| `res/drawable/ic_launcher_background.xml` | 奶油色 + 浅桃圆背景 |
| `res/mipmap-*/ic_launcher.png` | 各密度传统图标 |

## 6. 改形象的正确姿势

形象是**位图**，不是代码：

1. 改 `tools/raw/` 里的原图 → 跑 `tools/cutout.py` 重新抠图
2. 替换 `app/src/main/assets/img/puppy_*.png`
3. 跑 `tools/preview_icon.py` 检查图标裁切
4. 动画引擎无需改动 —— 呼吸 / 13 态变换 / 粒子 / 拖拽 / 变身全部是整体变换
