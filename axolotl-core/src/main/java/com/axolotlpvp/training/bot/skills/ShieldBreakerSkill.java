package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Grounded Axe shield break into a Sword/Axe punish hit (distinct from the
 * airborne STUN_SLAM): AXE_BREAK -> SWAP_PUNISH -> RESET.
 */
public final class ShieldBreakerSkill implements CombatSkill {

    private long startTick;
    private boolean axeHit;
    private long axeHitTick = -1;
    private boolean punishHit;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.SHIELD_BREAKER;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        return ctx.bot().isOnGround() && ctx.bot().getFallDistance() <= 1.5f
                && ctx.targetBlocking() && ctx.hasAxe()
                && ctx.dist() <= 4.2;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        axeHit = false;
        axeHitTick = -1;
        punishHit = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        double dist = ctx.dist();
        SkillSupport.aimChest(runtime, ctx.target());

        if (!axeHit) {
            if (runtime.swapToMaterial(type -> type.name().endsWith("_AXE"))) {
                runtime.lockHotbar();
                runtime.setMovementOverride(dist > 1.5 ? 1 : 0, 0, true, false, false);
                runtime.setModuleState("AXE_BREAK");
                if (dist <= 3.2) {
                    runtime.queueAttack();
                }
            }
            if (runtime.wasAttackExecutedLastTick()) {
                axeHit = true;
                axeHitTick = ctx.tick();
            }
            return;
        }

        // Immediate punish swap: Sword preferred, else Axe.
        boolean sword = ctx.hasSword();
        if (sword) {
            runtime.swapToMaterial(type -> type.name().endsWith("_SWORD"));
        } else if (ctx.hasAxe()) {
            runtime.swapToMaterial(type -> type.name().endsWith("_AXE"));
        }
        runtime.lockHotbar();
        runtime.setMovementOverride(dist > 1.15 ? 1 : 0, 0, true, false, false);
        runtime.setModuleState("SWAP_PUNISH");
        if (dist <= 3.3) {
            runtime.queueAttack();
        }
        if (runtime.wasAttackExecutedLastTick()) {
            punishHit = true;
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (!ctx.targetBlocking() && axeHit) {
            return true;
        }
        if (punishHit && ctx.tick() > axeHitTick + 2) {
            return true;
        }
        if (axeHit && ctx.tick() - axeHitTick > 18) {
            return true;
        }
        return ctx.tick() - startTick > 35 || ctx.dist() > 5.0;
    }

    @Override
    public int priorityHint() {
        return 72;
    }
}
