package com.linepuppy.app.overlay

import com.linepuppy.app.model.PuppyCharacter

/**
 * 渲染接缝：第二阶段的 Canvas 引擎、Lottie 或帧动画渲染器实现这个接口即可替换，
 * 不需要改 WindowManager 与手势逻辑。
 */
interface PetVisualSurface {
    /** 切换出战角色。Phase 1 直接重绘；Phase 2 在这里接入 Poof 变身动画。 */
    fun setCharacter(character: PuppyCharacter)
    fun setVisualState(state: PetVisualState)
    /** v1.5.2: collapse into a small side tab; renderers may no-op. */
    fun setCollapsed(collapsed: Boolean) = Unit
    fun release()
}

enum class PetVisualState {
    IDLE,
    DRAGGED,
}
