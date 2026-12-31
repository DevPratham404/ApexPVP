package com.axolotlpvp.training.bot.skills;

import com.axolotlpvp.training.bot.HybridCombatRuntime;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Pre-loaded crossbow + TNT Minecart tech: LOAD_CROSSBOW -> PLACE_RAIL ->
 * PLACE_CART -> SWAP_SHOOT_CART -> BACKSTEP_SHIELD -> RESET.
 */
public final class CrossbowCartSkill implements CombatSkill {

    private long startTick;
    private long phaseTick = -1;
    private long loadStartTick = -1;
    private int phase; // 0 load, 1 rail, 2 cart, 3 shoot, 4 backstep/detonate, 5 done
    @Nullable
    private Block railBlock;
    @Nullable
    private ExplosiveMinecart cart;

    @Override
    @NotNull
    public CombatSkillId id() {
        return CombatSkillId.CROSSBOW_CART;
    }

    @Override
    public boolean canExecute(@NotNull BotContext ctx) {
        if (!ctx.runtime().capabilities().carts()) {
            return false;
        }
        double dist = ctx.dist();
        return ctx.hasCrossbow() && ctx.hasArrow()
                && ctx.hasRail() && ctx.hasTntMinecart()
                && dist >= 4.0 && dist <= 7.5;
    }

    @Override
    public void start(@NotNull BotContext ctx) {
        startTick = ctx.tick();
        phaseTick = -1;
        loadStartTick = -1;
        phase = 0;
        railBlock = null;
        cart = null;
    }

    @Override
    public void tick(@NotNull BotContext ctx) {
        HybridCombatRuntime runtime = ctx.runtime();
        Player bot = ctx.bot();
        Player target = ctx.target();
        double dist = ctx.dist();
        int gap = runtime.tier().comboSwapGapTicks();
        SkillSupport.aimWithLead(runtime, target, SkillSupport.leadTicks(dist), 0.2);

        if (phase == 0) {
            runtime.setModuleState("LOAD_CROSSBOW");
            runtime.setMovementOverride(dist > 5.0 ? 1 : 0, 0, false, false, false);
            // Keep an already-charged crossbow loaded, otherwise pre-charge it.
            if (bot.hasActiveItem() && bot.getActiveItem() != null
                    && bot.getActiveItem().getType() == Material.CROSSBOW) {
                runtime.clearActiveItem();
                phase = 1;
                phaseTick = ctx.tick();
                return;
            }
            if (loadStartTick < 0) {
                if (runtime.swapToMaterial(Material.CROSSBOW)) {
                    runtime.startUsingMainHand();
                    runtime.lockHotbar();
                    loadStartTick = ctx.tick();
                }
                return;
            }
            runtime.lockHotbar();
            int chargeTicks = runtime.tier().crossbowLoadTicks();
            if (ctx.tick() - loadStartTick >= chargeTicks) {
                // Finish the use without firing so the crossbow stays loaded.
                runtime.clearActiveItem();
                phase = 1;
                phaseTick = ctx.tick();
            }
            return;
        }

        if (phase == 1) {
            runtime.setModuleState("PLACE_RAIL");
            railBlock = railBlock != null && railBlock.getType() == Material.RAIL
                    ? railBlock : SkillSupport.findPlacementBlock(runtime, bot, target);
            if (railBlock == null) {
                if (ctx.tick() - phaseTick > 6) phase = 5;
                return;
            }
            if (runtime.swapToMaterial(Material.RAIL)
                    && runtime.placeBlockAt(railBlock, Material.RAIL)) {
                phase = 2;
                phaseTick = ctx.tick();
            } else if (ctx.tick() - phaseTick > 8) {
                phase = 5;
            }
            return;
        }

        if (phase == 2) {
            runtime.setModuleState("PLACE_CART");
            if (ctx.tick() - phaseTick < gap) {
                return;
            }
            if (railBlock != null && runtime.swapToMaterial(Material.TNT_MINECART)) {
                cart = runtime.spawnMinecartOn(railBlock);
                if (cart != null) {
                    runtime.consumeHeldOne();
                    phase = 3;
                    phaseTick = ctx.tick();
                    return;
                }
            }
            if (ctx.tick() - phaseTick > gap + 8) {
                phase = 5;
            }
            return;
        }

        if (phase == 3) {
            runtime.setModuleState("SWAP_SHOOT_CART");
            Location cartLoc = cart != null && cart.isValid()
                    ? cart.getLocation().clone().add(0.0, 0.25, 0.0)
                    : (railBlock != null ? railBlock.getLocation().add(0.5, 0.3, 0.5) : null);
            if (cartLoc == null) {
                phase = 5;
                return;
            }
            if (ctx.tick() - phaseTick < Math.max(1, gap - 1)) {
                return;
            }
            if (runtime.swapToMaterial(Material.CROSSBOW)) {
                runtime.shootArrowAt(cartLoc, true);
            }
            phase = 4;
            phaseTick = ctx.tick();
            return;
        }

        if (phase == 4) {
            runtime.setModuleState("BACKSTEP_SHIELD");
            Location cartLoc = cart != null && cart.isValid()
                    ? cart.getLocation()
                    : (railBlock != null ? railBlock.getLocation().add(0.5, 0.3, 0.5) : null);
            if (cartLoc == null) {
                phase = 5;
                return;
            }
            SkillSupport.backstep(runtime, bot, cartLoc);
            SkillSupport.raiseShield(runtime, ctx);
            if (ctx.tick() - phaseTick >= gap + 2) {
                if (cart != null && cart.isValid()
                        && SkillSupport.selfDamageNonLethal(bot, bot.getLocation().distance(cartLoc))) {
                    runtime.detonateAt(cartLoc, cart, 4.0f);
                    cart = null;
                } else if (cart != null && ctx.tick() - phaseTick > gap + 14) {
                    runtime.discard(cart);
                    cart = null;
                }
                phase = 5;
            }
            return;
        }
        runtime.setModuleState("RESET");
    }

    @Override
    public boolean isFinished(@NotNull BotContext ctx) {
        return phase >= 5 || ctx.tick() - startTick > 75 || ctx.dist() > 9.0;
    }

    @Override
    public int priorityHint() {
        return 52;
    }
}
