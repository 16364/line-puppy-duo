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
    // v1.5.0: four extra animations. The artwork is a flat cutout, so these
    // are expressed purely through whole-body transforms + particles.
    JUMP,
    SPIN,
    WAVE,
    LAUGH,
}
