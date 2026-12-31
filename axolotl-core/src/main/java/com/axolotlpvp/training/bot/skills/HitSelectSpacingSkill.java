package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Hit-select spacing: micro S-tap / short delay to bait a whiff, then
 * sprint W-tap punish hit.
 */
public final class HitSelectSpacingSkill implements CombatSkill {

    private long startTick;
    private boolean tapped;
    private boolean hit;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.HIT_SELECT_SPACING;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        double dist = ctx.dist();
        return ctx.bot().isOnGround() && (ctx.hasSword() || ctx.hasAxe())
                && !ctx.targetBlocking() && dist >= 1.8 && dist <= 4.2;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        tapped = false;
        hit = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        double dist = ctx.dist();
        SkillSupport.aimChest(runtime, ctx.target());
        int strafe = (int) (((ctx.tick() / 5) % 2 == 0) ? 1 : -1);

        if (!tapped) {
            // Micro S-tap: back off briefly while strafing to bait the opponent.
            runtime.setMovementOverride(-1, strafe, false, false, false);
            runtime.setModuleState("S_TAP_BAIT");
            if (ctx.tick() - startTick >= 3 || dist > 3.0) {
                tapped = true;
            }
            return;
        }

        // Sprint W-tap punish.
        if (ctx.hasSword()) {
            runtime.swapToMaterial(type -> type.name().endsWith("_SWORD"));
        } else if (ctx.hasAxe()) {
            runtime.swapToMaterial(type -> type.name().endsWith("_AXE"));
        }
        runtime.lockHotbar();
        runtime.setMovementOverride(dist > 1.2 ? 1 : 0, strafe, true, false, false);
        runtime.setModuleState("W_TAP_PUNISH");
        if (dist <= 3.3) {
            runtime.queueAttack();
        }
        if (runtime.wasAttackExecutedLastTick()) {
            hit = true;
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (hit && ctx.tick() - startTick > 5) {
            return true;
        }
        return ctx.tick() - startTick > 22 || ctx.dist() > 5.0;
    }

    @Override
    public int priorityHint() {
        return 46;
    }
}
