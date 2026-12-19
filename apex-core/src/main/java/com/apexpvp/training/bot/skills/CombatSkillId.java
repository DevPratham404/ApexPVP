package com.apexpvp.training.bot.skills;

import org.jetbrains.annotations.NotNull;

/** Stable identifiers for the atomic macro-action combat skills. */
public enum CombatSkillId {
    WIND_LAUNCH_SMASH,
    WIND_BURST_CHAIN,
    STUN_SLAM,
    PEARL_CATCH,
    LUNGE_SWAP,
    CREATE_SPACE,
    CRYSTAL_COMBO,
    RETREAT_HEAL,
    MELEE_NEUTRAL;

    /** Order used by the skill classifier / episode logger. */
    public static final CombatSkillId[] ORDERED = values();

    @NotNull
    public static CombatSkillId fromName(@NotNull String name) {
        return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
    }
}
