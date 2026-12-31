package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * Riptide Trident launch in water/rain toward or above the opponent, chaining
 * straight into a melee / Mace smash when applicable.
 */
public final class RiptideDiveSkill implements CombatSkill {

    private long startTick;
    private long launchTick = -1;
    private boolean launched;
    private boolean hit;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.RIPTIDE_DIVE;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        double dist = ctx.dist();
        return ctx.botInWaterOrRain() && ctx.hasTrident()
                && dist >= 1.5 && dist <= 16.0;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        launchTick = -1;
        launched = false;
        hit = false;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();

        if (!launched) {
            // Aim toward/above the opponent's upper body for the riptide launch.
            Location aim = target.getLocation().clone()
                    .add(0.0, target.getHeight() * 0.7 + 0.6, 0.0);
            runtime.setAimPoint(aim);
            if (!runtime.isHolding(Material.TRIDENT)) {
                if (!runtime.swapToMaterial(Material.TRIDENT)) {
                    return;
                }
            }
            ItemStack stack = bot.getInventory().getItemInMainHand();
            try {
                bot.startRiptideAttack(runtime.tier().spearChargeTicks(), 1.0f, stack);
            } catch (Throwable ignored) {
            }
            runtime.lockHotbar();
            runtime.setModuleState("RIPTIDE_LAUNCH");
            launched = true;
            launchTick = ctx.tick();
            return;
        }

        SkillSupport.aimChest(runtime, target);
        runtime.setModuleState("RIPTIDE_TRACK");
        if (dist <= 3.5) {
            if (ctx.hasMace() && (!bot.isOnGround() || bot.getFallDistance() > 0.2f)) {
                runtime.swapToMaterial(Material.MACE);
            } else if (ctx.hasSword() || ctx.hasAxe()) {
                runtime.swapToMeleeWeapon();
            }
            runtime.lockHotbar();
            runtime.setMovementOverride(dist > 1.2 ? 1 : 0, 0, true, false, false);
            if (dist <= 3.3) {
                runtime.queueAttack();
                runtime.setModuleState("CHAIN_SMASH");
                if (runtime.wasAttackExecutedLastTick()) {
                    hit = true;
                }
            }
        } else {
            runtime.setMovementOverride(1, 0, true, true, false);
        }
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        if (hit && ctx.tick() - launchTick > 4) {
            return true;
        }
        return ctx.tick() - startTick > 45
                || (launched && ctx.tick() - launchTick > 6 && ctx.bot().isOnGround());
    }

    @Override
    public int priorityHint() {
        return 44;
    }
}
