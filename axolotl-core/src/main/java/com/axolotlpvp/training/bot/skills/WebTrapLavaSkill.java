package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Cobweb / lava trap at the opponent's feet or chase path. If the bot itself
 * is trapped in cobweb/lava and carries a water bucket, it water-clears first.
 */
public final class WebTrapLavaSkill implements CombatSkill {

    private long startTick;
    private boolean acted;
    private long actedTick = -1;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.WEB_TRAP_LAVA;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (SkillSupport.isTrappedInWebOrLava(ctx) && ctx.hasWaterBucket()) {
            return true;
        }
        if (!ctx.hasCobweb() && !ctx.hasLavaBucket()) {
            return false;
        }
        double dist = ctx.dist();
        return dist >= 1.5 && dist <= 6.0;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        acted = false;
        actedTick = -1;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        SkillSupport.aimWithLead(runtime, target, 2.0, 0.0);

        if (SkillSupport.isTrappedInWebOrLava(ctx) && ctx.hasWaterBucket()) {
            runtime.setModuleState("WATER_CLEAR");
            if (runtime.swapToMaterial(Material.WATER_BUCKET)) {
                if (runtime.placeWaterAtFeet()) {
                    acted = true;
                    actedTick = ctx.tick();
                }
            }
            return;
        }
        if (acted) {
            runtime.setModuleState("PLACE_TRAP");
            return;
        }

        Material trap = ctx.hasCobweb() ? Material.COBWEB
                : (ctx.hasLavaBucket() ? Material.LAVA : null);
        if (trap == null) {
            return;
        }
        Block trapBlock = SkillSupport.findTrapBlock(runtime, bot, target);
        if (trapBlock == null) {
            if (ctx.tick() - startTick > 4) {
                acted = true;
                actedTick = ctx.tick();
            }
            runtime.setModuleState(trap == Material.COBWEB ? "PLACE_WEB" : "PLACE_LAVA");
            return;
        }
        if (trap == Material.LAVA) {
            if (runtime.swapToMaterial(Material.LAVA_BUCKET)) {
                boolean placed = runtime.placeBlockAt(trapBlock, Material.LAVA);
                if (placed) {
                    // PlaceBlockAt consumes the item as one; give the empty bucket back.
                    if (bot.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                        bot.getInventory().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.BUCKET));
                    }
                    acted = true;
                    actedTick = ctx.tick();
                    runtime.setModuleState("PLACE_LAVA");
                }
            }
        } else if (runtime.swapToMaterial(Material.COBWEB)) {
            if (runtime.placeBlockAt(trapBlock, Material.COBWEB)) {
                acted = true;
                actedTick = ctx.tick();
                runtime.setModuleState("PLACE_WEB");
            }
        }
        if (!acted) {
            runtime.setModuleState(trap == Material.COBWEB ? "PLACE_WEB" : "PLACE_LAVA");
        }
        runtime.setMovementOverride(dist > 4.0 ? 1 : 0, 0, false, false, false);
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return acted && ctx.tick() - actedTick >= 2 || ctx.tick() - startTick > 16;
    }

    @Override
    public int priorityHint() {
        return 38;
    }
}
