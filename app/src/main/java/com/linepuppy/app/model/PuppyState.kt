package com.linepuppy.app.model

/**
 * The nine animation states. State transitions are owned by LinePuppyView,
 * while user/autonomous triggers come from PetOverlayService.
 */
enum class PuppyState {
    IDLE,
    WALK,
    HAPPY,
    EAT,
    SLEEP,
    DRAGGED,
    TALKING,
    DIZZY,
    SIGNATURE,
}
