package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Offensive high-ground pearl into a falling Mace smash when Wind Charges are
 * unavailable: THROW_PEARL_UP -> AIR_TRACK -> MACE_SMASH.
 */
public final class PearlMaceSkill implements CombatSkill {

    private long startTick;
    private long throwTick = -1;
    private boolean hit;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.PEARL_MACE;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.hasPearl() || !ctx.hasMace()) {
            return false;
        }
        if (!ctx.runtime().canThrowAggressivePearl()) {
            return false;
        }
        if (ctx.botHealth() < 12.0 && !ctx.runtime().hasOffhandTotem()) {
            return false;
        }
        boolean windReady = ctx.hasWindCharge() && !ctx.runtime().isWindChargeOnCooldown();
        if (windReady) {
            return false;
        }
        return ctx.dist() >= 4.5 && ctx.dist() <= 14.0;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        throwTick = -1;
        hit = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();

        if (throwTick < 0) {
            if (!runtime.swapToMaterial(Material.ENDER_PEARL)) {
                return;
            }
            Location aim = target.getLocation().clone().add(0.0, 1.8, 0.0);
            runtime.setAimPoint(aim);
            if (runtime.throwPearlAt(aim, HybridCombatRuntime.PearlIntent.PEARL_MACE)) {
                throwTick = ctx.tick();
                runtime.setModuleState("THROW_PEARL_UP");
            }
            return;
        }

        if (ctx.tick() - throwTick <= 2) {
            runtime.setMovementOverride(0, 0, false, false, false);
            runtime.setModuleState("AIR_TRACK");
            return;
        }

        SkillSupport.aimChest(runtime, target);
        if (ctx.hasMace() && !runtime.isHolding(Material.MACE)) {
            runtime.swapToMaterial(Material.MACE);
        }
        runtime.lockHotbar();
        runtime.setMovementOverride(dist > 1.2 ? 1 : 0, 0, true, false, false);
        boolean descending = bot.getVelocity().getY() <= 0.05 || bot.isOnGround();
        if (dist <= 3.4 && (!bot.isOnGround() || bot.getFallDistance() > 0.2f)
                && (descending || bot.getFallDistance() > 1.5f)) {
            runtime.queueAttack();
            runtime.setModuleState("MACE_SMASH");
            if (runtime.wasAttackExecutedLastTick()) {
                hit = true;
            }
        } else {
            runtime.setModuleState("AIR_TRACK");
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (throwTick < 0) {
            return ctx.tick() - startTick > 3;
        }
        if (hit && ctx.tick() - throwTick > 4) {
            return true;
        }
        return ctx.tick() - throwTick > 50 || ctx.tick() - startTick > 60;
    }

    @Override
    public int priorityHint() {
        return 53;
    }
}
