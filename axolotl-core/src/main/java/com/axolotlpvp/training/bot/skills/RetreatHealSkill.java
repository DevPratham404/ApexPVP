package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import com.axolotlpvp.training.bot.modules.SurvivalHealModule;
import org.jetbrains.annotations.NotNull;

/**
 * Retreat + heal macro action (Golden Apple / splash potion / soup) reusing
 * the existing {@link SurvivalHealModule} logic. Stops cleanly at full HP.
 */
public final class RetreatHealSkill implements CombatSkill {

    private final SurvivalHealModule delegate = new SurvivalHealModule();
    private long startTick;
    private boolean cancelled;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.RETREAT_HEAL;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        if (runtime.isConsuming()) {
            return true;
        }
        double hp = ctx.bot().getHealth();
        double max = HybridCombatRuntime.maxHealth(ctx.bot());
        if (hp >= max - 0.01 || hp >= 16.0) {
            return false;
        }
        return hp <= ctx.tier().healThreshold();
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        cancelled = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        if (runtime.shouldStopHealingConsume(ctx.bot())) {
            runtime.cancelHealConsume(ctx.bot());
            runtime.setModuleState("HEAL_CANCEL");
            cancelled = true;
            return;
        }
        delegate.tick(runtime);
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        double hp = ctx.bot().getHealth();
        double max = HybridCombatRuntime.maxHealth(ctx.bot());
        if (cancelled) {
            return true;
        }
        if (hp >= max - 0.01 && !ctx.runtime().isConsuming()) {
            return true;
        }
        if (hp >= 16.0 && !ctx.runtime().isConsuming()) {
            return true;
        }
        return ctx.tick() - startTick > 160;
    }

    @Override
    public int priorityHint() {
        return 100;
    }
}
