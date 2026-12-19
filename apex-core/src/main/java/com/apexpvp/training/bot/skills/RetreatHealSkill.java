package com.apexpvp.training.bot.skills;

import com.apexpvp.training.bot.HybridCombatRuntime;
import com.apexpvp.training.bot.modules.SurvivalHealModule;
import org.jetbrains.annotations.NotNull;

/**
 * Retreat + heal macro action (Golden Apple / splash potion / soup) reusing
 * the existing {@link SurvivalHealModule} logic. Stops cleanly at full HP.
 */
public final class RetreatHealSkill implements CombatSkill {

    private final SurvivalHealModule delegate = new SurvivalHealModule();
    private long startTick;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.RETREAT_HEAL;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        double hp = ctx.bot().getHealth();
        double max = HybridCombatRuntime.maxHealth(ctx.bot());
        if (hp >= max - 0.01 && !runtime.isConsuming()) {
            return false;
        }
        return hp <= ctx.tier().healThreshold() || runtime.isConsuming() || ctx.hasHealingItem();
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        delegate.tick(ctx.runtime());
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        double hp = ctx.bot().getHealth();
        double max = HybridCombatRuntime.maxHealth(ctx.bot());
        if (hp >= max - 0.01 && !ctx.runtime().isConsuming()) {
            return true;
        }
        return ctx.tick() - startTick > 160;
    }

    @Override
    public int priorityHint() {
        return 100;
    }
}
