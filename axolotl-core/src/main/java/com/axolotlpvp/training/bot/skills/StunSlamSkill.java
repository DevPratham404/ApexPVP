package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Falling shield stun-slam: swap to Axe to break the shield, then swap back
 * to Mace for the smash before landing.
 */
public final class StunSlamSkill implements CombatSkill {

    private boolean axeSwung;
    private long axeTick;
    private long startTick;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.STUN_SLAM;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        return ctx.hasAxe() && ctx.hasMace()
                && ctx.bot().getFallDistance() > 1.5f
                && ctx.targetBlocking()
                && ctx.dist() <= 4.2;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        axeSwung = false;
        axeTick = -1;
        startTick = ctx.tick();
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        double dist = ctx.dist();
        runtime.setAimPoint(ctx.target().getLocation().clone()
                .add(0.0, ctx.target().getHeight() * 0.5, 0.0));

        if (!axeSwung) {
            if (ctx.tick() - startTick > 8) {
                // Missed the window; give up so selector can re-plan.
                axeSwung = true;
                axeTick = startTick;
                return;
            }
            if (runtime.swapToMaterial(type -> type.name().endsWith("_AXE"))) {
                runtime.lockHotbar();
                runtime.setMovementOverride(dist > 1.15 ? 1 : 0, 0, true, false, false);
                if (dist <= 3.2) {
                    runtime.queueAttack();
                }
            }
            if (runtime.wasAttackExecutedLastTick()) {
                axeSwung = true;
                axeTick = ctx.tick();
            }
            return;
        }

        // Swap straight back to Mace and smash while still falling.
        if (runtime.hasMaterial(Material.MACE) && !runtime.isHolding(Material.MACE)) {
            runtime.swapToMaterial(Material.MACE);
        }
        runtime.lockHotbar();
        runtime.setMovementOverride(dist > 1.15 ? 1 : 0, 0, true, false, false);
        boolean descending = bot.getVelocity().getY() <= 0.05 || bot.isOnGround();
        if (bot.getFallDistance() > 1.5f && dist <= 3.2 && descending) {
            runtime.queueAttack();
            runtime.setModuleState("SMASH");
        } else {
            runtime.setModuleState("SWAP_BACK");
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (!axeSwung) {
            return false;
        }
        return ctx.bot().isOnGround() || ctx.tick() - axeTick > 28 || ctx.tick() - startTick > 45;
    }

    @Override
    public int priorityHint() {
        return 80;
    }
}
