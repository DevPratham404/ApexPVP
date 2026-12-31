package com.axolotlpvp.training.bot.skills;

import org.jetbrains.annotations.NotNull;

/** Stable identifiers for all 27 atomic macro-action combat skills. */
public enum CombatSkillId {
    // Original 9 skills (indices preserved for existing 9-class ONNX selectors).
    WIND_LAUNCH_SMASH,
    WIND_BURST_CHAIN,
    STUN_SLAM,
    PEARL_CATCH,
    LUNGE_SWAP,
    CREATE_SPACE,
    CRYSTAL_COMBO,
    RETREAT_HEAL,
    MELEE_NEUTRAL,
    // Mace / aerial / mobility tech.
    SPEAR_MACE,
    ELYTRA_MACE,
    PEARL_MACE,
    SAFE_PEARL_ESCAPE,
    // Shield / melee / spacing tech.
    SHIELD_BREAKER,
    HIT_SELECT_SPACING,
    ANTI_STUN_DROP,
    // Crystal / pearl-flash / anchor tech.
    PEARL_FLASH_COMBO,
    HIT_CRYSTAL,
    DTAP_CRYSTAL,
    ANCHOR_COMBO,
    // Cart / trap / utility tech.
    CART_COMBO,
    INSTA_CART,
    CROSSBOW_CART,
    WEB_TRAP_LAVA,
    WEB_EXPLOSIVE_TRAP,
    // Ranged / trident tech.
    BOW_CROSSBOW_PRESSURE,
    RIPTIDE_DIVE;

    /** Order used by the skill classifier / episode logger. */
    public static final CombatSkillId[] ORDERED = values();

    @NotNull
    public static CombatSkillId fromName(@NotNull String name) {
        return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
    }
}
