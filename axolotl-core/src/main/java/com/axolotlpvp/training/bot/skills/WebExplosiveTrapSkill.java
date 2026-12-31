package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Cobweb into an explosive finisher: PLACE_WEB at the target's feet/path,
 * then hand off immediately to ANCHOR_COMBO / CRYSTAL_COMBO / INSTA_CART.
 */
public final class WebExplosiveTrapSkill implements CombatSkill {

    private long startTick;
    private boolean placed;
    private long placedTick = -1;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.WEB_EXPLOSIVE_TRAP;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        double dist = ctx.dist();
        if (dist < 2.5 || dist > 5.5 || !ctx.hasCobweb()) {
            return false;
        }
        boolean explosive = (ctx.runtime().capabilities().crystals()
                && ((ctx.hasObsidianLike() && ctx.hasEndCrystal())
                || (ctx.hasRespawnAnchor() && ctx.hasGlowstone())))
                || (ctx.runtime().capabilities().carts()
                && ctx.hasRail() && ctx.hasTntMinecart()
                && (ctx.hasFlintAndSteel() || ctx.hasFireCharge() || ctx.hasArrow()));
        return explosive;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        placed = false;
        placedTick = -1;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        if (placed) {
            runtime.setMovementOverride(0, 0, false, false, false);
            runtime.setModuleState("HANDOFF_EXPLOSIVE");
            return;
        }
        SkillSupport.aimWithLead(runtime, target, 2.0, 0.0);
        Block webBlock = SkillSupport.findTrapBlock(runtime, bot, target);
        if (webBlock != null && runtime.swapToMaterial(Material.COBWEB)
                && runtime.placeBlockAt(webBlock, Material.COBWEB)) {
            placed = true;
            placedTick = ctx.tick();
            runtime.setModuleState("PLACE_WEB");
            return;
        }
        runtime.setModuleState("PLACE_WEB");
        runtime.setMovementOverride(ctx.dist() > 4.0 ? 1 : 0, 0, false, false, false);
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return placed && ctx.tick() - placedTick >= 1 || ctx.tick() - startTick > 8;
    }

    @Override
    public int priorityHint() {
        return 50;
    }
}
