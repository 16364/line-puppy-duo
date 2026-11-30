# 线条小狗 · 共享骨骼与比例规范

两只角色共用 `model/PuppyRig.kt` 的骨骼层级与 `ui/overlay/PuppyRigRenderer.kt` 的绘制实现，切换角色时动作库、特效挂点和表情状态全部复用。

## 1. 通用比例（H = 100 design units）

| 项目 | 数值 |
| --- | --- |
| 总身高 H | 100（地面 y=126，头顶 y=26） |
| 头最大宽 : 肩宽 | 1.00 : 1.05（56 : 58.8） |
| 五官区 | 头部正面偏下 45%–60% |
| 眼距 | 12.7（约 2.2 × 单眼直径 5.8） |
| 鼻头 | 双眼连线下方 0.5 眼径（y=61） |
| 嘴巴宽度 | 12（与眼距基本一致） |
| 四肢 | 圆角胶囊，长度 25，无分趾 |
| 尾巴根 | 臀部下沿 y=101（约 25% H 处） |

## 2. 双角色差异

| 角色 | 缩放 | 轮廓 | 耳朵 | 尾巴 / 配饰 |
| --- | --- | --- | --- | --- |
| `MALTESE` | 1.00x | 低频正弦云朵波浪（`0.05 × cos(7θ)`） | 头顶 10 / 2 点方向，短厚圆耳（约头高 33%） | 上翘云朵尾；无项圈 |
| `GOLDEN_RETRIEVER` | 1.06x | 光滑梨形 | 太阳穴 9 / 3 点方向，长垂耳（约头高 50%） | 钝头短棒尾；珊瑚红闭合项圈 + 深色边缘 |

## 3. 色板

| 用途 | 色值 |
| --- | --- |
| 描边 / 眼睛 / 鼻头 | `#1E1E1E` |
| 马尔济斯 | `#FFFFFF`（暗部 `#F0F2F5`） |
| 小金毛 | `#DEB682`（暗部 `#C99E67`） |
| 项圈 | `#E57373` |
| 腮红 / 舌头 / 爱心 | `#FFB6C1`（腮红 60% 透明） |

描边宽度固定为头宽的 3%（`56 × 0.03 ≈ 1.68` design units），全部 `ROUND` cap/join；着色为 Unlit + 双色阶内侧暗部，无高光、无金属度。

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

- 骨骼枚举与枢轴：`model/PuppyRig.kt`
- 渲染器：`ui/overlay/PuppyRigRenderer.kt`
- 表情：`EyeState` 支持 `DOT / HAPPY / SURPRISED / SLEEP / DIZZY`；`MouthState` 支持 `W / TALK / BLEP`
- 马尔济斯的短耳并入云朵剪影，避免白色耳朵在白色头部上出现分离描边；小金毛长耳单独绘制并带阻尼摆动。
- 特效挂点 `C_FX_HeadSocket` 对应粒子出生区域；爱心、Zzz、音符仍由 `LinePuppyView` 粒子池生成。

## 5. 图标

`res/drawable/ic_launcher_foreground.xml` 是双狗头像：小金毛在左（长耳、红项圈），马尔济斯在右（云朵头、短耳、粉腮红）。
背景使用 `ic_launcher_background.xml` 的奶油色 + 浅桃色圆；Android 13+ 使用 `mipmap-anydpi-v33` 的 monochrome 剪影。
