package com.apexpvp.training.bot.skills;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

/** Creates fresh per-episode instances of every atomic skill. */
public final class SkillRegistry {

    private static final Map<CombatSkillId, Supplier<CombatSkill>> FACTORIES =
            new EnumMap<>(CombatSkillId.class);

    static {
        FACTORIES.put(CombatSkillId.WIND_LAUNCH_SMASH, WindLaunchSmashSkill::new);
        FACTORIES.put(CombatSkillId.WIND_BURST_CHAIN, WindBurstChainSkill::new);
        FACTORIES.put(CombatSkillId.STUN_SLAM, StunSlamSkill::new);
        FACTORIES.put(CombatSkillId.PEARL_CATCH, PearlCatchSkill::new);
        FACTORIES.put(CombatSkillId.LUNGE_SWAP, LungeSwapSkill::new);
        FACTORIES.put(CombatSkillId.CREATE_SPACE, CreateSpaceSkill::new);
        FACTORIES.put(CombatSkillId.CRYSTAL_COMBO, CrystalComboSkill::new);
        FACTORIES.put(CombatSkillId.RETREAT_HEAL, RetreatHealSkill::new);
        FACTORIES.put(CombatSkillId.MELEE_NEUTRAL, MeleeNeutralSkill::new);
    }

    private SkillRegistry() {
    }

    @NotNull
    public static CombatSkill create(@NotNull CombatSkillId id) {
        Supplier<CombatSkill> supplier = FACTORIES.get(id);
        if (supplier == null) {
            throw new IllegalArgumentException("No skill registered for " + id);
        }
        return supplier.get();
    }

    /** Valid-action mask in {@link CombatSkillId#ORDERED} order. */
    public static boolean[] validMask(@NotNull BotContext ctx) {
        boolean[] mask = new boolean[CombatSkillId.ORDERED.length];
        for (int i = 0; i < mask.length; i++) {
            CombatSkill skill = create(CombatSkillId.ORDERED[i]);
            try {
                mask[i] = skill.canExecute(ctx);
            } catch (Throwable ignored) {
                mask[i] = false;
            }
        }
        return mask;
    }

    @Nullable
    public static CombatSkillId fromIndex(int index) {
        if (index < 0 || index >= CombatSkillId.ORDERED.length) {
            return null;
        }
        return CombatSkillId.ORDERED[index];
    }
}
